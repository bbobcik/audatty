package cz.auderis.audatty.ssh.probe;

import com.google.inject.Inject;
import cz.auderis.audatty.ssh.SshAuthentication;
import cz.auderis.audatty.ssh.SshClientFactory;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import cz.auderis.audatty.ssh.SshPrivateKeyValidator;
import cz.auderis.audatty.ssh.hostkey.HostKeyPolicy;
import lombok.extern.slf4j.Slf4j;
import org.apache.sshd.client.SshClient;
import org.apache.sshd.client.channel.ChannelExec;
import org.apache.sshd.client.channel.ClientChannelEvent;
import org.apache.sshd.client.session.ClientSession;
import org.apache.sshd.common.keyprovider.KeyIdentityProvider;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.KeyPair;
import java.time.Duration;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Provides apache mina ssh probe executor behavior for SSH probe code.
 */

@Slf4j
public final class ApacheMinaSshProbeExecutor implements SshProbeExecutor {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(15);
    private static final Duration AUTH_TIMEOUT = Duration.ofSeconds(15);

    private final SshClientFactory clientFactory;
    private final HostKeyPolicy hostKeyPolicy;
    private final SshPrivateKeyValidator privateKeyValidator;

    @Inject
    public ApacheMinaSshProbeExecutor(SshClientFactory clientFactory, HostKeyPolicy hostKeyPolicy) {
        this.clientFactory = clientFactory;
        this.hostKeyPolicy = hostKeyPolicy;
        this.privateKeyValidator = new SshPrivateKeyValidator();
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
            configureAuthentication(client, parameters.authentication());
            client.start();
            ClientSession session = client.connect(parameters.username(), parameters.host(), parameters.port())
                                          .verify(CONNECT_TIMEOUT)
                                          .getSession();
            authenticate(session, parameters.authentication());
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

    /**
     * Coordinates the configure authentication helper behavior for the surrounding workflow.
     */
    private void configureAuthentication(SshClient client, SshAuthentication authentication) throws IOException {
        if (authentication instanceof SshAuthentication.PublicKeyFile(java.nio.file.Path privateKeyFile)) {
            List<KeyPair> keyPairs = privateKeyValidator.loadKeyPairs(privateKeyFile);
            client.setKeyIdentityProvider(KeyIdentityProvider.wrapKeyPairs(keyPairs));
        }
    }

    /**
     * Coordinates the authenticate helper behavior for the surrounding workflow.
     */
    private void authenticate(ClientSession session, SshAuthentication authentication) throws IOException {
        if (authentication instanceof SshAuthentication.Password password) {
            session.addPasswordIdentity(new String(password.password()));
        }
        session.auth()
               .verify(AUTH_TIMEOUT);
    }

    private SshProbeResult executeCommand(ClientSession session, SshProbeDefinition definition, long startedAt) throws IOException {
        ByteArrayOutputStream stdout = new ByteArrayOutputStream();
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();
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

    private Duration elapsedSince(long startedAt) {
        final long elapsedNanos = System.nanoTime() - startedAt;
        final long nonNegativeElapsedNanos = Math.max(0, elapsedNanos);
        return Duration.ofNanos(nonNegativeElapsedNanos);
    }

}
