package cz.auderis.audatty.ssh;

import cz.auderis.audatty.ssh.hostkey.HostKeyPolicy;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.apache.sshd.client.SshClient;
import org.apache.sshd.client.channel.ChannelShell;
import org.apache.sshd.client.session.ClientSession;
import org.apache.sshd.common.channel.PtyChannelConfiguration;
import org.apache.sshd.common.keyprovider.KeyIdentityProvider;
import org.apache.sshd.common.session.SessionHeartbeatController;
import org.apache.sshd.common.util.net.SshdSocketAddress;

import com.google.inject.Inject;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.KeyPair;
import java.time.Duration;
import java.util.List;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.CountDownLatch;
import java.util.Arrays;
import java.util.function.Supplier;

/**
 * Provides apache mina ssh shell session connector behavior for SSH transport code.
 */

@Slf4j
public final class ApacheMinaSshShellSessionConnector implements SshShellSessionConnector {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(15);
    private static final Duration AUTH_TIMEOUT = Duration.ofSeconds(15);
    private static final Duration OPEN_TIMEOUT = Duration.ofSeconds(15);

    private final Supplier<SshClient> clientFactory;
    private final HostKeyPolicy hostKeyPolicy;
    private final SshPrivateKeyValidator privateKeyValidator;
    private final SshTerminalIdentity terminalIdentity;

    @Inject
    public ApacheMinaSshShellSessionConnector(SshClientFactory clientFactory, HostKeyPolicy hostKeyPolicy) {
        this(clientFactory::createClient, hostKeyPolicy, SshTerminalIdentity.conservativeDefault());
    }

    ApacheMinaSshShellSessionConnector(
            SshClientFactory clientFactory,
            HostKeyPolicy hostKeyPolicy,
            SshTerminalIdentity terminalIdentity
    ) {
        this(clientFactory::createClient, hostKeyPolicy, terminalIdentity);
    }

    ApacheMinaSshShellSessionConnector(
            Supplier<SshClient> clientFactory,
            HostKeyPolicy hostKeyPolicy,
            SshTerminalIdentity terminalIdentity
    ) {
        this.clientFactory = clientFactory;
        this.hostKeyPolicy = hostKeyPolicy;
        this.privateKeyValidator = new SshPrivateKeyValidator();
        this.terminalIdentity = terminalIdentity == null ? SshTerminalIdentity.conservativeDefault() : terminalIdentity;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public SshTerminalIdentity terminalIdentity() {
        return terminalIdentity;
    }

    @Override
    public SshShellSession connect(
            SshConnectionParameters parameters,
            TerminalSize initialSize,
            SshShellSessionListener listener
    ) throws IOException {
        log.trace("Starting SSH shell connection to {}:{} as {}", parameters.host(), parameters.port(), parameters.username());
        listener.onEvent(SshShellSessionEvent.state(SshConnectionState.CONNECTING));
        SshClient client = clientFactory.get();
        ClientSession session = null;
        ChannelShell channel = null;
        List<AutoCloseable> forwardingTrackers = List.of();
        try {
            log.info("SSH transport connect started host={} port={} username={}", parameters.host(), parameters.port(), parameters.username());
            configureHostKeyPolicy(client, parameters.host(), parameters.port());
            configureAuthentication(client, parameters.authentication());
            client.start();
            log.trace("SSH client started, opening TCP/SSH connection");
            listener.onEvent(SshShellSessionEvent.connectionStep("TRANSPORT_CONNECTING", "STARTED", ""));
            session = client.connect(parameters.username(), parameters.host(), parameters.port())
                            .verify(CONNECT_TIMEOUT)
                            .getSession();
            listener.onEvent(SshShellSessionEvent.connectionStep("TRANSPORT_CONNECTED", "SUCCEEDED", ""));
            log.info("SSH transport connected host={} port={} username={}", parameters.host(), parameters.port(), parameters.username());
            configureKeepalive(session, parameters.keepalivePolicy());
            log.trace("SSH transport connected, authenticating");
            listener.onEvent(SshShellSessionEvent.connectionStep("AUTHENTICATING", "STARTED", ""));
            authenticate(session, parameters.authentication());
            listener.onEvent(SshShellSessionEvent.connectionStep("AUTHENTICATED", "SUCCEEDED", ""));
            log.info("SSH authentication succeeded host={} port={} username={}", parameters.host(), parameters.port(), parameters.username());
            forwardingTrackers = startPortForwarding(session, parameters.portForwardingRules(), listener);
            log.trace("SSH authentication complete, opening shell channel with initial size {}x{}", initialSize.columns(), initialSize.rows());
            listener.onEvent(SshShellSessionEvent.connectionStep("SHELL_CHANNEL_OPENING", "STARTED", ""));
            channel = session.createShellChannel(pty(initialSize), terminalIdentity.environment());
            channel.setRedirectErrorStream(true);
            channel.open()
                   .verify(OPEN_TIMEOUT);
            listener.onEvent(SshShellSessionEvent.connectionStep("SHELL_CHANNEL_OPENED", "SUCCEEDED", ""));
            ApacheMinaSshShellSession shellSession = new ApacheMinaSshShellSession(client, session, channel, listener, forwardingTrackers);
            listener.onEvent(SshShellSessionEvent.state(SshConnectionState.CONNECTED));
            shellSession.startOutputReader();
            log.info("SSH shell channel opened host={} port={} username={}", parameters.host(), parameters.port(), parameters.username());
            log.trace("SSH shell channel connected");
            return shellSession;
        } catch (IOException | RuntimeException exception) {
            boolean cancelled = Thread.interrupted() || exception instanceof java.io.InterruptedIOException;
            try {
                releaseResources(client, session, channel, forwardingTrackers);
            } catch (IOException cleanup) {
                log.warn("SSH connection cleanup failed type={}", cleanup.getClass().getSimpleName());
                throw new SshConnectCleanupException(exception, cleanup);
            } finally {
                if (cancelled) {
                    Thread.currentThread().interrupt();
                }
            }
            if (!cancelled) {
                log.warn("SSH shell connection failed type={}", exception.getClass().getSimpleName());
                listener.onEvent(SshShellSessionEvent.connectionStep("CONNECT", "FAILED", exception.getClass().getSimpleName()));
            }
            throw exception;
        }
    }

    private void configureHostKeyPolicy(SshClient client, String host, int port) {
        client.setServerKeyVerifier((session, remoteAddress, serverKey) -> {
            try {
                var result = hostKeyPolicy.verify(host, port, serverKey);
                log.trace("SSH host-key verification result for {}:{}: {}", host, port, result.status());
                return result.accepted();
            } catch (IOException exception) {
                log.error("SSH host-key verification failed host={} port={}", host, port, exception);
                return false;
            }
        });
    }

    /**
     * Coordinates the configure authentication helper behavior for the surrounding workflow.
     */
    private void configureAuthentication(SshClient client, SshAuthentication authentication) throws IOException {
        if (authentication instanceof SshAuthentication.PublicKeyFile(java.nio.file.Path privateKeyFile)) {
            log.trace("Validating SSH private key file {}", privateKeyFile);
            List<KeyPair> keyPairs = privateKeyValidator.loadKeyPairs(privateKeyFile);
            client.setKeyIdentityProvider(KeyIdentityProvider.wrapKeyPairs(keyPairs));
            log.trace("Loaded {} SSH private key identity/identities from {}", keyPairs.size(), privateKeyFile);
        }
    }

    /**
     * Coordinates the configure keepalive helper behavior for the surrounding workflow.
     */
    private void configureKeepalive(ClientSession session, SshKeepalivePolicy keepalivePolicy) {
        SshKeepalivePolicy policy = keepalivePolicy == null ? SshKeepalivePolicy.disabled() : keepalivePolicy;
        if (!policy.enabled()) {
            log.debug("SSH keepalive disabled for session");
            return;
        }
        session.setSessionHeartbeat(SessionHeartbeatController.HeartbeatType.IGNORE, policy.interval());
        log.info("SSH keepalive enabled intervalSeconds={}", policy.interval()
                                                                   .toSeconds());
    }

    /**
     * Coordinates the authenticate helper behavior for the surrounding workflow.
     */
    private void authenticate(ClientSession session, SshAuthentication authentication) throws IOException {
        if (authentication instanceof SshAuthentication.Password password) {
            log.trace("Using password authentication");
            char[] chars = password.password();
            String identity;
            try {
                identity = new String(chars);
            } finally {
                Arrays.fill(chars, '\0');
            }
            session.addPasswordIdentity(identity);
            try {
                session.auth().verify(AUTH_TIMEOUT);
            } finally {
                session.removePasswordIdentity(identity);
            }
            return;
        } else if (authentication instanceof SshAuthentication.PublicKeyFile(java.nio.file.Path privateKeyFile)) {
            log.trace("Using public-key authentication with {}", privateKeyFile);
        }
        session.auth()
               .verify(AUTH_TIMEOUT);
    }

    private static void releaseResources(SshClient client, ClientSession session, ChannelShell channel,
                                         List<AutoCloseable> forwardingTrackers) throws IOException {
        IOException failure = null;
        for (AutoCloseable tracker : forwardingTrackers) {
            failure = releaseResource(tracker, failure);
        }
        failure = releaseResource(channel, failure);
        failure = releaseResource(session, failure);
        failure = releaseResource(client::stop, failure);
        if (failure != null) {
            throw failure;
        }
    }

    private static IOException releaseResource(AutoCloseable resource, IOException earlierFailure) {
        if (resource != null) {
            try {
                resource.close();
            } catch (Exception failure) {
                if (earlierFailure == null) {
                    return new IOException("Releasing SSH resources failed", failure);
                }
                earlierFailure.addSuppressed(failure);
            }
        }
        return earlierFailure;
    }

    /**
     * Starts enabled port-forwarding rules.
     * A rule that cannot be started (for example because its bind port is in
     * use) is reported through the listener and skipped; the shell connection
     * continues with the remaining rules.
     */
    static List<AutoCloseable> startPortForwarding(
            ClientSession session,
            List<SshPortForwardingRule> rules,
            SshShellSessionListener listener
    ) {
        if (rules == null || rules.isEmpty()) {
            log.debug("No SSH port forwarding rules configured for session");
            return List.of();
        }
        List<AutoCloseable> trackers = new ArrayList<>();
        for (SshPortForwardingRule rule : rules) {
            if (!rule.enabled()) {
                log.debug("Skipping disabled SSH port forwarding rule name={} kind={}", rule.name(), rule.kind());
                continue;
            }
            log.info(
                    "Starting SSH port forwarding rule name={} kind={} bind={}:{} target={}:{}",
                    rule.name(),
                    rule.kind(),
                    rule.bindHost(),
                    rule.bindPort(),
                    rule.targetHost(),
                    rule.targetPort());
            try {
                trackers.add(startPortForwardingRule(session, rule));
            } catch (IOException | RuntimeException exception) {
                log.warn("SSH port forwarding rule could not be started name={} kind={}", rule.name(), rule.kind(), exception);
                listener.onEvent(SshShellSessionEvent.portForwardingFailed(rule.name(), exception));
            }
        }
        log.info("Started {} SSH port forwarding rule(s)", trackers.size());
        return List.copyOf(trackers);
    }

    /**
     * Coordinates the pty helper behavior for the surrounding workflow.
     */
    private PtyChannelConfiguration pty(TerminalSize size) {
        PtyChannelConfiguration pty = new PtyChannelConfiguration();
        pty.setPtyType(terminalIdentity.term());
        pty.setPtyColumns(size.columns());
        pty.setPtyLines(size.rows());
        return pty;
    }

    /**
     * Coordinates the start port forwarding rule helper behavior for the surrounding workflow.
     */
    private static AutoCloseable startPortForwardingRule(ClientSession session, SshPortForwardingRule rule) throws IOException {
        SshdSocketAddress bindAddress = new SshdSocketAddress(rule.bindHost(), rule.bindPort());
        return switch (rule.kind()) {
            case LOCAL -> session.createLocalPortForwardingTracker(
                    bindAddress,
                    new SshdSocketAddress(rule.targetHost(), rule.targetPort()));
            case REMOTE -> session.createRemotePortForwardingTracker(
                    bindAddress,
                    new SshdSocketAddress(rule.targetHost(), rule.targetPort()));
            case DYNAMIC -> session.createDynamicPortForwardingTracker(bindAddress);
        };
    }

    /**
     * Provides apache mina ssh shell session behavior for SSH transport code.
     */
    static final class ApacheMinaSshShellSession implements SshShellSession {

        private final SshClient client;
        private final ClientSession session;
        private final ChannelShell channel;
        private final SshShellSessionListener listener;
        private final List<AutoCloseable> forwardingTrackers;
        private final AtomicBoolean closed;
        private final CountDownLatch released = new CountDownLatch(1);
        private volatile SshConnectionState state;
        private volatile Thread reader;
        private IOException cleanupFailure;

        ApacheMinaSshShellSession(
                SshClient client,
                ClientSession session,
                ChannelShell channel,
                SshShellSessionListener listener,
                List<AutoCloseable> forwardingTrackers
        ) {
            this.client = client;
            this.session = session;
            this.channel = channel;
            this.listener = listener;
            this.forwardingTrackers = forwardingTrackers == null ? List.of() : List.copyOf(forwardingTrackers);
            this.closed = new AtomicBoolean(false);
            this.state = SshConnectionState.CONNECTED;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public SshConnectionState state() {
            return state;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public void write(byte[] bytes) throws IOException {
            log.trace("Writing {} byte(s) to SSH shell channel", bytes.length);
            OutputStream input = channel.getInvertedIn();
            input.write(bytes);
            input.flush();
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public void resize(TerminalSize size) throws IOException {
            log.trace("Sending SSH window-change {}x{}", size.columns(), size.rows());
            channel.sendWindowChange(size.columns(), size.rows());
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public void close() throws IOException {
            Thread outputReader = reader;
            if (closed.compareAndSet(false, true)) {
                state = SshConnectionState.DISCONNECTING;
                if (outputReader != Thread.currentThread()) {
                    outputReader.interrupt();
                }
                release(SshConnectionState.DISCONNECTED);
            }
            if (outputReader == Thread.currentThread()) {
                // A listener may close from the reader itself. An outside caller can await it.
                return;
            }
            try {
                released.await();
                outputReader.join();
            } catch (InterruptedException failure) {
                Thread.currentThread().interrupt();
                throw new IOException("Interrupted while waiting for SSH cleanup", failure);
            }
            if (cleanupFailure != null) {
                throw cleanupFailure;
            }
        }

        private void release(SshConnectionState finalState) {
            try {
                releaseResources(client, session, channel, forwardingTrackers);
            } catch (IOException | RuntimeException failure) {
                cleanupFailure = new IOException("Releasing SSH resources failed", failure);
                log.warn("SSH resource cleanup failed type={}", failure.getClass().getSimpleName());
            } finally {
                state = finalState;
                released.countDown();
                listener.onEvent(SshShellSessionEvent.state(finalState));
            }
        }

        void startOutputReader() {
            reader = Thread.ofVirtual().name("audatty-ssh-reader").unstarted(this::readOutput);
            reader.start();
        }

        private void readOutput() {
            byte[] buffer = new byte[8192];
            try (InputStream output = channel.getInvertedOut()) {
                int read;
                while (!closed.get() && (read = output.read(buffer)) >= 0) {
                    if (read != 0) {
                        log.trace("Read {} byte(s) from SSH shell channel", read);
                        listener.onEvent(SshShellSessionEvent.output(Arrays.copyOf(buffer, read)));
                    }
                }
            } catch (IOException | RuntimeException failure) {
                finishReading(SshShellSessionEvent.failure(failure), SshConnectionState.FAILED);
                return;
            }
            finishReading(new SshShellSessionEvent(SshShellSessionEventType.CLOSED, null, ""), SshConnectionState.DISCONNECTED);
        }

        private void finishReading(SshShellSessionEvent event, SshConnectionState finalState) {
            if (closed.compareAndSet(false, true)) {
                state = finalState;
                try {
                    // Signal EOF/failure promptly, including when it races handle publication.
                    listener.onEvent(event);
                } finally {
                    release(finalState);
                }
            }
        }
    }
}
