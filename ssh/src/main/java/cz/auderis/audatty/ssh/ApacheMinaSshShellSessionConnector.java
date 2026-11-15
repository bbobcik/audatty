package cz.auderis.audatty.ssh;

import cz.auderis.audatty.ssh.hostkey.HostKeyPolicy;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.apache.sshd.client.SshClient;
import org.apache.sshd.client.channel.ChannelShell;
import org.apache.sshd.client.session.ClientSession;
import org.apache.sshd.common.channel.PtyChannelConfiguration;
import org.apache.sshd.common.session.SessionHeartbeatController;
import org.apache.sshd.common.util.net.SshdSocketAddress;

import com.google.inject.Inject;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.time.Duration;
import java.util.List;
import java.util.ArrayList;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.CountDownLatch;
import java.util.Arrays;
import java.util.function.Supplier;

/**
 * Provides apache mina ssh shell session connector behavior for SSH transport code.
 */

@Slf4j
public final class ApacheMinaSshShellSessionConnector implements SshShellSessionConnector {

    private static final Duration OPEN_TIMEOUT = Duration.ofSeconds(15);

    private final ApacheMinaSshConnectionSetup connections;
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
        this.connections = new ApacheMinaSshConnectionSetup(clientFactory, hostKeyPolicy);
        this.terminalIdentity = Objects.requireNonNullElseGet(terminalIdentity, SshTerminalIdentity::conservativeDefault);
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
        return connect(parameters, initialSize, listener, false);
    }

    @Override
    public SshShellSession connectWithoutPrompts(SshConnectionParameters parameters, TerminalSize initialSize,
                                                SshShellSessionListener listener) throws IOException {
        return connect(parameters, initialSize, listener, true);
    }

    private SshShellSession connect(SshConnectionParameters parameters, TerminalSize initialSize,
                                    SshShellSessionListener listener, boolean withoutPrompts) throws IOException {
        log.trace("Starting SSH shell connection to {}:{} as {}", parameters.host(), parameters.port(), parameters.username());
        listener.onEvent(SshShellSessionEvent.state(SshConnectionState.CONNECTING));
        ApacheMinaSshTransport transport = null;
        ChannelShell channel = null;
        boolean openingChannel = false;
        List<AutoCloseable> forwardingTrackers = new ArrayList<>();
        try {
            transport = connections.openShell(parameters, withoutPrompts, new ApacheMinaSshConnectionSetup.ShellConnectionEvents() {
                @Override
                public void connecting() {
                    listener.onEvent(SshShellSessionEvent.connectionStep("TRANSPORT_CONNECTING", "STARTED", ""));
                }

                @Override
                public void connected(ClientSession session) {
                    listener.onEvent(SshShellSessionEvent.connectionStep("TRANSPORT_CONNECTED", "SUCCEEDED", ""));
                    configureKeepalive(session, parameters.keepalivePolicy());
                }

                @Override
                public void authenticating() {
                    listener.onEvent(SshShellSessionEvent.connectionStep("AUTHENTICATING", "STARTED", ""));
                }

                @Override
                public void authenticationFailed(SshAuthenticationException failure) {
                    listener.onEvent(SshShellSessionEvent.connectionStep("AUTHENTICATING", "FAILED", failure.getMessage()));
                }

                @Override
                public void authenticated() {
                    listener.onEvent(SshShellSessionEvent.connectionStep("AUTHENTICATED", "SUCCEEDED", ""));
                }
            });
            ClientSession session = transport.session();
            startPortForwarding(session, parameters.portForwardingRules(), listener, forwardingTrackers);
            ApacheMinaSshConnectionSetup.checkInterrupted();
            log.trace("SSH authentication complete, opening shell channel with initial size {}x{}", initialSize.columns(), initialSize.rows());
            listener.onEvent(SshShellSessionEvent.connectionStep("SHELL_CHANNEL_OPENING", "STARTED", ""));
            openingChannel = true;
            channel = session.createShellChannel(pty(initialSize), terminalIdentity.environment());
            channel.setRedirectErrorStream(true);
            channel.open()
                   .verify(OPEN_TIMEOUT);
            ApacheMinaSshConnectionSetup.checkInterrupted();
            openingChannel = false;
            listener.onEvent(SshShellSessionEvent.connectionStep("SHELL_CHANNEL_OPENED", "SUCCEEDED", ""));
            ApacheMinaSshShellSession shellSession = new ApacheMinaSshShellSession(transport, channel, listener, forwardingTrackers);
            listener.onEvent(SshShellSessionEvent.state(SshConnectionState.CONNECTED));
            shellSession.startOutputReader();
            log.info("SSH shell channel opened host={} port={} username={}", parameters.host(), parameters.port(), parameters.username());
            log.trace("SSH shell channel connected");
            return shellSession;
        } catch (IOException | RuntimeException exception) {
            boolean cancelled = Thread.currentThread().isInterrupted() || exception instanceof java.io.InterruptedIOException;
            var routeFailure = openingChannel && parameters.reviewedRoute() != null
                    ? new SshRouteException(transport.binding().verifiedPath().size() - 1, cancelled
                            ? SshRouteException.Stage.CANCELLED : SshRouteException.Stage.CHANNEL)
                    : SshRouteException.fromConnectionFailure(exception);
            boolean channelFailure = openingChannel && routeFailure != null;
            if (channelFailure && cancelled && exception instanceof java.io.InterruptedIOException) {
                Thread.currentThread().interrupt();
            }
            var reported = channelFailure ? routeFailure : exception;
            ApacheMinaSshTransport.releaseAfterFailure(reported, resources(transport, channel, forwardingTrackers));
            if (routeFailure != null) {
                String status = routeFailure.stage() == SshRouteException.Stage.CANCELLED ? "CANCELLED" : "FAILED";
                listener.onEvent(SshShellSessionEvent.connectionStep(
                        "ROUTE_" + routeFailure.stage().name() + "_" + (routeFailure.hopIndex() + 1), status, routeFailure.getMessage()));
            } else if (!cancelled) {
                log.warn("SSH shell connection failed type={}", exception.getClass().getSimpleName());
                listener.onEvent(SshShellSessionEvent.connectionStep("CONNECT", "FAILED", exception.getClass().getSimpleName()));
            }
            if (channelFailure) {
                throw routeFailure;
            }
            throw exception;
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

    private static AutoCloseable[] resources(ApacheMinaSshTransport transport, ChannelShell channel,
                                             List<AutoCloseable> forwardingTrackers) {
        List<AutoCloseable> resources = new ArrayList<>(forwardingTrackers);
        resources.add(channel);
        resources.add(transport);
        return resources.toArray(AutoCloseable[]::new);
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
        List<AutoCloseable> trackers = new ArrayList<>();
        startPortForwarding(session, rules, listener, trackers);
        return List.copyOf(trackers);
    }

    private static void startPortForwarding(ClientSession session, List<SshPortForwardingRule> rules,
                                            SshShellSessionListener listener, List<AutoCloseable> trackers) {
        if (rules == null || rules.isEmpty()) {
            log.debug("No SSH port forwarding rules configured for session");
            return;
        }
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
    static AutoCloseable startPortForwardingRule(ClientSession session, SshPortForwardingRule rule) throws IOException {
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

        private final ApacheMinaSshTransport transport;
        private final ChannelShell channel;
        private final SshShellSessionListener listener;
        private final List<AutoCloseable> forwardingTrackers;
        private final AtomicBoolean closed;
        private final CountDownLatch released = new CountDownLatch(1);
        private volatile SshConnectionState state;
        private volatile Thread reader;
        private IOException cleanupFailure;

        ApacheMinaSshShellSession(
                ApacheMinaSshTransport transport,
                ChannelShell channel,
                SshShellSessionListener listener,
                List<AutoCloseable> forwardingTrackers
        ) {
            this.transport = transport;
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
        public Optional<SshConnectionBinding> connectionBinding() {
            return Optional.ofNullable(transport.binding());
        }

        @Override
        public SshTmuxTimeout.Response tmuxTimeout(SshTmuxTimeout.Request request) throws IOException {
            if (closed.get() || transport.binding() == null) return SshTmuxTimeout.Response.unavailable();
            var exec = transport.session().createExecChannel(request.command());
            var response = new java.io.ByteArrayOutputStream(128);
            int limit = 512;
            exec.setOut(new OutputStream() {
                @Override
                public void write(int value) {
                    if (response.size() <= limit) response.write(value);
                }

                @Override
                public void write(byte[] bytes, int offset, int length) {
                    int accepted = Math.min(length, limit + 1 - response.size());
                    if (accepted > 0) response.write(bytes, offset, accepted);
                }
            });
            exec.setErr(OutputStream.nullOutputStream());
            try {
                exec.open().verify(java.time.Duration.ofMillis(500));
                var events = exec.waitFor(java.util.EnumSet.of(org.apache.sshd.client.channel.ClientChannelEvent.CLOSED), 1500);
                if (events.contains(org.apache.sshd.client.channel.ClientChannelEvent.TIMEOUT)
                        || !Integer.valueOf(0).equals(exec.getExitStatus()) || response.size() > limit) {
                    return SshTmuxTimeout.Response.unavailable();
                }
                return SshTmuxTimeout.decode(response.toString(java.nio.charset.StandardCharsets.US_ASCII));
            } finally {
                exec.close(true);
            }
        }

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
                if (outputReader != null && outputReader != Thread.currentThread()) {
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
                if (outputReader != null) {
                    outputReader.join();
                }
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
                ApacheMinaSshTransport.release(resources(transport, channel, forwardingTrackers));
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
