package cz.auderis.audatty.ssh;

import cz.auderis.audatty.ssh.hostkey.FileKnownHostsStore;
import cz.auderis.audatty.ssh.hostkey.HostKeyDecision;
import cz.auderis.audatty.ssh.hostkey.HostKeyPolicy;
import org.apache.sshd.client.config.hosts.HostConfigEntryResolver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static cz.auderis.audatty.ssh.SftpFileOperation.Kind.CREATE_DIRECTORY;
import static cz.auderis.audatty.ssh.SftpFileOperation.Kind.RENAME;
import static cz.auderis.audatty.ssh.SftpFileOperation.Reason.DESTINATION_EXISTS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers
class SftpFileOperationsOpenSshIT {
    private static final String HOME = "/home/audatty_bash";

    @Container
    private static final GenericContainer<?> SERVER = new GenericContainer<>(ApacheMinaSshShellSessionConnectorIT.sshServerImage())
            .withLabel("cz.auderis.audatty.sftp-files", System.getenv().getOrDefault("AUDATTY_SFTP_TEST_RUN", "sftp-files"))
            .withExposedPorts(22)
            .withCommand("/usr/sbin/sshd", "-D", "-e", "-f", "/dev/null", "-o", "Subsystem=sftp internal-sftp")
            .waitingFor(Wait.forListeningPort());

    @TempDir Path tempDir;

    @Test
    void shouldRenamePopulatedDirectoryWithSftpV3() throws Exception {
        try (var fixture = new Fixture(tempDir)) {
            fixture.create(fixture.home, "before");
            var beforeLocation = new SftpLocation(fixture.remote, HOME + "/before");
            fixture.create(beforeLocation, "child");
            SERVER.copyFileToContainer(Transferable.of("report fixture", 0644), HOME + "/before/report:2026.txt");
            var ownership = SERVER.execInContainer("chown", "audatty_bash:audatty_bash", HOME + "/before/report:2026.txt");
            assertThat(ownership.getExitCode()).isZero();
            var report = fixture.service.listDirectory(beforeLocation).entries().stream()
                    .filter(entry -> entry.name().equals("report:2026.txt")).findFirst().orElseThrow();
            var reviewedReport = fixture.service.prepareFileOperation(new SftpFileOperation.Request(RENAME, beforeLocation,
                    List.of(report), "report-2026.txt", false), () -> true);
            assertThat(fixture.service.performFileOperation(reviewedReport, () -> true).completed()).isEqualTo(1);
            var before = fixture.entry("before");
            var plan = fixture.service.prepareFileOperation(new SftpFileOperation.Request(RENAME, fixture.home,
                    List.of(before), "after", false), () -> true);

            assertThat(fixture.service.performFileOperation(plan, () -> true).completed()).isEqualTo(1);
            assertThat(fixture.service.listDirectory(new SftpLocation(fixture.remote, HOME + "/after")).entries())
                    .extracting(SftpFileEntry::name).containsExactly("child", "report-2026.txt");
            assertThat(fixture.service.listDirectory(fixture.home).entries()).extracting(SftpFileEntry::name)
                    .contains("after").doesNotContain("before");
        }
    }

    @Test
    void shouldRefuseAnOccupiedDestinationWithoutChangingEitherFile() throws Exception {
        SERVER.copyFileToContainer(Transferable.of("source fixture", 0644), HOME + "/source-file");
        SERVER.copyFileToContainer(Transferable.of("destination fixture", 0644), HOME + "/occupied-file");
        try (var fixture = new Fixture(tempDir)) {
            var source = fixture.entry("source-file");
            var destination = fixture.entry("occupied-file");

            assertThatThrownBy(() -> fixture.service.prepareFileOperation(new SftpFileOperation.Request(RENAME,
                    fixture.home, List.of(source), destination.name(), false), () -> true))
                    .isInstanceOfSatisfying(SftpFileOperation.Failure.class, failure -> assertThat(failure.reason()).isEqualTo(DESTINATION_EXISTS));

            assertThat(fixture.entry("source-file")).isEqualTo(source);
            assertThat(fixture.entry("occupied-file")).isEqualTo(destination);
            assertThat(fixture.service.previewText(new SftpLocation(fixture.remote, source.path()), source, () -> true).text())
                    .isEqualTo("source fixture");
            assertThat(fixture.service.previewText(new SftpLocation(fixture.remote, destination.path()), destination, () -> true).text())
                    .isEqualTo("destination fixture");
        }
    }

    private static final class Fixture implements AutoCloseable {
        final ApacheMinaSftpTransferService service;
        final SftpEndpoint.Remote remote;
        final SftpLocation home;

        Fixture(Path directory) throws IOException {
            var pins = new FileKnownHostsStore(directory.resolve("known-hosts"));
            var clients = new SshClientFactory() {
                @Override protected HostConfigEntryResolver hostConfigResolver() { return HostConfigEntryResolver.EMPTY; }
            };
            service = new ApacheMinaSftpTransferService(clients, new HostKeyPolicy(pins, ignored -> HostKeyDecision.TRUST_AND_STORE));
            var parameters = new SshConnectionParameters(SERVER.getHost(), SERVER.getMappedPort(22), "audatty_bash",
                    new SshAuthentication.Password("secret".toCharArray()));
            remote = new SftpEndpoint.Remote(parameters);
            home = new SftpLocation(remote, HOME);
            assertThat(service.listDirectory(home).protocolDetails().orElseThrow().version()).isEqualTo(3);
        }

        SftpFileEntry entry(String name) throws IOException {
            return service.listDirectory(home).entries().stream().filter(entry -> entry.name().equals(name)).findFirst().orElseThrow();
        }

        void create(SftpLocation parent, String name) throws IOException {
            var plan = service.prepareFileOperation(new SftpFileOperation.Request(CREATE_DIRECTORY, parent,
                    List.of(), name, false), () -> true);
            assertThat(service.performFileOperation(plan, () -> true).completed()).isEqualTo(1);
        }

        @Override public void close() throws Exception {
            service.closeAsync().toCompletableFuture().get(10, TimeUnit.SECONDS);
        }
    }
}
