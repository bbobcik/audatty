package cz.auderis.audatty.ssh;

import cz.auderis.audatty.terminal.core.TerminalSize;
import org.apache.sshd.client.SshClient;
import org.apache.sshd.client.channel.ChannelShell;
import org.apache.sshd.common.channel.PtyChannelConfiguration;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ApacheMinaSshShellSessionCleanupTest {

    @Test
    void cancellationBeforeTransportOpenStopsTheClient() throws Exception {
        var clientStarted = new CountDownLatch(1);
        var stopped = new AtomicInteger();
        var connector = new ApacheMinaSshShellSessionConnector(() -> new SshClient() {
            @Override
            public void start() {
                clientStarted.countDown();
                Thread.currentThread().interrupt();
            }

            @Override
            public void stop() {
                assertThat(Thread.currentThread().isInterrupted()).isFalse();
                stopped.incrementAndGet();
            }
        }, null, SshTerminalIdentity.conservativeDefault());
        var parameters = new SshConnectionParameters("host", 22, "user", new SshAuthentication.Password(new char[0]));
        var closed = new CompletableFuture<Throwable>();
        Thread.ofVirtual().start(() -> {
            try {
                connector.connect(parameters, new TerminalSize(80, 24), _ -> {});
                closed.complete(null);
            } catch (IOException | RuntimeException failure) {
                closed.complete(failure);
            }
        });

        await(clientStarted);
        assertThat(closed.get(5, TimeUnit.SECONDS)).isInstanceOf(InterruptedIOException.class);
        assertThat(stopped).hasValue(1);
    }

    @Test
    void shouldReportCleanupFailureFromAConnectionThatNeverDeliveredAHandle() {
        var connectFailure = new IllegalStateException("fixture connect failure");
        var cleanupFailure = new IllegalStateException("fixture cleanup failure");
        var connector = new ApacheMinaSshShellSessionConnector(() -> new SshClient() {
            @Override
            public void start() {
                throw connectFailure;
            }

            @Override
            public void stop() {
                throw cleanupFailure;
            }
        }, null, SshTerminalIdentity.conservativeDefault());
        var parameters = new SshConnectionParameters("host", 22, "user", new SshAuthentication.Password(new char[0]));

        assertThatThrownBy(() -> connector.connect(parameters, new TerminalSize(80, 24), _ -> {}))
                .isInstanceOf(SshConnectCleanupException.class)
                .hasSuppressedException(connectFailure)
                .hasRootCause(cleanupFailure);
    }

    @Test
    void shouldWaitForInFlightResourceReleaseEvenAfterTheReaderExits() throws Exception {
        var readerStarted = new CountDownLatch(1);
        var reader = new AtomicReference<Thread>();
        var resourceReleasing = new CountDownLatch(1);
        var releaseResource = new CountDownLatch(1);
        var stopped = new AtomicInteger();
        var channel = new ChannelShell(new PtyChannelConfiguration(), Map.of()) {
            @Override
            public InputStream getInvertedOut() {
                return new InputStream() {
                    @Override
                    public int read() throws IOException {
                        reader.set(Thread.currentThread());
                        readerStarted.countDown();
                        await(new CountDownLatch(1));
                        return -1;
                    }
                };
            }
        };
        var client = new SshClient() {
            @Override
            public void stop() {
                stopped.incrementAndGet();
            }
        };
        var transport = new ApacheMinaSshTransport(client, null, null);
        var session = new ApacheMinaSshShellSessionConnector.ApacheMinaSshShellSession(transport, channel, _ -> {}, List.of(() -> {
            resourceReleasing.countDown();
            await(releaseResource);
        }), new ApacheMinaSshShellSessionConnector.CloseEvidence());
        session.startOutputReader();
        await(readerStarted);
        var first = new CompletableFuture<Void>();
        var second = new CompletableFuture<Void>();
        Thread.ofVirtual().start(() -> close(session, first));
        try {
            await(resourceReleasing);
            assertThat(reader.get().join(java.time.Duration.ofSeconds(5))).isTrue();
            Thread secondCloser = Thread.ofVirtual().start(() -> close(session, second));
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (secondCloser.getState() != Thread.State.WAITING && !second.isDone() && System.nanoTime() < deadline) {
                Thread.yield();
            }
            assertThat(secondCloser.getState()).isEqualTo(Thread.State.WAITING);
            assertThat(second).isNotDone();
            assertThat(stopped).hasValue(0);
        } finally {
            releaseResource.countDown();
        }
        first.get(5, TimeUnit.SECONDS);
        second.get(5, TimeUnit.SECONDS);
        assertThat(stopped).hasValue(1);
    }

    private static void close(SshShellSession session, CompletableFuture<Void> closed) {
        try {
            session.close();
            closed.complete(null);
        } catch (IOException | RuntimeException failure) {
            closed.completeExceptionally(failure);
        }
    }

    private static void await(CountDownLatch latch) throws IOException {
        try {
            if (!latch.await(5, TimeUnit.SECONDS)) {
                throw new IOException("Test gate timed out");
            }
        } catch (InterruptedException failure) {
            throw new IOException("Test gate interrupted", failure);
        }
    }
}
