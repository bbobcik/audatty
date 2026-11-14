package cz.auderis.audatty.ssh.probe;

import com.google.inject.Inject;
import cz.auderis.audatty.ssh.ApacheMinaSshConnectionSetup;
import cz.auderis.audatty.ssh.SshClientFactory;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import cz.auderis.audatty.ssh.hostkey.HostKeyPolicy;
import lombok.extern.slf4j.Slf4j;
import org.apache.sshd.client.channel.ChannelExec;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.time.Duration;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Provides apache mina ssh probe executor behavior for SSH probe code.
 */

@Slf4j
public final class ApacheMinaSshProbeExecutor implements SshProbeExecutor {

    private final ApacheMinaSshConnectionSetup connections;

    @Inject
    public ApacheMinaSshProbeExecutor(SshClientFactory clientFactory, HostKeyPolicy hostKeyPolicy) {
        this.connections = new ApacheMinaSshConnectionSetup(clientFactory, hostKeyPolicy);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public SshProbeResult execute(SshConnectionParameters parameters, SshProbeDefinition definition) throws IOException {
        long startedAt = System.nanoTime();
        log.info("SSH probe started id={} host={} port={} username={}", definition.id(), parameters.host(), parameters.port(), parameters.username());
        try (var lease = connections.openProbe(parameters, definition.command())) {
            return executeCommand(lease.channel(), definition, startedAt);
        }
    }

    private SshProbeResult executeCommand(ChannelExec channel, SshProbeDefinition definition, long startedAt) throws IOException {
        CountingOutput stdout = new CountingOutput();
        CountingOutput stderr = new CountingOutput();
        channel.setOut(stdout);
        channel.setErr(stderr);
        channel.open().verify(definition.timeout());
        var closed = new CompletableFuture<Void>();
        channel.addCloseFutureListener(_ -> closed.complete(null));
        try {
            closed.get(definition.timeout().toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException timeout) {
            log.warn("SSH probe timed out id={} timeout={}", definition.id(), definition.timeout());
            return SshProbeResult.timedOut(definition, elapsedSince(startedAt));
        } catch (InterruptedException cancelled) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("SSH probe was interrupted");
        } catch (ExecutionException failure) {
            throw new IOException("SSH probe could not observe channel closure", failure);
        }

        Integer exitStatus = channel.getExitStatus();
        int exitCode = exitStatus == null ? -1 : exitStatus;
        log.info("SSH probe completed id={} exitCode={} stdoutBytes={} stderrBytes={}",
                definition.id(), exitCode, stdout.size(), stderr.size());
        return SshProbeResult.completed(definition, exitCode, elapsedSince(startedAt), stdout.size(), stderr.size(), Map.of());
    }

    /** Counts stream bytes without buffering payloads. */
    static final class CountingOutput extends OutputStream {
        private final AtomicInteger bytes = new AtomicInteger();

        @Override
        public void write(int value) {
            count(1);
        }

        @Override
        public void write(byte[] buffer, int offset, int length) {
            Objects.checkFromIndexSize(offset, length, buffer.length);
            count(length);
        }

        private void count(int length) {
            bytes.updateAndGet(current -> (int) Math.min((long) current + length, Integer.MAX_VALUE));
        }

        int size() {
            return bytes.get();
        }
    }

    private Duration elapsedSince(long startedAt) {
        final long elapsedNanos = System.nanoTime() - startedAt;
        final long nonNegativeElapsedNanos = Math.max(0, elapsedNanos);
        return Duration.ofNanos(nonNegativeElapsedNanos);
    }

}
