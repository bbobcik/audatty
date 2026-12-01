package cz.auderis.audatty.ssh;

import cz.auderis.audatty.ssh.hostkey.FileKnownHostsStore;
import cz.auderis.audatty.ssh.hostkey.HostKeyDecision;
import cz.auderis.audatty.ssh.hostkey.HostKeyIdentity;
import cz.auderis.audatty.ssh.hostkey.HostKeyPolicy;
import org.apache.sshd.common.file.virtualfs.VirtualFileSystemFactory;
import org.apache.sshd.client.config.hosts.HostConfigEntryResolver;
import org.apache.sshd.common.keyprovider.KeyPairProvider;
import org.apache.sshd.server.SshServer;
import org.apache.sshd.sftp.server.SftpSubsystemFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeoutException;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ApacheMinaSftpTransferServiceTest {
    private static final String HOST = "127.0.0.1";
    private static final String NAME = "fixture.txt";
    private static final String USER = "fixture-user";
    private static final String PASSWORD = "fixture-password";
    private static final String PAYLOAD = "disposable SFTP fixture";

    @TempDir
    Path tempDir;


    @Test
    void reportsProtocolDetailsFromTheListingChannel() throws Exception {
        try (var fixture = new Fixture()) {
            var remote = new SftpEndpoint.Remote(fixture.parameters);
            var listing = fixture.service.listDirectory(new SftpLocation(remote, "/"));
            var protocol = listing.protocolDetails().orElseThrow();
            assertThat(protocol.version()).isBetween(3, 6);
            assertThat(protocol.advertisedExtensions()).contains("versions");
        }
    }

    @Test
    void shouldExecuteReviewedRemoteFileCommands() throws Exception {
        try (var fixture = new Fixture()) {
            var service = fixture.service;
            var remote = new SftpEndpoint.Remote(fixture.parameters, fixture.fingerprint);
            var root = new SftpLocation(remote, "/");
            var create = service.prepareFileOperation(new SftpFileOperation.Request(SftpFileOperation.Kind.CREATE_DIRECTORY,
                    root, List.of(), "reviewed", false), () -> true);
            assertThat(service.performFileOperation(create, () -> true).completed()).isEqualTo(1);
            var file = service.listDirectory(root).entries().stream().filter(entry -> entry.name().equals(NAME)).findFirst().orElseThrow();
            var move = service.prepareFileOperation(new SftpFileOperation.Request(SftpFileOperation.Kind.MOVE,
                    root, List.of(file), "/reviewed", false), () -> true);
            assertThat(service.performFileOperation(move, () -> true).completed()).isEqualTo(1);
            assertThat(fixture.remoteDirectory.resolve("reviewed").resolve(NAME)).hasContent(PAYLOAD);
            var folder = service.listDirectory(root).entries().getFirst();
            var delete = service.prepareFileOperation(new SftpFileOperation.Request(SftpFileOperation.Kind.DELETE,
                    root, List.of(folder), null, true), () -> true);
            assertThat(service.performFileOperation(delete, () -> true).completed()).isEqualTo(2);
            assertThat(fixture.remoteDirectory.resolve("reviewed")).doesNotExist();
        }
    }

    @Test
    void rejectsADifferentPeerBeforeSftpAuthentication() throws Exception {
        try (var fixture = new Fixture()) {
            var target = new SftpEndpoint.Remote(fixture.parameters, "SHA256:not-the-terminal-key");
            assertThatThrownBy(() -> fixture.service.listDirectory(new SftpLocation(target, "/")))
                    .isInstanceOf(IOException.class);
            assertThat(fixture.authenticationAttempts).hasValue(0);
        }
    }

    @Test
    void shouldViewOneSelectedRemoteFileOverTheVerifiedTransport() throws Exception {
        try (var fixture = new Fixture()) {
            var remote = new SftpEndpoint.Remote(fixture.parameters, fixture.fingerprint);
            var listing = fixture.service.listDirectory(new SftpLocation(remote, "/"));
            var selected = listing.entries().getFirst();
            var file = new SftpLocation(remote, selected.path());
            assertThat(fixture.service.previewText(file, selected, () -> true).text()).isEqualTo(PAYLOAD);
            Files.writeString(fixture.remoteDirectory.resolve(NAME), "Changed after listing");
            assertThat(fixture.service.previewText(file, selected, () -> true).reason()).isEqualTo(SftpCopyPlan.Reason.SOURCE_CHANGED);
        }
    }

    @Test
    void requiresFreshReviewForChangedFileTransferDestinations() throws Exception {
        try (var fixture = new Fixture()) {
            var service = fixture.service;
            var remote = new SftpEndpoint.Remote(fixture.parameters, fixture.fingerprint);
            byte[] contents = "#!/bin/sh\nprintf 'Příliš žluťoučký'\n".getBytes(java.nio.charset.StandardCharsets.UTF_8);
            var local = new SftpLocation(new SftpEndpoint.Local(), fixture.localDirectory.toRealPath().toString());
            var to = new SftpLocation(remote, "/");
            Files.write(fixture.localDirectory.resolve("snippet.sh"), contents);
            Files.write(fixture.localDirectory.resolve("new.sh"), contents);
            var entries = service.listDirectory(local).entries();
            var selection = entries.stream().filter(entry -> entry.name().equals("snippet.sh")).toList();
            var planned = service.prepareCopy(local, selection, to);
            assertThat(planned.destinationDirectory().path()).isEqualTo("/");
            var target = fixture.remoteDirectory.resolve("snippet.sh");
            assertThat(target).doesNotExist();
            var fresh = service.prepareCopy(local, entries.stream().filter(entry -> entry.name().equals("new.sh")).toList(), to);
            var created = service.startCopy(fresh, java.util.Map.of(), () -> true, ignored -> {})
                    .result().toCompletableFuture().get(10, SECONDS).items().getFirst();
            assertThat(created.status()).isEqualTo(SftpCopyJob.Status.COPIED);
            assertThat(Files.readAllBytes(fixture.remoteDirectory.resolve("new.sh"))).isEqualTo(contents);
            Files.writeString(target, "appeared after review");

            var stale = service.startCopy(planned, java.util.Map.of(), () -> true, ignored -> {})
                    .result().toCompletableFuture().get(10, SECONDS).items().getFirst();
            assertThat(stale.reason()).isEqualTo(SftpCopyPlan.Reason.DESTINATION_CHANGED);
            assertThat(target).hasContent("appeared after review");

            var replacement = service.prepareCopy(local, selection, to);
            var item = replacement.items().getFirst();
            assertThat(item.disposition()).isEqualTo(SftpCopyPlan.Disposition.CONFLICT);
            var skipped = service.startCopy(replacement, java.util.Map.of(), () -> true, ignored -> {})
                    .result().toCompletableFuture().get(10, SECONDS).items().getFirst();
            assertThat(skipped.status()).isEqualTo(SftpCopyJob.Status.SKIPPED);
            assertThat(target).hasContent("appeared after review");

            var approval = new SftpCopyJob.Approval(SftpCopyJob.Decision.REPLACE, null);
            var uploaded = service.startCopy(replacement, java.util.Map.of(item.id(), approval), () -> true, ignored -> {})
                    .result().toCompletableFuture().get(10, SECONDS).items().getFirst();
            if (Files.getFileStore(fixture.remoteDirectory).supportsFileAttributeView("posix")) {
                assertThat(uploaded.status()).as("publication outcome %s", uploaded).isEqualTo(SftpCopyJob.Status.COPIED);
                assertThat(Files.readAllBytes(target)).isEqualTo(contents);
            } else {
                assertThat(uploaded.reason()).isEqualTo(SftpCopyPlan.Reason.ACCESS_SETTINGS);
                assertThat(target).hasContent("appeared after review");
            }
            try (var files = Files.list(fixture.remoteDirectory)) {
                assertThat(files.map(Path::getFileName).map(Path::toString))
                        .containsExactlyInAnyOrder(NAME, "new.sh", "snippet.sh");
            }
        }
    }

    @Test
    void rejectsAFileTransferToADifferentPeerBeforeAuthentication() throws Exception {
        try (var fixture = new Fixture()) {
            var remote = new SftpEndpoint.Remote(fixture.parameters, "SHA256:not-the-terminal-key");
            var local = new SftpLocation(new SftpEndpoint.Local(), fixture.localDirectory.toRealPath().toString());
            assertThatThrownBy(() -> fixture.service.prepareCopy(local, List.of(), new SftpLocation(remote, "/")))
                    .isInstanceOf(IOException.class);
            assertThat(fixture.authenticationAttempts).hasValue(0);
            assertThat(fixture.remoteDirectory.resolve("snippet.sh")).doesNotExist();
        }
    }

    @Test
    void publishesWholeFilesInAllEndpointDirections() throws Exception {
        try (var alpha = new Fixture(); var beta = new Fixture(Files.createDirectory(tempDir.resolve("second")))) {
            var local = new SftpLocation(new SftpEndpoint.Local(), alpha.localDirectory.toRealPath().toString());
            var source = new SftpLocation(new SftpEndpoint.Remote(alpha.parameters), "/");
            var destination = new SftpLocation(new SftpEndpoint.Remote(beta.parameters), "/");
            Files.createDirectories(alpha.remoteDirectory.resolve("config/empty"));
            Files.writeString(alpha.remoteDirectory.resolve("config/from-alpha.conf"), "alpha bytes");
            Files.writeString(beta.remoteDirectory.resolve("from-beta.conf"), "beta bytes");
            Files.writeString(alpha.localDirectory.resolve("from-local.conf"), "local bytes");

            copy(alpha.service, source, destination, "config");
            assertThat(beta.remoteDirectory.resolve("config/from-alpha.conf")).hasContent("alpha bytes");
            assertThat(beta.remoteDirectory.resolve("config/empty")).isDirectory();
            copy(alpha.service, destination, source, "from-beta.conf");
            assertThat(alpha.remoteDirectory.resolve("from-beta.conf")).hasContent("beta bytes");
            copy(alpha.service, destination, local, "from-beta.conf");
            assertThat(alpha.localDirectory.resolve("from-beta.conf")).hasContent("beta bytes");
            copy(alpha.service, local, destination, "from-local.conf");
            assertThat(beta.remoteDirectory.resolve("from-local.conf")).hasContent("local bytes");
        }
    }

    private static void copy(SftpTransferService service, SftpLocation from, SftpLocation to, String name)
            throws Exception {
        var selected = service.listDirectory(from).entries().stream().filter(entry -> entry.name().equals(name)).toList();
        assertThat(selected).hasSize(1);
        var plan = service.prepareCopy(from, selected, to);
        assertThat(service.startCopy(plan, java.util.Map.of(), () -> true, ignored -> {}).result()
                .toCompletableFuture().get(10, SECONDS).items())
                .allMatch(item -> item.status() == SftpCopyJob.Status.COPIED);
    }
    @Test
    void downloadsFromPinnedLoopbackServerAndClosesTheService() throws Exception {
        try (var fixture = new Fixture()) {
            assertThat(fixture.service.list(fixture.parameters, ".")).extracting(SftpFileEntry::name).containsExactly(NAME);
            var listener = new ResultListener();
            fixture.download(false, listener);
            assertThat(listener.result.get(10, SECONDS)).isEqualTo("completed");
            fixture.service.closeAsync().toCompletableFuture().get(10, SECONDS);
            assertThat(fixture.service.hasActiveOperations()).isFalse();
            fixture.assertLocalFile(PAYLOAD);
            assertThatThrownBy(() -> fixture.download(false, new ResultListener())).isInstanceOf(RejectedExecutionException.class);
            assertThatThrownBy(() -> fixture.service.list(fixture.parameters, ".")).isInstanceOf(IOException.class);
        }
    }

    @Test
    void listsTheExactRemoteDirectoryPath() throws Exception {
        try (var fixture = new Fixture()) {
            Path selected = Files.createDirectory(fixture.remoteDirectory.resolve(" review"));
            Files.writeString(selected.resolve("selected.txt"), "selected");
            Path sibling = Files.createDirectory(fixture.remoteDirectory.resolve("review"));
            Files.writeString(sibling.resolve("sibling.txt"), "sibling");

            assertThat(fixture.service.list(fixture.parameters, " review"))
                    .extracting(SftpFileEntry::path).containsExactly(" review/selected.txt");
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void cancellationAndShutdownPreserveExistingFileAndDrainTheWorker(boolean shutdown) throws Exception {
        try (var fixture = new Fixture()) {
            Files.writeString(fixture.localDirectory.resolve(NAME), "original");
            var entered = new CountDownLatch(1);
            var release = new CountDownLatch(1);
            ResultListener listener = new ResultListener() {
                @Override
                public void onProgress(SftpTransferProgress progress) {
                    if (progress.transferredBytes() > 0) {
                        entered.countDown();
                        awaitRelease(release);
                    }
                }
            };
            var handle = fixture.download(true, listener);
            try {
                assertThat(entered.await(10, SECONDS)).isTrue();
                assertThat(fixture.service.hasActiveOperations()).isTrue();
                var closed = shutdown ? fixture.service.closeAsync().toCompletableFuture() : null;
                if (!shutdown) {
                    handle.cancel();
                } else {
                    assertThat(closed).isNotDone();
                }
                assertThat(listener.result).isNotDone();
                assertThat(fixture.localDirectory.resolve(NAME)).hasContent("original");
                release.countDown();
                assertThat(listener.result.get(10, SECONDS)).isEqualTo("cancelled");
                if (closed != null) {
                    closed.get(10, SECONDS);
                }
                fixture.assertLocalFile("original");
            } finally {
                release.countDown();
            }
        }
    }

    private static void awaitRelease(CountDownLatch release) {
        // This fixture observes cancellation while deliberately holding the transfer before commit.
        long deadline = System.nanoTime() + SECONDS.toNanos(10);
        boolean interrupted = false;
        try {
            for (long remaining; (remaining = deadline - System.nanoTime()) > 0;) {
                try {
                    if (release.await(remaining, java.util.concurrent.TimeUnit.NANOSECONDS)) {
                        return;
                    }
                } catch (InterruptedException cancellation) {
                    interrupted = true;
                }
            }
            throw new AssertionError("Fixture did not release the transfer");
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private class Fixture implements AutoCloseable {
        private final Path localDirectory;
        private final Path remoteDirectory;
        private final SshServer server = SshServer.setUpDefaultServer();
        private final java.util.concurrent.atomic.AtomicInteger authenticationAttempts =
                new java.util.concurrent.atomic.AtomicInteger();
        private final ApacheMinaSftpTransferService service;
        private final SshConnectionParameters parameters;
        private final String fingerprint;

        Fixture() throws Exception {
            this(tempDir);
        }

        Fixture(Path root) throws Exception {
            localDirectory = Files.createDirectory(root.resolve("local"));
            remoteDirectory = Files.createDirectory(root.resolve("remote"));
            Files.writeString(remoteDirectory.resolve(NAME), PAYLOAD);
            KeyPairGenerator keyGenerator = KeyPairGenerator.getInstance("RSA");
            keyGenerator.initialize(2048);
            KeyPair key = keyGenerator.generateKeyPair();
            server.setHost(HOST);
            server.setPort(0);
            server.setKeyPairProvider(KeyPairProvider.wrap(key));
            server.setPasswordAuthenticator((user, password, _) -> {
                authenticationAttempts.incrementAndGet();
                return USER.equals(user) && PASSWORD.equals(password);
            });
            server.setFileSystemFactory(new VirtualFileSystemFactory(remoteDirectory));
            var subsystem = new SftpSubsystemFactory.Builder().build();
            if (!Files.getFileStore(remoteDirectory).supportsFileAttributeView("posix")) {
                subsystem.setFileSystemAccessor(new ModeReportingAccessor());
            }
            server.setSubsystemFactories(List.of(subsystem));
            server.start();
            try {
                var pins = new FileKnownHostsStore(tempDir.resolve("known-hosts"));
                var identity = HostKeyIdentity.fromPublicKey(HOST, server.getPort(), key.getPublic());
                pins.store(identity);
                fingerprint = identity.keyDetails().fingerprint();
                var clients = new SshClientFactory() {
                    @Override
                    protected HostConfigEntryResolver hostConfigResolver() {
                        return HostConfigEntryResolver.EMPTY;
                    }
                };
                service = new ApacheMinaSftpTransferService(clients,
                        new HostKeyPolicy(pins, _ -> HostKeyDecision.REJECT));
                parameters = new SshConnectionParameters(HOST, server.getPort(), USER,
                        new SshAuthentication.Password(PASSWORD.toCharArray()));
            } catch (Exception failure) {
                server.close();
                throw failure;
            }
        }

        SftpTransferHandle download(boolean overwrite, SftpTransferListener listener) {
            return service.download(parameters, "/" + NAME, localDirectory, NAME, overwrite, listener);
        }

        void assertLocalFile(String content) throws IOException {
            Path target = localDirectory.resolve(NAME);
            assertThat(target).hasContent(content);
            try (var entries = Files.list(localDirectory)) {
                assertThat(entries.toList()).containsExactly(target);
            }
        }

        @Override
        public void close() throws IOException {
            try (server) {
                service.closeAsync().toCompletableFuture().get(10, SECONDS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IOException("Interrupted while closing fixture", interrupted);
            } catch (ExecutionException | TimeoutException failure) {
                throw new IOException("Could not close fixture", failure);
            }
        }
    }

    /** Model a POSIX-mode server on hosts where the test directory has only Windows ACLs. */
    private static final class ModeReportingAccessor implements org.apache.sshd.sftp.server.SftpFileSystemAccessor {
        private final java.util.Map<Path, java.util.Set<java.nio.file.attribute.PosixFilePermission>> permissions =
                new java.util.concurrent.ConcurrentHashMap<>();

        @Override
        public void setFilePermissions(org.apache.sshd.sftp.server.SftpSubsystemProxy subsystem, Path path,
                                       java.util.Set<java.nio.file.attribute.PosixFilePermission> mode,
                                       java.nio.file.LinkOption... options) {
            permissions.put(path.toAbsolutePath(), java.util.Set.copyOf(mode));
        }

        @Override
        public java.util.Map<String, ?> readFileAttributes(org.apache.sshd.sftp.server.SftpSubsystemProxy subsystem,
                                                           Path path, String requested, java.nio.file.LinkOption... options)
                throws IOException {
            var mode = permissions.get(path.toAbsolutePath());
            var attributes = new java.util.HashMap<String, Object>(org.apache.sshd.sftp.server.SftpFileSystemAccessor.super
                    .readFileAttributes(subsystem, path, requested, options));
            if (mode != null) attributes.put("permissions", mode);
            return attributes;
        }
    }

    private static class ResultListener implements SftpTransferListener {
        private final CompletableFuture<String> result = new CompletableFuture<>();

        @Override
        public void onProgress(SftpTransferProgress progress) {
        }

        @Override
        public void onCompleted() {
            result.complete("completed");
        }

        @Override
        public void onCancelled() {
            result.complete("cancelled");
        }

        @Override
        public void onFailed(Exception exception) {
            result.completeExceptionally(exception);
        }
    }
}
