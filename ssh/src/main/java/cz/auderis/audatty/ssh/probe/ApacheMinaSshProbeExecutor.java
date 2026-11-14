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
import java.util.function.BooleanSupplier;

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
        return execute(parameters, definition, () -> true);
    }

    @Override
    public SshProbeResult execute(SshConnectionParameters parameters, SshProbeDefinition definition,
                                  BooleanSupplier permitted) throws IOException {
        return execute(parameters, definition, null, permitted);
    }

    @Override
    public SshProbeResult executePinned(SshConnectionParameters parameters, SshProbeDefinition definition,
                                        String hostFingerprint, BooleanSupplier permitted) throws IOException {
        Objects.requireNonNull(hostFingerprint, "hostFingerprint");
        if (!StandardProbeCatalog.parses(definition)) {
            throw new IllegalArgumentException("Select a fixed catalog probe");
        }
        return execute(parameters, definition, hostFingerprint, permitted);
    }

    private SshProbeResult execute(SshConnectionParameters parameters, SshProbeDefinition definition,
                                   String hostFingerprint, BooleanSupplier permitted) throws IOException {
        requirePermission(permitted);
        long startedAt = System.nanoTime();
        log.info("SSH probe started id={} host={} port={} username={}", definition.id(), parameters.host(), parameters.port(), parameters.username());
        try (var lease = hostFingerprint == null ? connections.openProbe(parameters, definition.command())
                : connections.openPinnedProbe(parameters, definition.command(), hostFingerprint, permitted)) {
            requirePermission(permitted);
            return executeCommand(lease.channel(), definition, startedAt);
        }
    }

    private static void requirePermission(BooleanSupplier permitted) throws InterruptedIOException {
        if (!permitted.getAsBoolean()) {
            throw new InterruptedIOException("Probe authorization is no longer current");
        }
    }

    private SshProbeResult executeCommand(ChannelExec channel, SshProbeDefinition definition, long startedAt) throws IOException {
        CountingOutput stdout = new CountingOutput(StandardProbeCatalog.parses(definition) ? 2048 : 0);
        CountingOutput stderr = new CountingOutput();
        try {
            return executeCommand(channel, definition, startedAt, stdout, stderr);
        } finally {
            stdout.clear();
        }
    }

    private SshProbeResult executeCommand(ChannelExec channel, SshProbeDefinition definition, long startedAt,
                                          CountingOutput stdout, CountingOutput stderr) throws IOException {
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
        var parsed = StandardProbeCatalog.parses(definition) ? stdout.parse(definition) : java.util.Optional.of(Map.<String, String>of());
        int exitCode = exitStatus == null ? -1 : exitStatus;
        log.info("SSH probe completed id={} exitCode={} stdoutBytes={} stderrBytes={}",
                definition.id(), exitCode, stdout.size(), stderr.size());
        return new SshProbeResult(definition.id(),
                exitStatus == null || parsed.isEmpty() ? SshProbeStatus.UNKNOWN
                        : exitStatus == 0 ? SshProbeStatus.SUCCEEDED : SshProbeStatus.FAILED,
                elapsedSince(startedAt), exitStatus == null ? java.util.OptionalInt.empty() : java.util.OptionalInt.of(exitStatus),
                stdout.size(), stderr.size(), false, parsed.orElseGet(Map::of));
    }

    /** Counts stream bytes without buffering payloads. */
    static final class CountingOutput extends OutputStream {
        private final AtomicInteger bytes = new AtomicInteger();
        private final byte[] prefix;

        CountingOutput() {
            this(0);
        }

        CountingOutput(int prefixSize) {
            prefix = new byte[prefixSize];
        }

        @Override
        public synchronized void write(int value) {
            int position = size();
            if (position < prefix.length) {
                prefix[position] = (byte) value;
            }
            count(1);
        }

        @Override
        public synchronized void write(byte[] buffer, int offset, int length) {
            Objects.checkFromIndexSize(offset, length, buffer.length);
            int position = size();
            if (position < prefix.length) {
                System.arraycopy(buffer, offset, prefix, position, Math.min(prefix.length - position, length));
            }
            count(length);
        }

        private void count(int length) {
            bytes.updateAndGet(current -> (int) Math.min((long) current + length, Integer.MAX_VALUE));
        }

        int size() {
            return bytes.get();
        }

        synchronized java.util.Optional<Map<String, String>> parse(SshProbeDefinition definition) {
            if (size() > prefix.length) {
                return java.util.Optional.empty();
            }
            return StandardProbeCatalog.parse(definition, new String(prefix, 0, size(), java.nio.charset.StandardCharsets.UTF_8));
        }

        synchronized void clear() {
            java.util.Arrays.fill(prefix, (byte) 0);
        }
    }

    private Duration elapsedSince(long startedAt) {
        final long elapsedNanos = System.nanoTime() - startedAt;
        final long nonNegativeElapsedNanos = Math.max(0, elapsedNanos);
        return Duration.ofNanos(nonNegativeElapsedNanos);
    }

}
