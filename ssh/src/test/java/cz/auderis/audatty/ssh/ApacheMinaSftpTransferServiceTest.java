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
        private final Path localDirectory = Files.createDirectory(tempDir.resolve("local"));
        private final Path remoteDirectory = Files.createDirectory(tempDir.resolve("remote"));
        private final SshServer server = SshServer.setUpDefaultServer();
        private final ApacheMinaSftpTransferService service;
        private final SshConnectionParameters parameters;

        Fixture() throws Exception {
            Files.writeString(remoteDirectory.resolve(NAME), PAYLOAD);
            KeyPairGenerator keyGenerator = KeyPairGenerator.getInstance("RSA");
            keyGenerator.initialize(2048);
            KeyPair key = keyGenerator.generateKeyPair();
            server.setHost(HOST);
            server.setPort(0);
            server.setKeyPairProvider(KeyPairProvider.wrap(key));
            server.setPasswordAuthenticator((user, password, _) -> USER.equals(user) && PASSWORD.equals(password));
            server.setFileSystemFactory(new VirtualFileSystemFactory(remoteDirectory));
            server.setSubsystemFactories(List.of(new SftpSubsystemFactory.Builder().build()));
            server.start();
            try {
                var pins = new FileKnownHostsStore(tempDir.resolve("known-hosts"));
                pins.store(HostKeyIdentity.fromPublicKey(HOST, server.getPort(), key.getPublic()));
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
