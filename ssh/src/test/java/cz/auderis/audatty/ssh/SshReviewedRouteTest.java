package cz.auderis.audatty.ssh;

import cz.auderis.audatty.ssh.hostkey.FileKnownHostsStore;
import cz.auderis.audatty.ssh.hostkey.HostKeyIdentity;
import cz.auderis.audatty.ssh.hostkey.HostKeyPolicy;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.apache.sshd.client.SshClient;
import org.apache.sshd.client.config.hosts.HostConfigEntryResolver;
import org.apache.sshd.common.keyprovider.KeyPairProvider;
import org.apache.sshd.common.session.Session;
import org.apache.sshd.common.session.SessionListener;
import org.apache.sshd.common.util.net.SshdSocketAddress;
import org.apache.sshd.server.SshServer;
import org.apache.sshd.server.forward.AcceptAllForwardingFilter;
import org.apache.sshd.server.forward.RejectAllForwardingFilter;
import org.apache.sshd.sftp.server.SftpSubsystemFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Path;
import java.security.KeyPairGenerator;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SshReviewedRouteTest {
    private static final String HOST = "127.0.0.1";
    private static final String WRONG_PIN = "SHA256:" + "A".repeat(43);
    private static final String ROUTE_LABEL = "<html>route-label-sentinel</html>";

    @TempDir Path directory;

    @ParameterizedTest
    @ValueSource(ints = {17, 86400})
    void shellAppliesTheSameIntervalToEveryHop(int seconds) throws Exception {
        var pins = new FileKnownHostsStore(directory.resolve("known_hosts"));
        try (var destination = new Fixture("destination", pins, null);
             var first = new Fixture("first", pins, destination)) {
            var hop = destination.hop();
            var interval = java.time.Duration.ofSeconds(seconds);
            var parameters = new SshConnectionParameters(HOST, destination.port(), hop.account(), hop.authentication(),
                    null, new SshKeepalivePolicy(true, interval))
                    .withReviewedRoute(new SshReviewedRoute("route", List.of(first.hop()), hop, () -> true));
            try (var shell = setup(pins).openShell(parameters, false,
                    ApacheMinaSshConnectionSetup.ShellConnectionEvents.NONE)) {
                var parent = (ApacheMinaSshTransport) shell.parents().getFirst();
                for (var session : List.of(parent.session(), shell.session())) {
                    assertThat(session.getIdleTimeout()).isEqualTo(java.time.Duration.ZERO);
                    assertThat(session.getSessionHeartbeatInterval()).isEqualTo(interval);
                }
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"0, 1", "1, 2", "2, 3"})
    void opensSftpWithOnlyTheReviewedHopsAndClosesEverySession(int bastionCount, int pathLength) throws Exception {
        var pins = new FileKnownHostsStore(directory.resolve("known_hosts"));
        try (var destination = new Fixture("destination", pins, null);
             var second = new Fixture("second", pins, destination);
             var first = new Fixture("first", pins, bastionCount == 2 ? second : destination)) {
            var route = switch (bastionCount) {
                case 0 -> List.<SshReviewedRoute.Hop>of();
                case 1 -> List.of(first.hop());
                default -> List.of(first.hop(), second.hop());
            };
            var setup = setup(pins);
            try (var lease = setup.openSftp(withRoute(destination, route, destination.hop(), () -> true))) {
                assertThat(lease.binding().verifiedPath()).hasSize(pathLength);
                assertThat(lease.binding().routeName()).isEqualTo("fixture route");
                assertThat(lease.binding().verifiedPath().stream().map(SshConnectionBinding.Hop::account).toList())
                        .containsExactlyElementsOf(switch (bastionCount) {
                            case 0 -> List.of("destination");
                            case 1 -> List.of("first", "destination");
                            default -> List.of("first", "second", "destination");
                        });
                assertThat(lease.binding().verifiedPath().getLast().account()).isEqualTo("destination");
                assertThat(lease.channel().stat(".").isDirectory()).isTrue();
                assertThat(first.authenticated).hasValue(bastionCount >= 1 ? 1 : 0);
                assertThat(second.authenticated).hasValue(bastionCount == 2 ? 1 : 0);
                assertThat(destination.authenticated).hasValue(1);
                if (bastionCount >= 1) {
                    assertThat(first.forwarded).hasValue(1);
                }
            }
            assertThat(destination.closed.await(5, TimeUnit.SECONDS)).isTrue();
            if (bastionCount >= 1) {
                assertThat(first.closed.await(5, TimeUnit.SECONDS)).isTrue();
            }
            if (bastionCount == 2) {
                assertThat(second.closed.await(5, TimeUnit.SECONDS)).isTrue();
            }
        }
    }

    @ParameterizedTest
    @CsvSource({
            "changed-key, 0, HOST_KEY, SSH route failed at hop 1 during host-key verification.",
            "failed-auth, 0, AUTHENTICATION, SSH route failed at hop 1 during authentication.",
            "denied-forward, 1, FORWARDING, SSH route failed at hop 2 during opening the connection from the previous hop.",
            "unapproved-middle, 0, CANCELLED, SSH route cancelled at hop 1.",
            "destination-pin, 1, HOST_KEY, SSH route failed at hop 2 during host-key verification.",
            "denied-shell, 1, CHANNEL, SSH route failed at hop 2 during opening the shell channel."
    })
    void reportsWhichHopFailedAndNeverFallsBackToDirect(String scenario, int index, SshRouteException.Stage stage,
            String expectedMessage) throws Exception {
        var pins = new FileKnownHostsStore(directory.resolve("known_hosts"));
        try (var destination = new Fixture("destination", pins, null);
             var first = new Fixture("bastion", pins, scenario.equals("denied-forward") ? null : destination)) {
            var initial = first.hop();
            var target = destination.hop();
            var approved = new AtomicBoolean(true);
            if (scenario.equals("changed-key")) {
                initial = new SshReviewedRoute.Hop(HOST, first.port(), initial.account(), WRONG_PIN, initial.authentication());
            }
            if (scenario.equals("failed-auth")) {
                initial = new SshReviewedRoute.Hop(HOST, first.port(), initial.account(), initial.verifiedHostFingerprint(),
                        new SshAuthentication.Password("incorrect".toCharArray()));
            }
            if (scenario.equals("destination-pin")) {
                target = new SshReviewedRoute.Hop(HOST, destination.port(), target.account(), WRONG_PIN, target.authentication());
            }
            if (scenario.equals("unapproved-middle")) {
                first.afterAuthentication = () -> approved.set(false);
            }
            if (scenario.equals("denied-shell")) {
                destination.server.setChannelFactories(List.of());
            }
            var parameters = new SshConnectionParameters(HOST, destination.port(), target.account(), target.authentication())
                    .withReviewedRoute(new SshReviewedRoute(ROUTE_LABEL, List.of(initial), target, approved::get));
            var events = new ArrayList<SshShellSessionEvent>();
            var connector = new ApacheMinaSshShellSessionConnector(SshReviewedRouteTest::client, policy(pins),
                    SshTerminalIdentity.conservativeDefault());
            assertThatThrownBy(() -> connector.connect(parameters, new TerminalSize(80, 24), events::add))
                    .isInstanceOfSatisfying(SshRouteException.class, failure -> {
                        assertThat(failure.hopIndex()).isEqualTo(index);
                        assertThat(failure.stage()).isEqualTo(stage);
                        assertThat(failure.getMessage()).isEqualTo(expectedMessage);
                        assertThat(failure.getCause()).isNull();
                    });
            assertThat(events).filteredOn(event -> event.type() == SshShellSessionEventType.CONNECTION_STEP)
                    .extracting(SshShellSessionEvent::attributes)
                    .anySatisfy(attributes -> {
                        assertThat(attributes).containsEntry("step", "ROUTE_" + stage.name() + "_" + (index + 1));
                        assertThat(attributes).containsEntry("status", stage == SshRouteException.Stage.CANCELLED
                                ? "CANCELLED" : "FAILED");
                        assertThat(attributes).containsEntry("detail", expectedMessage);
                    });
            assertThat(destination.authenticated).hasValue(stage == SshRouteException.Stage.CHANNEL ? 1 : 0);
            assertThat(first.closed.await(5, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    void retainsOnlyTheSafeRouteFailureWhenResourceCleanupAlsoFails() {
        var failure = new SshRouteException(1, SshRouteException.Stage.HOST_KEY);
        var cleanup = new IOException("cleanup-payload-sentinel");
        var first = new SshConnectCleanupException(failure, cleanup);
        var second = new SshConnectCleanupException(first, cleanup);

        assertThat(SshRouteException.fromConnectionFailure(second)).isSameAs(failure);
        assertThat(second).hasNoCause();
        assertThat(second.getSuppressed()).containsExactly(failure);
    }

    @Test
    void repeatedEndpointAndMismatchedCredentialCannotBeReviewed() throws Exception {
        var pins = new FileKnownHostsStore(directory.resolve("known_hosts"));
        try (var destination = new Fixture("destination", pins, null)) {
            var hop = destination.hop();
            assertThatThrownBy(() -> new SshReviewedRoute("fixture", List.of(hop), hop, () -> true))
                    .isInstanceOf(IllegalArgumentException.class);
            var changed = new SshConnectionParameters(HOST, destination.port(), hop.account(),
                    new SshAuthentication.Password("new fixture password".toCharArray()));
            assertThatThrownBy(() -> changed.withReviewedRoute(new SshReviewedRoute("fixture", List.of(), hop, () -> true)))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    private static SshConnectionParameters withRoute(Fixture fixture, List<SshReviewedRoute.Hop> bastions,
            SshReviewedRoute.Hop destination, java.util.function.BooleanSupplier approved) {
        return new SshConnectionParameters(HOST, fixture.port(), destination.account(), destination.authentication())
                .withReviewedRoute(new SshReviewedRoute("fixture route", bastions, destination, approved));
    }

    private static ApacheMinaSshConnectionSetup setup(FileKnownHostsStore pins) {
        return new ApacheMinaSshConnectionSetup(SshReviewedRouteTest::client, policy(pins));
    }

    private static SshClient client() {
        var client = SshClient.setUpDefaultClient();
        client.setHostConfigEntryResolver(HostConfigEntryResolver.EMPTY);
        return client;
    }

    private static HostKeyPolicy policy(FileKnownHostsStore pins) {
        return new HostKeyPolicy(pins, _ -> { throw new AssertionError("Reviewed routes must not prompt"); });
    }

    private static final class Fixture implements AutoCloseable {
        private final SshServer server;
        private final String username;
        private final String fingerprint;
        private final AtomicInteger authenticated = new AtomicInteger();
        private final AtomicInteger forwarded = new AtomicInteger();
        private final CountDownLatch closed = new CountDownLatch(1);
        private volatile Runnable afterAuthentication = () -> { };

        Fixture(String username, FileKnownHostsStore pins, Fixture next) throws Exception {
            this.username = username;
            var pair = KeyPairGenerator.getInstance("RSA").generateKeyPair();
            server = SshServer.setUpDefaultServer();
            server.setHost(HOST);
            server.setPort(0);
            server.setKeyPairProvider(KeyPairProvider.wrap(pair));
            server.setPasswordAuthenticator((user, password, _) -> {
                if (!username.equals(user) || !(username + "-fixture-password").equals(password)) {
                    return false;
                }
                authenticated.incrementAndGet();
                afterAuthentication.run();
                return true;
            });
            server.setForwardingFilter(next == null ? RejectAllForwardingFilter.INSTANCE : new AcceptAllForwardingFilter() {
                @Override
                public boolean canConnect(Type type, SshdSocketAddress address, Session session) {
                    boolean matches = type == Type.Direct && HOST.equals(address.getHostName()) && next.port() == address.getPort();
                    if (matches) {
                        forwarded.incrementAndGet();
                    }
                    return matches;
                }
            });
            server.setSubsystemFactories(List.of(new SftpSubsystemFactory()));
            server.addSessionListener(new SessionListener() {
                @Override public void sessionClosed(Session session) { closed.countDown(); }
            });
            server.start();
            try {
                var pin = HostKeyIdentity.fromPublicKey(HOST, port(), pair.getPublic());
                fingerprint = pin.keyDetails().fingerprint();
                pins.store(pin);
            } catch (Exception failure) {
                server.stop();
                throw failure;
            }
        }

        int port() { return server.getPort(); }

        SshReviewedRoute.Hop hop() {
            return new SshReviewedRoute.Hop(HOST, port(), username, fingerprint,
                    new SshAuthentication.Password((username + "-fixture-password").toCharArray()));
        }

        @Override public void close() throws IOException { server.stop(); }
    }
}
