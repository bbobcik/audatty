package cz.auderis.audatty.ssh;

import cz.auderis.audatty.ssh.hostkey.HostKeyPolicy;
import cz.auderis.audatty.ssh.SshShellSessionEvent.CloseReason;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.apache.sshd.client.SshClient;
import org.apache.sshd.client.channel.ChannelShell;
import org.apache.sshd.client.session.ClientSession;
import org.apache.sshd.common.channel.PtyChannelConfiguration;
import org.apache.sshd.common.session.Session;
import org.apache.sshd.common.session.SessionListener;
import org.apache.sshd.common.session.helpers.TimeoutIndicator.TimeoutStatus;

import com.google.inject.Inject;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.net.SocketTimeoutException;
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
    private final SshForwardingRegistry forwarding;
    private final SshTerminalIdentity terminalIdentity;

    public ApacheMinaSshShellSessionConnector(SshClientFactory clientFactory, HostKeyPolicy hostKeyPolicy) {
        this(clientFactory, hostKeyPolicy, new SshForwardingRegistry());
    }

    @Inject
    public ApacheMinaSshShellSessionConnector(SshClientFactory clientFactory, HostKeyPolicy hostKeyPolicy,
                                              SshForwardingRegistry forwarding) {
        this(clientFactory::createClient, hostKeyPolicy, SshTerminalIdentity.conservativeDefault(), forwarding);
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
        this(clientFactory, hostKeyPolicy, terminalIdentity, new SshForwardingRegistry());
    }

    private ApacheMinaSshShellSessionConnector(Supplier<SshClient> clientFactory, HostKeyPolicy hostKeyPolicy,
                                               SshTerminalIdentity terminalIdentity, SshForwardingRegistry forwarding) {
        this.connections = new ApacheMinaSshConnectionSetup(clientFactory, hostKeyPolicy);
        this.terminalIdentity = Objects.requireNonNullElseGet(terminalIdentity, SshTerminalIdentity::conservativeDefault);
        this.forwarding = forwarding;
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
            var evidence = new CloseEvidence();
            session.addSessionListener(evidence);
            startPortForwarding(transport, parameters.portForwardingRules(), listener, forwardingTrackers);
            SshInterruption.check();
            log.trace("SSH authentication complete, opening shell channel with initial size {}x{}", initialSize.columns(), initialSize.rows());
            listener.onEvent(SshShellSessionEvent.connectionStep("SHELL_CHANNEL_OPENING", "STARTED", ""));
            openingChannel = true;
            channel = session.createShellChannel(pty(initialSize), terminalIdentity.environment());
            channel.setRedirectErrorStream(true);
            channel.open()
                   .verify(OPEN_TIMEOUT);
            SshInterruption.check();
            openingChannel = false;
            listener.onEvent(SshShellSessionEvent.connectionStep("SHELL_CHANNEL_OPENED", "SUCCEEDED", ""));
            ApacheMinaSshShellSession shellSession = new ApacheMinaSshShellSession(transport, channel, listener, forwardingTrackers, evidence);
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

    private static AutoCloseable[] resources(ApacheMinaSshTransport transport, ChannelShell channel,
                                             List<AutoCloseable> forwardingTrackers) {
        List<AutoCloseable> resources = new ArrayList<>(forwardingTrackers);
        resources.add(channel);
        resources.add(transport);
        return resources.toArray(AutoCloseable[]::new);
    }

    private void startPortForwarding(ApacheMinaSshTransport transport, List<SshPortForwardingRule> rules,
                                     SshShellSessionListener listener, List<AutoCloseable> trackers) throws IOException {
        for (SshPortForwardingRule rule : rules) {
            SshInterruption.check();
            if (!rule.enabled() || reuseForwarding(transport, rule, listener)) continue;
            try {
                trackers.add(forwarding.start(transport, rule));
            } catch (IOException | RuntimeException failure) {
                if (failure instanceof InterruptedIOException interrupted && !(interrupted instanceof SocketTimeoutException)) {
                    throw interrupted;
                }
                SshInterruption.check();
                if (reuseForwarding(transport, rule, listener)) continue;
                handleForwardingFailure(rule, failure, listener);
            }
        }
        if (!trackers.isEmpty()) log.info("Started {} SSH port forwarding rule(s)", trackers.size());
    }

    private boolean reuseForwarding(ApacheMinaSshTransport transport, SshPortForwardingRule rule,
                                    SshShellSessionListener listener) {
        if (rule.startupFailurePolicy() != SshPortForwardingRule.StartupFailurePolicy.REUSE_EXISTING
                || !forwarding.hasMatchingListener(transport.binding(), rule)) return false;
        log.info("Reusing an active Audatty forwarding listener kind={}", rule.kind());
        listener.onEvent(SshShellSessionEvent.connectionStep(SshShellSessionEvent.PORT_FORWARDING_STEP, "REUSED", ""));
        return true;
    }

    private static void handleForwardingFailure(SshPortForwardingRule rule, Exception failure,
                                                SshShellSessionListener listener) throws SshForwardingStartupException {
        var reason = SshForwardingStartupException.Reason.from(failure);
        var policy = rule.startupFailurePolicy();
        if (policy == SshPortForwardingRule.StartupFailurePolicy.ABORT_CONNECTION) {
            var aborted = new SshForwardingStartupException(rule.name(), reason);
            log.warn("SSH port forwarding startup failed kind={} reason={}. {}", rule.kind(), reason, aborted.getMessage());
            throw aborted;
        }
        log.warn("SSH port forwarding startup failed kind={} policy={} reason={}. {}", rule.kind(), policy, reason, reason.guidance());
        listener.onEvent(SshShellSessionEvent.portForwardingFailed(rule.name(), reason,
                policy != SshPortForwardingRule.StartupFailurePolicy.CONTINUE_SILENTLY));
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

    /** MINA may report a disconnect before the channel reader sees EOF. */
    static final class CloseEvidence implements SessionListener {
        private volatile boolean remoteDisconnect;
        private volatile boolean transportError;

        @Override public void sessionDisconnect(Session session, int code, String message, String language, boolean initiator) {
            if (!initiator) remoteDisconnect = true;
        }

        @Override public void sessionException(Session session, Throwable cause) {
            transportError = true;
        }

        CloseReason reason(TimeoutStatus timeout, boolean readFailed) {
            if (timeout == TimeoutStatus.IdleTimeout) return CloseReason.IDLE_TIMEOUT;
            if (remoteDisconnect) return CloseReason.REMOTE_DISCONNECT;
            return readFailed || transportError ? CloseReason.TRANSPORT_ERROR : CloseReason.UNKNOWN;
        }
    }

    static final class ApacheMinaSshShellSession implements SshShellSession {

        private final ApacheMinaSshTransport transport;
        private final ChannelShell channel;
        private final SshShellSessionListener listener;
        private final List<AutoCloseable> forwardingTrackers;
        private final AtomicBoolean closed;
        private final CloseEvidence evidence;
        private final CountDownLatch released = new CountDownLatch(1);
        private volatile SshConnectionState state;
        private volatile Thread reader;
        private IOException cleanupFailure;

        ApacheMinaSshShellSession(
                ApacheMinaSshTransport transport,
                ChannelShell channel,
                SshShellSessionListener listener,
                List<AutoCloseable> forwardingTrackers,
                CloseEvidence evidence
        ) {
            this.transport = transport;
            this.evidence = evidence;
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
        public Optional<SshProtocolDetails> protocolDetails() {
            return closed.get() ? Optional.empty() : Optional.of(SshProtocolDetails.from(transport.session()));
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
        public SshSudoCompanion openSudoCompanion(SshSudoCompanion.Activation activation) throws IOException {
            if (closed.get() || transport.binding() == null) {
                throw new IOException("Desktop sudo requires a live verified SSH connection");
            }
            return SshSudoCompanion.open(transport.session(), activation);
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
                finishReading(true);
                return;
            }
            finishReading(false);
        }

        private void finishReading(boolean readFailed) {
            if (closed.compareAndSet(false, true)) {
                var reason = evidence.reason(transport.session().getTimeoutStatus().getStatus(), readFailed);
                var event = SshShellSessionEvent.ended(reason);
                var finalState = event.type() == SshShellSessionEventType.FAILURE
                        ? SshConnectionState.FAILED : SshConnectionState.DISCONNECTED;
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
