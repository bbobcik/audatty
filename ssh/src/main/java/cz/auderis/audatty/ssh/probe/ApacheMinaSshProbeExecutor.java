package cz.auderis.audatty.ssh.probe;

import com.google.inject.Inject;
import cz.auderis.audatty.ssh.SshClientFactory;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import cz.auderis.audatty.ssh.SshSessionAuthentication;
import cz.auderis.audatty.ssh.hostkey.HostKeyPolicy;
import lombok.extern.slf4j.Slf4j;
import org.apache.sshd.client.SshClient;
import org.apache.sshd.client.channel.ChannelExec;
import org.apache.sshd.client.channel.ClientChannelEvent;
import org.apache.sshd.client.session.ClientSession;

import java.io.IOException;
import java.io.OutputStream;
import java.time.Duration;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Provides apache mina ssh probe executor behavior for SSH probe code.
 */

@Slf4j
public final class ApacheMinaSshProbeExecutor implements SshProbeExecutor {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(15);
    private static final Duration AUTH_TIMEOUT = Duration.ofSeconds(15);

    private final SshClientFactory clientFactory;
    private final HostKeyPolicy hostKeyPolicy;

    @Inject
    public ApacheMinaSshProbeExecutor(SshClientFactory clientFactory, HostKeyPolicy hostKeyPolicy) {
        this.clientFactory = clientFactory;
        this.hostKeyPolicy = hostKeyPolicy;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public SshProbeResult execute(SshConnectionParameters parameters, SshProbeDefinition definition) throws IOException {
        long startedAt = System.nanoTime();
        log.info("SSH probe started id={} host={} port={} username={}", definition.id(), parameters.host(), parameters.port(), parameters.username());
        SshClient client = clientFactory.createClient();
        try {
            configureHostKeyPolicy(client, parameters);
            SshSessionAuthentication.configure(client, parameters.authentication());
            client.start();
            ClientSession session = client.connect(parameters.username(), parameters.host(), parameters.port())
                                          .verify(CONNECT_TIMEOUT)
                                          .getSession();
            SshSessionAuthentication.authenticate(session, parameters.authentication(), AUTH_TIMEOUT,
                    SshSessionAuthentication.Purpose.PROBE);
            return executeCommand(session, definition, startedAt);
        } finally {
            client.stop();
        }
    }

    /**
     * Coordinates the configure host key policy helper behavior for the surrounding workflow.
     */
    private void configureHostKeyPolicy(SshClient client, SshConnectionParameters parameters) {
        client.setServerKeyVerifier((session, remoteAddress, serverKey) -> {
            try {
                var result = hostKeyPolicy.verify(parameters.host(), parameters.port(), serverKey);
                return result.accepted();
            } catch (IOException exception) {
                log.error("SSH probe host-key verification failed host={} port={}",
                        parameters.host(),
                        parameters.port(),
                        exception);
                return false;
            }
        });
    }

    private SshProbeResult executeCommand(ClientSession session, SshProbeDefinition definition, long startedAt) throws IOException {
        CountingOutput stdout = new CountingOutput();
        CountingOutput stderr = new CountingOutput();
        try (ChannelExec channel = session.createExecChannel(definition.command())) {
            channel.setOut(stdout);
            channel.setErr(stderr);
            channel.open()
                   .verify(definition.timeout());
            Set<ClientChannelEvent> result = channel.waitFor(
                    EnumSet.of(ClientChannelEvent.CLOSED),
                    definition.timeout());
            Duration duration = elapsedSince(startedAt);
            if (!result.contains(ClientChannelEvent.CLOSED)) {
                log.warn("SSH probe timed out id={} timeout={}", definition.id(), definition.timeout());
                return SshProbeResult.timedOut(definition, duration);
            }
            Integer exitStatus = channel.getExitStatus();
            int exitCode = exitStatus == null ? -1 : exitStatus;
            log.info("SSH probe completed id={} exitCode={} stdoutBytes={} stderrBytes={}",
                    definition.id(),
                    exitCode,
                    stdout.size(),
                    stderr.size());
            return SshProbeResult.completed(
                    definition,
                    exitCode,
                    duration,
                    stdout.size(),
                    stderr.size(),
                    Map.of());
        }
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
