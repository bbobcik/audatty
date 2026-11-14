package cz.auderis.audatty.ssh;

import cz.auderis.audatty.ssh.hostkey.HostKeyPolicy;
import cz.auderis.audatty.ssh.hostkey.HostKeyVerificationResult;
import cz.auderis.audatty.ssh.hostkey.HostKeyVerificationStatus;
import lombok.extern.slf4j.Slf4j;
import org.apache.sshd.client.SshClient;
import org.apache.sshd.client.channel.ChannelExec;
import org.apache.sshd.client.session.ClientSession;
import org.apache.sshd.sftp.client.SftpClient;
import org.apache.sshd.sftp.client.SftpClientFactory;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

/** Opens one freshly verified transport per purpose and owns failed setup through cleanup. */
@Slf4j
public final class ApacheMinaSshConnectionSetup {
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(15);
    private static final Duration AUTH_TIMEOUT = Duration.ofSeconds(15);

    private final Supplier<SshClient> clientFactory;
    private final HostKeyPolicy hostKeyPolicy;

    public ApacheMinaSshConnectionSetup(SshClientFactory clientFactory, HostKeyPolicy hostKeyPolicy) {
        this(clientFactory::createClient, hostKeyPolicy);
    }

    ApacheMinaSshConnectionSetup(Supplier<SshClient> clientFactory, HostKeyPolicy hostKeyPolicy) {
        this.clientFactory = clientFactory;
        this.hostKeyPolicy = hostKeyPolicy;
    }

    ApacheMinaSshTransport openShell(SshConnectionParameters parameters, ShellConnectionEvents events) throws IOException {
        return authenticate(parameters, SshSessionAuthentication.Purpose.SHELL, events);
    }

    ChannelLease<SftpClient> openSftp(SshConnectionParameters parameters) throws IOException {
        return openChannel(parameters, SshSessionAuthentication.Purpose.SFTP,
                session -> SftpClientFactory.instance().createSftpClient(session));
    }

    public ChannelLease<ChannelExec> openProbe(SshConnectionParameters parameters, String command) throws IOException {
        return openChannel(parameters, SshSessionAuthentication.Purpose.PROBE, session -> session.createExecChannel(command));
    }

    /** Proves possession of the selected key using a fresh direct login with no session channel. */
    public SshConnectionBinding verifySelectedKey(SshConnectionParameters parameters, String expectedFingerprint)
            throws IOException {
        return verifySelectedKey(parameters, expectedFingerprint, false);
    }

    SshConnectionBinding verifySelectedKeyWithKnownHost(SshConnectionParameters parameters, String expectedFingerprint)
            throws IOException {
        return verifySelectedKey(parameters, expectedFingerprint, true);
    }

    private SshConnectionBinding verifySelectedKey(SshConnectionParameters parameters, String expectedFingerprint,
                                                   boolean requireKnownHost) throws IOException {
        if (!(parameters.authentication() instanceof SshAuthentication.PublicKeyFile)
                || expectedFingerprint == null || !expectedFingerprint.startsWith("SHA256:")) {
            throw new IllegalArgumentException("Selected-key verification requires a private key file and SHA-256 fingerprint");
        }
        try (var transport = authenticate(parameters, SshSessionAuthentication.Purpose.KEY_VERIFICATION,
                ShellConnectionEvents.NONE, expectedFingerprint, requireKnownHost)) {
            return transport.binding();
        }
    }

    private <C extends AutoCloseable> ChannelLease<C> openChannel(
            SshConnectionParameters parameters, SshSessionAuthentication.Purpose purpose, OpenChannel<C> opener) throws IOException {
        ApacheMinaSshTransport transport = authenticate(parameters, purpose, ShellConnectionEvents.NONE);
        C channel = null;
        try {
            checkInterrupted();
            channel = opener.open(transport.session());
            checkInterrupted();
            return new ChannelLease<>(channel, transport);
        } catch (IOException | RuntimeException failure) {
            ApacheMinaSshTransport.releaseAfterFailure(failure, channel, transport);
            throw failure;
        }
    }

    private ApacheMinaSshTransport authenticate(SshConnectionParameters parameters, SshSessionAuthentication.Purpose purpose,
                                               ShellConnectionEvents events) throws IOException {
        return authenticate(parameters, purpose, events, null, false);
    }

    private ApacheMinaSshTransport authenticate(SshConnectionParameters parameters, SshSessionAuthentication.Purpose purpose,
                                               ShellConnectionEvents events, String expectedFingerprint,
                                               boolean requireKnownHost) throws IOException {
        checkInterrupted();
        SshClient client = clientFactory.get();
        ClientSession session = null;
        var verification = new AtomicReference<HostKeyVerificationResult>();
        try {
            var direct = SshDirectConnectionConfig.resolve(client, parameters);
            client.setServerKeyVerifier((_, _, key) -> {
                try {
                    var result = requireKnownHost
                            ? hostKeyPolicy.verifyKnownHost(parameters.host(), parameters.port(), key)
                            : hostKeyPolicy.verify(parameters.host(), parameters.port(), key);
                    verification.set(result);
                    return result.accepted() && (!requireKnownHost || result.status() == HostKeyVerificationStatus.KNOWN_MATCH);
                } catch (IOException failure) {
                    log.warn("SSH host-key verification failed purpose={} type={}", purpose, failure.getClass().getSimpleName());
                    return false;
                }
            });
            var selected = SshSessionAuthentication.configure(client, parameters.authentication(), expectedFingerprint,
                    SshAuthPrompt.Destination.from(parameters, purpose));
            client.start();
            events.connecting();
            checkInterrupted();
            session = client.connect(direct).verify(CONNECT_TIMEOUT).getSession();
            events.connected(session);
            checkInterrupted();
            events.authenticating();
            try {
                if (selected == null) {
                    SshSessionAuthentication.authenticate(session, parameters.authentication(), AUTH_TIMEOUT, purpose);
                } else {
                    SshSessionAuthentication.authenticateSelectedKey(session, selected, AUTH_TIMEOUT, purpose);
                }
            } catch (SshAuthenticationException failure) {
                events.authenticationFailed(failure);
                throw failure;
            }
            HostKeyVerificationResult hostKey = verification.get();
            if (hostKey == null || !hostKey.accepted()) {
                throw new IOException("SSH authentication completed without verified peer identity");
            }
            checkInterrupted();
            events.authenticated();
            var binding = new SshConnectionBinding(UUID.randomUUID(), purpose, parameters.host(), parameters.port(),
                    parameters.username(), session.getConnectAddress(), hostKey);
            return new ApacheMinaSshTransport(client, session, binding);
        } catch (IOException | RuntimeException failure) {
            ApacheMinaSshTransport.releaseAfterFailure(failure, session, client::stop);
            throw failure;
        }
    }

    static void checkInterrupted() throws InterruptedIOException {
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedIOException("SSH operation was interrupted");
        }
    }

    interface ShellConnectionEvents {
        ShellConnectionEvents NONE = new ShellConnectionEvents() {};

        default void connecting() {}
        default void connected(ClientSession session) {}
        default void authenticating() {}
        default void authenticationFailed(SshAuthenticationException failure) {}
        default void authenticated() {}
    }

    @FunctionalInterface
    private interface OpenChannel<C> {
        C open(ClientSession session) throws IOException;
    }

    /** Owns a single purpose-specific channel and the transport provisioned for it. */
    public static final class ChannelLease<C extends AutoCloseable> implements AutoCloseable {
        private final C channel;
        private final ApacheMinaSshTransport transport;
        private boolean closed;

        private ChannelLease(C channel, ApacheMinaSshTransport transport) {
            this.channel = channel;
            this.transport = transport;
        }

        public C channel() {
            return channel;
        }

        public SshConnectionBinding binding() {
            return transport.binding();
        }

        @Override
        public synchronized void close() throws IOException {
            if (!closed) {
                closed = true;
                ApacheMinaSshTransport.release(channel, transport);
            }
        }
    }
}
