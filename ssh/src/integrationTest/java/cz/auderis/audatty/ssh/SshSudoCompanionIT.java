package cz.auderis.audatty.ssh;

import cz.auderis.audatty.ssh.hostkey.FileKnownHostsStore;
import cz.auderis.audatty.ssh.hostkey.HostKeyDecision;
import cz.auderis.audatty.ssh.hostkey.HostKeyPolicy;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.apache.sshd.client.config.hosts.HostConfigEntryResolver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.ImageFromDockerfile;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers
@Timeout(30)
class SshSudoCompanionIT {
    @Container
    private static final GenericContainer<?> SERVER = new GenericContainer<>(new ImageFromDockerfile()
            .withFileFromClasspath("authorized_keys", "ssh/authorized_keys")
            .withDockerfileFromBuilder(builder -> builder.from("ubuntu:24.04")
                    .run("apt-get update -qq && DEBIAN_FRONTEND=noninteractive apt-get install -y -qq openssh-server sudo python3")
                    .run("useradd -m -s /bin/bash fixture && echo 'fixture:synthetic-fixture-value' | chpasswd"
                            + " && mkdir -p /run/sshd /home/fixture/.ssh && ssh-keygen -A"
                            + " && echo 'fixture ALL=(root) /usr/bin/true' > /etc/sudoers.d/fixture"
                            + " && chmod 440 /etc/sudoers.d/fixture")
                    .copy("authorized_keys", "/home/fixture/.ssh/authorized_keys")
                    .run("chown -R fixture:fixture /home/fixture/.ssh && chmod 700 /home/fixture/.ssh"
                            + " && chmod 600 /home/fixture/.ssh/authorized_keys")
                    .cmd("sh", "-c", "/usr/sbin/sshd -p 2222 -o MaxSessions=1 -o PubkeyAcceptedAlgorithms=+ssh-rsa"
                            + " && exec /usr/sbin/sshd -D -e -o PubkeyAcceptedAlgorithms=+ssh-rsa")
                    .build())).withExposedPorts(22, 2222).waitingFor(Wait.forListeningPort());

    @TempDir Path temp;

    @Test
    void approvesOnlyTheOriginatingSudoInvocation() throws Exception {
        var outputA = new ByteArrayOutputStream();
        var outputB = new ByteArrayOutputStream();
        var a = SshSudoCompanion.Activation.create();
        var b = SshSudoCompanion.Activation.create();
        try (var shellA = open(22, outputA, "a"); var shellB = open(22, outputB, "b");
             var relayA = shellA.openSudoCompanion(a); var relayB = shellB.openSudoCompanion(b)) {
            assertThat(SERVER.execInContainer("stat", "-c", "%a %U",
                    "/home/fixture/.audatty-sudo").getStdout().strip()).isEqualTo("700 fixture");
            invoke(shellA, a);
            invoke(shellB, b);
            var requestA = relayA.nextRequest();
            var requestB = relayB.nextRequest();
            assertThat(relayB.approve(requestA, "synthetic-fixture-value".toCharArray())).isFalse();
            assertThat(relayA.approve(requestA, "synthetic-fixture-value".toCharArray())).isTrue();
            assertThat(relayA.approve(requestA, "synthetic-fixture-value".toCharArray())).isFalse();
            assertThat(relayB.cancel(requestB)).isTrue();
            assertThat(awaitResult(outputA)).contains("sudo-result:0").doesNotContain("synthetic-fixture-value");
            assertThat(awaitResult(outputB)).contains("sudo-result:1").doesNotContain("synthetic-fixture-value");
        }
    }

    @Test
    void leavesTheShellUsableWhenSshPolicyRejectsTheSecondChannel() throws Exception {
        try (var shell = open(2222, new ByteArrayOutputStream(), "restricted")) {
            assertThatThrownBy(() -> shell.openSudoCompanion(SshSudoCompanion.Activation.create()))
                    .isInstanceOf(java.io.IOException.class);
            assertThat(shell.state()).isEqualTo(SshConnectionState.CONNECTED);
        }
    }

    private SshShellSession open(int port, ByteArrayOutputStream output, String suffix) throws Exception {
        var key = temp.resolve("id-" + suffix);
        try (var resource = getClass().getResourceAsStream("/ssh/id_rsa_test")) {
            Files.copy(resource, key);
        }
        var keys = new HostKeyPolicy(new FileKnownHostsStore(temp.resolve("known-" + suffix)),
                identity -> HostKeyDecision.TRUST_AND_STORE);
        var factory = new SshClientFactory() {
            @Override protected HostConfigEntryResolver hostConfigResolver() { return HostConfigEntryResolver.EMPTY; }
        };
        var connector = new ApacheMinaSshShellSessionConnector(factory, keys);
        return connector.connect(new SshConnectionParameters(SERVER.getHost(), SERVER.getMappedPort(port), "fixture",
                new SshAuthentication.PublicKeyFile(key), null, null, List.of()),
                new TerminalSize(80, 24), event -> { if (event.byteCount() > 0) output.writeBytes(event.bytes()); });
    }

    private static void invoke(SshShellSession shell, SshSudoCompanion.Activation activation) throws Exception {
        shell.write(("SUDO_ASKPASS=\"$HOME/" + activation.askpassPath() + "\""
                + " sudo -k -A /usr/bin/true; printf 'sudo-result:%s\\n' $?\n").getBytes(UTF_8));
    }

    private static String awaitResult(ByteArrayOutputStream output) throws InterruptedException {
        for (int attempt = 0; attempt < 160; attempt++) {
            String text = output.toString(UTF_8);
            if (text.contains("sudo-result:0") || text.contains("sudo-result:1")) return text;
            Thread.sleep(50);
        }
        return output.toString(UTF_8);
    }
}
