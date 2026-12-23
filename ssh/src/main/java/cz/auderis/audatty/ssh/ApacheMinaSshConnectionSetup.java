package cz.auderis.audatty.ssh;

import cz.auderis.audatty.ssh.hostkey.HostKeyPolicy;
import cz.auderis.audatty.ssh.hostkey.HostKeyVerificationResult;
import cz.auderis.audatty.ssh.hostkey.HostKeyVerificationStatus;
import lombok.extern.slf4j.Slf4j;
import org.apache.sshd.client.SshClient;
import org.apache.sshd.client.channel.ChannelExec;
import org.apache.sshd.client.channel.ChannelDirectTcpip;
import org.apache.sshd.client.session.ClientSession;
import org.apache.sshd.common.channel.StreamingChannel.Streaming;
import org.apache.sshd.common.session.SessionHeartbeatController.HeartbeatType;
import org.apache.sshd.common.util.net.SshdSocketAddress;
import org.apache.sshd.core.CoreModuleProperties;
import org.apache.sshd.sftp.client.SftpClient;
import org.apache.sshd.sftp.client.SftpClientFactory;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** Opens one freshly verified transport per purpose and owns failed setup through cleanup. */
@Slf4j
public final class ApacheMinaSshConnectionSetup {
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(15);
    private static final Duration AUTH_TIMEOUT = Duration.ofSeconds(15);
    private static final BooleanSupplier UNCONDITIONAL = () -> true;

    private final Supplier<SshClient> clientFactory;
    private final HostKeyPolicy hostKeyPolicy;

    public ApacheMinaSshConnectionSetup(SshClientFactory clientFactory, HostKeyPolicy hostKeyPolicy) {
        this(clientFactory::createClient, hostKeyPolicy);
    }

    ApacheMinaSshConnectionSetup(Supplier<SshClient> clientFactory, HostKeyPolicy hostKeyPolicy) {
        this.clientFactory = clientFactory;
        this.hostKeyPolicy = hostKeyPolicy;
    }

    private enum HostTrust { INTERACTIVE, CONFIGURED, PIN_REQUIRED, SESSION_KEY }

    ApacheMinaSshTransport openShell(SshConnectionParameters parameters, boolean withoutPrompts,
                                    ShellConnectionEvents events) throws IOException {
        var purpose = SshConnectionPurpose.SHELL;
        if (!withoutPrompts) return authenticate(parameters, purpose, events);
        if (parameters.reviewedRoute() != null
                || !(parameters.authentication() instanceof SshAuthentication.PublicKeyFile key)
                || key.passphrasePrompt() != null) {
            throw new SshAuthenticationException("This session requires interactive authentication. Open it manually.");
        }
        return authenticate(parameters, purpose, events, null, HostTrust.CONFIGURED, null, UNCONDITIONAL, null, null);
    }

    ChannelLease<SftpClient> openSftp(SshConnectionParameters parameters) throws IOException {
        return openChannel(parameters, SshConnectionPurpose.SFTP,
                session -> SftpClientFactory.instance().createSftpClient(session));
    }

    ChannelLease<SftpClient> openSftp(SftpEndpoint.Remote remote) throws IOException {
        if (remote.expectedFingerprint() == null) return openSftp(remote.parameters());
        if (remote.parameters().reviewedRoute() != null) {
            throw new IllegalArgumentException("A session-bound SFTP endpoint requires a direct connection");
        }
        var transport = authenticate(remote.parameters(), SshConnectionPurpose.SFTP, ShellConnectionEvents.NONE,
                null, HostTrust.CONFIGURED, remote.expectedFingerprint(), UNCONDITIONAL, null, null);
        return openChannel(transport, session -> SftpClientFactory.instance().createSftpClient(session));
    }

    public ChannelLease<ChannelExec> openProbe(SshConnectionParameters parameters, String command) throws IOException {
        return openChannel(parameters, SshConnectionPurpose.PROBE, session -> session.createExecChannel(command));
    }

    /** Opens a direct probe only after verifying the already-reviewed saved host fingerprint. */
    public ChannelLease<ChannelExec> openPinnedProbe(SshConnectionParameters parameters, String command,
                                                     String hostFingerprint, BooleanSupplier permitted) throws IOException {
        if (parameters.reviewedRoute() != null || hostFingerprint == null || !hostFingerprint.startsWith("SHA256:")) {
            throw new IllegalArgumentException("A pinned probe requires a direct connection and a reviewed host fingerprint");
        }
        var transport = authenticate(parameters, SshConnectionPurpose.PROBE, ShellConnectionEvents.NONE,
                null, HostTrust.PIN_REQUIRED, hostFingerprint, permitted, null, null);
        return openChannel(transport, session -> session.createExecChannel(command));
    }

    /**
     * Opens a command channel on a new login that accepts only the host key a session has already verified.
     * The port may differ from the session's, and no pin is read or stored for the destination.
     * A reviewed route is opened again, and each of its bastions must match its saved pin.
     */
    public ChannelLease<ChannelExec> openSessionKeyProbe(SshConnectionParameters parameters, String command,
                                                         String hostFingerprint, BooleanSupplier permitted) throws IOException {
        var route = parameters.reviewedRoute();
        if (hostFingerprint == null || !hostFingerprint.startsWith("SHA256:")
                || route != null && !hostFingerprint.equals(route.destination().verifiedHostFingerprint())) {
            throw new IllegalArgumentException("A new login requires the session's host fingerprint");
        }
        var transport = route == null
                ? authenticate(parameters, SshConnectionPurpose.SAFETY_NET, ShellConnectionEvents.NONE,
                        null, HostTrust.SESSION_KEY, hostFingerprint, permitted, null, null)
                : authenticateRoute(parameters, SshConnectionPurpose.SAFETY_NET, ShellConnectionEvents.NONE, route,
                        HostTrust.SESSION_KEY, permitted);
        return openChannel(transport, session -> session.createExecChannel(command));
    }

    public ChannelLease<AutoCloseable> openForwarding(SshConnectionParameters parameters, SshPortForwardingRule rule) throws IOException {
        return openForwarding(parameters, rule, new SshForwardingRegistry());
    }

    public ChannelLease<AutoCloseable> openForwarding(SshConnectionParameters parameters, SshPortForwardingRule rule,
                                                      SshForwardingRegistry forwarding) throws IOException {
        if (!rule.enabled() || !("127.0.0.1".equals(rule.bindHost()) || "::1".equals(rule.bindHost()))) {
            throw new IOException("Named forwarding requires an enabled, explicit loopback bind");
        }
        var transport = authenticate(parameters, SshConnectionPurpose.FORWARDING, ShellConnectionEvents.NONE);
        return openChannel(transport, _ -> forwarding.start(transport, rule));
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
                || expectedFingerprint == null || !expectedFingerprint.startsWith("SHA256:")
                || parameters.reviewedRoute() != null) {
            throw new IllegalArgumentException("Selected-key verification requires a private key file and SHA-256 fingerprint");
        }
        try (var transport = authenticate(parameters, SshConnectionPurpose.KEY_VERIFICATION,
                ShellConnectionEvents.NONE, expectedFingerprint, requireKnownHost)) {
            return transport.binding();
        }
    }

    private <C extends AutoCloseable> ChannelLease<C> openChannel(
            SshConnectionParameters parameters, SshConnectionPurpose purpose, OpenChannel<C> opener) throws IOException {
        return openChannel(authenticate(parameters, purpose, ShellConnectionEvents.NONE), opener);
    }

    private <C extends AutoCloseable> ChannelLease<C> openChannel(ApacheMinaSshTransport transport, OpenChannel<C> opener)
            throws IOException {
        C channel = null;
        try {
            SshInterruption.check();
            channel = opener.open(transport.session());
            SshInterruption.check();
            return new ChannelLease<>(channel, transport);
        } catch (IOException | RuntimeException failure) {
            ApacheMinaSshTransport.releaseAfterFailure(failure, channel, transport);
            throw failure;
        }
    }

    private ApacheMinaSshTransport authenticate(SshConnectionParameters parameters, SshConnectionPurpose purpose,
                                               ShellConnectionEvents events) throws IOException {
        var route = parameters.reviewedRoute();
        return route == null ? authenticate(parameters, purpose, events, null, false)
                : authenticateRoute(parameters, purpose, events, route, HostTrust.PIN_REQUIRED, UNCONDITIONAL);
    }

    private ApacheMinaSshTransport authenticate(SshConnectionParameters parameters, SshConnectionPurpose purpose,
                                               ShellConnectionEvents events, String expectedFingerprint,
                                               boolean requireKnownHost) throws IOException {
        var trust = requireKnownHost ? HostTrust.PIN_REQUIRED : HostTrust.INTERACTIVE;
        return authenticate(parameters, purpose, events, expectedFingerprint, trust, null, UNCONDITIONAL, null, null);
    }

    private ApacheMinaSshTransport authenticate(SshConnectionParameters parameters, SshConnectionPurpose purpose,
                                               ShellConnectionEvents events, String expectedFingerprint,
                                               HostTrust trust, String hostFingerprint, BooleanSupplier permitted,
                                               RoutedHop routed, ChannelDirectTcpip channel) throws IOException {
        SshInterruption.check();
        requireApproval(permitted);
        SshClient client = clientFactory.get();
        // An invalid certificate must never be downgraded into raw-key first-use trust.
        CoreModuleProperties.ABORT_ON_INVALID_CERTIFICATE.set(client, true);
        CoreModuleProperties.ALLOW_EMPTY_CERTIFICATE_PRINCIPALS.set(client, false);
        ClientSession session = null;
        var verification = new AtomicReference<HostKeyVerificationResult>();
        var phase = new AtomicReference<>(SshRouteException.Stage.REVIEW);
        try {
            var direct = SshDirectConnectionConfig.resolve(client, parameters);
            if (channel != null) {
                client.setIoServiceFactoryFactory(new SshBastionChannelIo(channel, routed.target()));
            }
            client.setServerKeyVerifier((_, _, key) -> {
                try {
                    requireApproval(permitted);
                    var result = switch (trust) {
                        case INTERACTIVE -> hostKeyPolicy.verify(parameters.host(), parameters.port(), key);
                        case CONFIGURED, PIN_REQUIRED -> hostKeyPolicy.verifyKnownHost(parameters.host(), parameters.port(), key);
                        case SESSION_KEY -> hostKeyPolicy.verifySessionKey(parameters.host(), parameters.port(), key,
                                hostFingerprint);
                    };
                    verification.set(result);
                    if (routed != null && (!result.accepted()
                            || !routed.target().verifiedHostFingerprint().equals(result.identity().keyDetails().fingerprint()))) {
                        phase.set(SshRouteException.Stage.HOST_KEY);
                        return false;
                    }
                    if (routed != null && !routed.route().stillApproved().getAsBoolean()) {
                        phase.set(SshRouteException.Stage.CANCELLED);
                        return false;
                    }
                    if (hostFingerprint != null && !hostFingerprint.equals(result.identity().keyDetails().fingerprint())) {
                        return false;
                    }
                    return result.accepted() && (trust != HostTrust.PIN_REQUIRED || result.status() == HostKeyVerificationStatus.KNOWN_MATCH);
                } catch (IOException | IllegalStateException failure) {
                    phase.set(SshRouteException.Stage.HOST_KEY);
                    log.warn("SSH host-key verification failed purpose={} type={}", purpose, failure.getClass().getSimpleName());
                    return false;
                }
            });
            phase.set(SshRouteException.Stage.AUTHENTICATION);
            var selected = SshSessionAuthentication.configure(client, parameters.authentication(), expectedFingerprint,
                    SshAuthPrompt.Destination.from(parameters, purpose));
            client.start();
            phase.set(SshRouteException.Stage.TRANSPORT);
            events.connecting();
            SshInterruption.check();
            session = client.connect(direct).verify(CONNECT_TIMEOUT).getSession();
            if (purpose == SshConnectionPurpose.SHELL) {
                // MINA's independent ten-minute timer would expire before the default heartbeat.
                CoreModuleProperties.IDLE_TIMEOUT.set(session, Duration.ZERO);
                var policy = parameters.keepalivePolicy();
                var interval = policy.effectiveShellInterval();
                session.setSessionHeartbeat(HeartbeatType.IGNORE, interval);
                log.info("SSH shell keepalive intervalSeconds={} source={}", interval.toSeconds(),
                        policy.enabled() ? "profile" : "default");
            }
            events.connected(session);
            SshInterruption.check();
            requireApproval(permitted);
            if (routed != null) {
                requireApproved(routed);
            }
            phase.compareAndSet(SshRouteException.Stage.TRANSPORT, SshRouteException.Stage.AUTHENTICATION);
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
            SshInterruption.check();
            if (routed != null) {
                requireApproved(routed);
            }
            events.authenticated();
            var binding = new SshConnectionBinding(UUID.randomUUID(), purpose, parameters.host(), parameters.port(),
                    parameters.username(), session.getConnectAddress(), hostKey);
            return new ApacheMinaSshTransport(client, session, binding);
        } catch (IOException | RuntimeException failure) {
            Exception reported = failure;
            if (routed != null && !(failure instanceof SshRouteException)) {
                var stage = Thread.currentThread().isInterrupted() || failure instanceof InterruptedIOException
                        ? SshRouteException.Stage.CANCELLED
                        : phase.get();
                reported = routed.failure(stage);
            }
            ApacheMinaSshTransport.releaseAfterFailure(reported, session, client::stop);
            if (reported instanceof IOException checked) {
                throw checked;
            }
            throw (RuntimeException) reported;
        }
    }

    private ApacheMinaSshTransport authenticateRoute(SshConnectionParameters destination, SshConnectionPurpose purpose,
                                                    ShellConnectionEvents events, SshReviewedRoute route,
                                                    HostTrust destinationTrust, BooleanSupplier permitted) throws IOException {
        var resources = new ArrayList<AutoCloseable>();
        var verified = new ArrayList<SshConnectionBinding.Hop>();
        var targets = new ArrayList<>(route.bastions());
        targets.add(route.destination());
        ApacheMinaSshTransport parent = null;
        try {
            for (int index = 0; index < targets.size(); index++) {
                var hop = new RoutedHop(route, index, targets.get(index));
                requireApproved(hop);
                ChannelDirectTcpip channel = null;
                if (parent != null) {
                    try {
                        channel = parent.session().createDirectTcpipChannel(new SshdSocketAddress("127.0.0.1", 0),
                                new SshdSocketAddress(hop.target().host(), hop.target().port()));
                        ChannelDirectTcpip ownedChannel = channel;
                        resources.add(() -> {
                            if (!ownedChannel.close(false).await(CONNECT_TIMEOUT)) {
                                ownedChannel.close(true);
                            }
                        });
                        channel.setStreaming(Streaming.Async);
                        channel.open().verify(CONNECT_TIMEOUT);
                    } catch (IOException failure) {
                        throw hop.failure(SshRouteException.cancelled(failure)
                                ? SshRouteException.Stage.CANCELLED : SshRouteException.Stage.FORWARDING);
                    }
                }
                boolean last = index == targets.size() - 1;
                var parameters = last ? destination : hop.target().connectionParameters(destination.keepalivePolicy());
                var transport = authenticate(parameters, purpose,
                        last ? events : ShellConnectionEvents.NONE, null, last ? destinationTrust : HostTrust.PIN_REQUIRED,
                        last && destinationTrust == HostTrust.SESSION_KEY ? hop.target().verifiedHostFingerprint() : null,
                        permitted, hop, channel);
                resources.add(transport);
                verified.add(transport.binding().verifiedPath().getFirst());
                if (last) {
                    var binding = transport.binding();
                    var complete = new SshConnectionBinding(binding.attemptId(), purpose, binding.host(), binding.port(),
                            binding.account(), binding.directPeer(), binding.hostKey(), verified, route.name());
                    return new ApacheMinaSshTransport(transport.client(), transport.session(), complete,
                            List.copyOf(resources.subList(0, resources.size() - 1)));
                }
                parent = transport;
            }
            throw new IllegalStateException("Reviewed route has no destination");
        } catch (IOException | RuntimeException failure) {
            ApacheMinaSshTransport.releaseAfterFailure(failure, resources.reversed().toArray(AutoCloseable[]::new));
            throw failure;
        }
    }

    private static void requireApproval(BooleanSupplier permitted) throws InterruptedIOException {
        if (!permitted.getAsBoolean()) {
            throw new InterruptedIOException("SSH connection approval is no longer current");
        }
    }

    private static void requireApproved(RoutedHop hop) throws SshRouteException {
        if (Thread.currentThread().isInterrupted() || !hop.route().stillApproved().getAsBoolean()) {
            throw hop.failure(SshRouteException.Stage.CANCELLED);
        }
    }

    private record RoutedHop(SshReviewedRoute route, int index, SshReviewedRoute.Hop target) {
        SshRouteException failure(SshRouteException.Stage stage) {
            return new SshRouteException(index, stage);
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

        public boolean isOpen() {
            return transport.session().isOpen();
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
