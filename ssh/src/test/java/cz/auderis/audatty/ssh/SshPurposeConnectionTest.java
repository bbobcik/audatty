package cz.auderis.audatty.ssh;

import cz.auderis.audatty.ssh.hostkey.FileKnownHostsStore;
import cz.auderis.audatty.ssh.hostkey.HostKeyDecision;
import cz.auderis.audatty.ssh.hostkey.HostKeyIdentity;
import cz.auderis.audatty.ssh.hostkey.HostKeyPolicy;
import cz.auderis.audatty.ssh.hostkey.HostKeyVerificationStatus;
import cz.auderis.audatty.ssh.SshPortForwardingRule.StartupFailurePolicy;
import cz.auderis.audatty.ssh.probe.ApacheMinaSshProbeExecutor;
import cz.auderis.audatty.ssh.probe.SshProbeDefinition;
import cz.auderis.audatty.ssh.probe.SshProbeStatus;
import cz.auderis.audatty.ssh.probe.StandardProbeCatalog;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.apache.sshd.agent.local.AgentImpl;
import org.apache.sshd.certificate.OpenSshCertificateBuilder;
import org.apache.sshd.client.config.hosts.HostConfigEntryResolver;
import org.apache.sshd.common.config.keys.KeyUtils;
import org.apache.sshd.common.config.keys.OpenSshCertificate;
import org.apache.sshd.common.config.keys.PublicKeyEntry;
import org.apache.sshd.common.config.keys.writer.openssh.OpenSSHKeyEncryptionContext;
import org.apache.sshd.common.config.keys.writer.openssh.OpenSSHKeyPairResourceWriter;
import org.apache.sshd.common.file.virtualfs.VirtualFileSystemFactory;
import org.apache.sshd.common.keyprovider.KeyPairProvider;
import org.apache.sshd.common.session.Session;
import org.apache.sshd.common.session.ReservedSessionMessagesHandler;
import org.apache.sshd.common.session.SessionHeartbeatController.HeartbeatType;
import org.apache.sshd.common.session.helpers.TimeoutIndicator.TimeoutStatus;
import org.apache.sshd.common.util.buffer.Buffer;
import org.apache.sshd.core.CoreModuleProperties;
import org.apache.sshd.common.session.SessionListener;
import org.apache.sshd.server.Environment;
import org.apache.sshd.server.ExitCallback;
import org.apache.sshd.server.SshServer;
import org.apache.sshd.server.auth.UserAuthNoneFactory;
import org.apache.sshd.server.channel.ChannelSession;
import org.apache.sshd.server.command.Command;
import org.apache.sshd.sftp.server.SftpSubsystemFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.PublicKey;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SshPurposeConnectionTest {
    private static final String HOST = "127.0.0.1";
    private static final String ACCOUNT = "fixture-user";
    private static final String TMUX_GENERATION = "0".repeat(32);
    private static final SshProbeDefinition PROBE = SshProbeDefinition.readOnly("fixture", "Fixture", "", "fixture", List.of());
    @TempDir
    Path directory;

    @ParameterizedTest
    @CsvSource({"false,14400", "true,1"})
    void quietShellOutlivesInheritedIdleTimeout(boolean custom, int seconds) throws Exception {
        try (var fixture = new Fixture()) {
            var heartbeat = new CountDownLatch(1);
            fixture.server.setReservedSessionMessagesHandler(new ReservedSessionMessagesHandler() {
                @Override public void handleIgnoreMessage(Session session, Buffer buffer) {
                    if (session == fixture.shellTransport.get()) heartbeat.countDown();
                }
            });
            var policy = new HostKeyPolicy(fixture.pins, _ -> HostKeyDecision.TRUST_AND_STORE);
            var clientSession = new AtomicReference<Session>();
            var clients = new SshClientFactory() {
                @Override public org.apache.sshd.client.SshClient createClient() {
                    var client = fixture.clients.createClient();
                    CoreModuleProperties.IDLE_TIMEOUT.set(client, Duration.ofSeconds(2));
                    client.addSessionListener(new SessionListener() {
                        @Override public void sessionCreated(Session session) { clientSession.set(session); }
                    });
                    return client;
                }
            };
            var connector = new ApacheMinaSshShellSessionConnector(clients, policy);
            var base = fixture.parameters;
            var parameters = new SshConnectionParameters(base.host(), base.port(), base.username(),
                    base.authentication(), base.antiIdlePolicy(), new SshKeepalivePolicy(custom, Duration.ofSeconds(1)));
            var received = new java.util.concurrent.LinkedBlockingQueue<byte[]>();
            try (var shell = connector.connect(parameters, new TerminalSize(80, 24), event -> {
                if (event.type() == SshShellSessionEventType.OUTPUT) received.add(event.bytes());
            })) {
                var session = clientSession.get();
                var setup = new ApacheMinaSshConnectionSetup(clients, policy);
                try (var control = setup.openSftp(base)) {
                    var sftp = clientSession.get();
                    assertThat(sftp.getIdleTimeout()).isEqualTo(Duration.ofSeconds(2));
                    assertThat(sftp.getSessionHeartbeatType()).isEqualTo(HeartbeatType.NONE);
                    var expired = new CountDownLatch(1);
                    sftp.addCloseFutureListener(_ -> expired.countDown());
                    assertThat(expired.await(8, SECONDS)).isTrue();
                    assertThat(sftp.getTimeoutStatus().getStatus()).isEqualTo(TimeoutStatus.IdleTimeout);
                    assertThat(control.isOpen()).isFalse();
                }
                assertThat(session.isOpen()).isTrue();
                assertThat(session.getIdleTimeout()).isEqualTo(Duration.ZERO);
                assertThat(session.getSessionHeartbeatType()).isEqualTo(HeartbeatType.IGNORE);
                assertThat(session.getSessionHeartbeatInterval()).isEqualTo(Duration.ofSeconds(seconds));
                assertThat(heartbeat.getCount()).isEqualTo(custom ? 0L : 1L);
                assertThat(fixture.commandStarted.await(5, SECONDS)).isTrue();
                var serverShell = fixture.shellCommand.get();
                var input = new java.util.concurrent.FutureTask<Integer>(() -> serverShell.input.read());
                Thread.startVirtualThread(input);
                shell.write(new byte[] {42});
                assertThat(input.get(5, SECONDS)).isEqualTo(42);
                serverShell.output.write(43);
                serverShell.output.flush();
                assertThat(received.poll(5, SECONDS)).containsExactly(43);
                assertThat(shell.tmuxTimeout(SshTmuxTimeout.cancel(TMUX_GENERATION)).status())
                        .isEqualTo(SshTmuxTimeout.Status.CANCELLED);
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"true,REMOTE_DISCONNECT", "false,UNKNOWN"})
    void distinguishesPeerDisconnectFromUnexplainedEof(boolean explicit, SshShellSessionEvent.CloseReason expected)
            throws Exception {
        try (var fixture = new Fixture()) {
            var connector = new ApacheMinaSshShellSessionConnector(fixture.clients,
                    new HostKeyPolicy(fixture.pins, _ -> HostKeyDecision.TRUST_AND_STORE));
            var ended = new java.util.concurrent.LinkedBlockingQueue<SshShellSessionEvent>();
            try (var shell = connector.connect(fixture.parameters, new TerminalSize(80, 24), event -> {
                if (event.type() == SshShellSessionEventType.CLOSED || event.type() == SshShellSessionEventType.FAILURE)
                    ended.add(event);
            })) {
                assertThat(fixture.commandStarted.await(5, SECONDS)).isTrue();
                var server = fixture.shellTransport.get();
                if (explicit) server.disconnect(org.apache.sshd.common.SshConstants.SSH2_DISCONNECT_BY_APPLICATION, "fixture detail");
                else server.close(true);
                var event = ended.poll(5, SECONDS);
                assertThat(event).isNotNull();
                assertThat(event.closeReason()).isEqualTo(expected);
                assertThat(event.toString()).doesNotContain("fixture detail");
                assertThat(shell.state()).isEqualTo(SshConnectionState.DISCONNECTED);
            }
            assertThat(ended).isEmpty();
        }
    }

    @Test
    void tmuxCompanionUsesTheAuthenticatedShellTransportWithoutAPty() throws Exception {
        try (var fixture = new Fixture()) {
            var connector = new ApacheMinaSshShellSessionConnector(fixture.clients,
                    new HostKeyPolicy(fixture.pins, _ -> HostKeyDecision.TRUST_AND_STORE));
            try (var session = connector.connect(fixture.parameters, new TerminalSize(80, 24), _ -> {})) {
                var response = session.tmuxTimeout(SshTmuxTimeout.cancel(TMUX_GENERATION));
                assertThat(response.status()).isEqualTo(SshTmuxTimeout.Status.CANCELLED);
                assertThat(fixture.authenticated).hasValue(1);
                assertThat(fixture.companionTransport.get()).isSameAs(fixture.shellTransport.get()).isNotNull();
                assertThat(fixture.companionTerminal.get()).isNull();
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"unknown", "matching", "changed"})
    void reconnectWithoutPromptsRequiresExistingTrust(String pin) throws Exception {
        try (var fixture = new Fixture()) {
            if (!pin.equals("unknown")) {
                var key = pin.equals("matching") ? fixture.hostPublicKey
                        : new SshPrivateKeyValidator().loadKeyPairs(directory.resolve("fixture-key")).getFirst().getPublic();
                fixture.pins.store(HostKeyIdentity.fromPublicKey(HOST, fixture.parameters.port(), key));
            }
            var prompts = new AtomicInteger();
            var policy = new HostKeyPolicy(fixture.pins, new cz.auderis.audatty.ssh.hostkey.HostKeyPrompt() {
                @Override public HostKeyDecision decide(HostKeyIdentity identity) {
                    prompts.incrementAndGet();
                    return HostKeyDecision.REJECT;
                }

                @Override public void reviewChange(HostKeyIdentity saved, HostKeyIdentity presented) {
                    prompts.incrementAndGet();
                }
            });
            var connector = new ApacheMinaSshShellSessionConnector(fixture.clients, policy);
            var size = new TerminalSize(80, 24);
            if (pin.equals("matching")) {
                try (var session = connector.connectWithoutPrompts(fixture.parameters, size, _ -> {})) {
                    assertThat(session.connectionBinding().orElseThrow().hostKey().status())
                            .isEqualTo(HostKeyVerificationStatus.KNOWN_MATCH);
                }
            } else {
                assertThatThrownBy(() -> connector.connectWithoutPrompts(fixture.parameters, size, _ -> {}))
                        .isInstanceOf(IOException.class);
                assertThat(fixture.authenticated).hasValue(0);
            }
            assertThat(prompts).hasValue(0);
        }
    }

    @ParameterizedTest
    @EnumSource(value = SshPortForwardingKind.class, names = {"LOCAL", "DYNAMIC"})
    void namedForwardingRequiresLoopbackAndReleasesThePort(SshPortForwardingKind kind) throws Exception {
        try (var fixture = new Fixture(); var occupied = new ServerSocket(0, 1, InetAddress.getByName(HOST))) {
            var setup = new ApacheMinaSshConnectionSetup(fixture.clients,
                    new HostKeyPolicy(fixture.pins, _ -> HostKeyDecision.TRUST_AND_STORE));
            int port = occupied.getLocalPort();
            var unsafe = new SshPortForwardingRule("fixture", kind, true, "0.0.0.0", port, HOST, 80);
            var rule = new SshPortForwardingRule("fixture", kind, true, HOST, port, HOST, 80);
            assertThatThrownBy(() -> setup.openForwarding(fixture.parameters, unsafe))
                    .isInstanceOf(IOException.class).hasMessageContaining("loopback");
            assertThat(fixture.authenticated).hasValue(0);
            assertThatThrownBy(() -> setup.openForwarding(fixture.parameters, rule)).isInstanceOf(IOException.class);
            occupied.close();
            try (var lease = setup.openForwarding(fixture.parameters, rule)) {
                assertThat(lease.binding().purpose()).isEqualTo(SshConnectionPurpose.FORWARDING);
                assertThat(lease.isOpen()).isTrue();
                assertThatThrownBy(() -> new ServerSocket(port, 1, InetAddress.getByName(HOST))).isInstanceOf(IOException.class);
            }
            try (var rebound = new ServerSocket(port, 1, InetAddress.getByName(HOST))) {
                assertThat(rebound.isBound()).isTrue();
            }
        }
    }

    @ParameterizedTest
    @EnumSource(StartupFailurePolicy.class)
    void forwardingStartupPolicyHandlesAnOccupiedPort(StartupFailurePolicy policy) throws Exception {
        try (var fixture = new Fixture(); var occupied = listenOnLoopback(0); var first = listenOnLoopback(0)) {
            int firstPort = first.getLocalPort();
            first.close();
            var connector = new ApacheMinaSshShellSessionConnector(fixture.clients,
                    new HostKeyPolicy(fixture.pins, _ -> HostKeyDecision.TRUST_AND_STORE));
            var parameters = forwardingParameters(fixture, List.of(
                    new SshPortForwardingRule("first", SshPortForwardingKind.DYNAMIC, true, HOST, firstPort, "", 0),
                    new SshPortForwardingRule("occupied", SshPortForwardingKind.DYNAMIC, true,
                            HOST, occupied.getLocalPort(), "", 0, policy)));
            var events = new java.util.concurrent.CopyOnWriteArrayList<SshShellSessionEvent>();
            var size = new TerminalSize(80, 24);
            if (policy == StartupFailurePolicy.ABORT_CONNECTION) {
                assertThatThrownBy(() -> connector.connect(parameters, size, events::add))
                        .isInstanceOfSatisfying(SshForwardingStartupException.class, failure -> {
                            assertThat(failure.ruleName()).isEqualTo("occupied");
                            assertThat(failure.getMessage()).contains("SSH connection was aborted", "listen port");
                        });
                assertThat(events).noneMatch(event -> "SHELL_CHANNEL_OPENING".equals(event.message()));
                assertThat(fixture.transportClosed.await(5, SECONDS)).isTrue();
            } else {
                try (var session = connector.connect(parameters, size, events::add)) {
                    assertThat(session.state()).isEqualTo(SshConnectionState.CONNECTED);
                    assertThat(events).filteredOn(event -> SshShellSessionEvent.PORT_FORWARDING_STEP.equals(event.message()))
                            .singleElement().satisfies(event -> assertThat(event.attributes())
                                    .containsEntry("status", "FAILED")
                                    .containsEntry("detail", "LISTEN_ADDRESS_UNAVAILABLE")
                                    .containsEntry("showWarning", Boolean.toString(policy != StartupFailurePolicy.CONTINUE_SILENTLY)));
                    assertThatThrownBy(() -> listenOnLoopback(firstPort)).isInstanceOf(IOException.class);
                }
            }
            try (var released = listenOnLoopback(firstPort)) {
                assertThat(released.isBound()).isTrue();
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"true, true", "true, false", "false, true", "false, false"})
    void forwardingReuseRequiresMatchingAudattyListener(boolean namedOwner, boolean matchingTarget) throws Exception {
        try (var fixture = new Fixture(); var reserve = listenOnLoopback(0)) {
            int port = reserve.getLocalPort();
            reserve.close();
            var registry = new SshForwardingRegistry();
            var trust = new HostKeyPolicy(fixture.pins, _ -> HostKeyDecision.TRUST_AND_STORE);
            var setup = new ApacheMinaSshConnectionSetup(fixture.clients, trust);
            var connector = new ApacheMinaSshShellSessionConnector(fixture.clients, trust, registry);
            var original = new SshPortForwardingRule("original", SshPortForwardingKind.LOCAL, true, HOST, port, HOST, 80);
            var requested = new SshPortForwardingRule("requested", original.kind(), true, HOST, port, HOST,
                    matchingTarget ? 80 : 81, StartupFailurePolicy.REUSE_EXISTING);
            var size = new TerminalSize(80, 24);
            var events = new java.util.concurrent.CopyOnWriteArrayList<SshShellSessionEvent>();
            try (AutoCloseable owner = namedOwner ? setup.openForwarding(fixture.parameters, original, registry)
                    : connector.connect(forwardingParameters(fixture, List.of(original)), size, _ -> {})) {
                try (var borrower = connector.connect(forwardingParameters(fixture, List.of(requested)), size, events::add)) {
                    assertThat(borrower.state()).isEqualTo(SshConnectionState.CONNECTED);
                    assertThat(events).filteredOn(event -> SshShellSessionEvent.PORT_FORWARDING_STEP.equals(event.message()))
                            .singleElement().satisfies(event -> assertThat(event.attributes())
                                    .containsEntry("status", matchingTarget ? "REUSED" : "FAILED"));
                }
                assertThatThrownBy(() -> listenOnLoopback(port)).isInstanceOf(IOException.class);
            }
            try (var released = listenOnLoopback(port)) {
                assertThat(released.isBound()).isTrue();
            }
        }
    }

    private static ServerSocket listenOnLoopback(int port) throws IOException {
        return new ServerSocket(port, 1, InetAddress.getByName(HOST));
    }

    private static SshConnectionParameters forwardingParameters(Fixture fixture, List<SshPortForwardingRule> rules) {
        var login = fixture.parameters;
        return new SshConnectionParameters(login.host(), login.port(), login.username(), login.authentication(),
                login.antiIdlePolicy(), login.keepalivePolicy(), rules);
    }

    @ParameterizedTest
    @CsvSource({"false, true, true", "true, true, true", "true, false, true", "true, true, false"})
    void selectsOneAvailableAgentKeyAndLeavesTheAgentOwnedByTheCaller(boolean selectedIsAccepted, boolean approved, boolean available)
            throws Exception {
        try (var fixture = new Fixture(); var agent = new AgentImpl()) {
            var original = (SshAuthentication.PublicKeyFile) fixture.parameters.authentication();
            KeyPair accepted = new SshPrivateKeyValidator().loadKeyPairs(original.privateKeyFile()).getFirst();
            KeyPair other = java.security.KeyPairGenerator.getInstance("RSA").generateKeyPair();
            if (available) {
                agent.addIdentity(accepted, "fixture one");
            }
            agent.addIdentity(other, "fixture two");
            PublicKey selected = selectedIsAccepted ? accepted.getPublic() : other.getPublic();
            var approvals = new AtomicInteger();
            var authentication = new SshAuthentication.AgentIdentity(selected, agent, (destination, fingerprint) -> {
                assertThat(destination).isEqualTo(new SshAuthPrompt.Destination(HOST, fixture.parameters.port(), ACCOUNT,
                        SshConnectionPurpose.SFTP));
                assertThat(fingerprint).isEqualTo(KeyUtils.getFingerPrint(selected));
                approvals.incrementAndGet();
                return approved;
            });
            var setup = new ApacheMinaSshConnectionSetup(fixture.clients,
                    new HostKeyPolicy(fixture.pins, _ -> HostKeyDecision.TRUST_AND_STORE));
            var parameters = new SshConnectionParameters(HOST, fixture.parameters.port(), ACCOUNT, authentication);
            boolean succeeds = selectedIsAccepted && approved && available;
            if (succeeds) {
                try (var lease = setup.openSftp(parameters)) {
                    assertThat(lease.channel().stat("/fixture.txt").getSize()).isEqualTo(7);
                }
            } else {
                assertThatThrownBy(() -> setup.openSftp(parameters))
                        .isInstanceOf(approved ? SshAuthenticationException.class : InterruptedIOException.class);
                Thread.interrupted();
            }
            assertThat(approvals).hasValue(1);
            assertThat(fixture.authenticated).hasValue(succeeds ? 1 : 0);
            assertThat(agent.isOpen()).isTrue();
            var factory = new SelectedSshAgentFactory(authentication);
            assertThat(factory.getChannelForwardingFactories(null)).isEmpty();
            assertThatThrownBy(() -> factory.createServer(null)).isInstanceOf(IOException.class).hasMessageContaining("forwarding");
        }
    }

    @ParameterizedTest
    @CsvSource({"false, true, true", "true, true, true", "true, false, true", "true, true, false"})
    void selectedCertificateRequiresTrustedIssuerAndDoesNotFallBackToTheRawKey(boolean trustedIssuer,
                                                                                boolean matchingKey, boolean matchingPrincipal)
            throws Exception {
        try (var fixture = new Fixture()) {
            var original = (SshAuthentication.PublicKeyFile) fixture.parameters.authentication();
            KeyPair key = new SshPrivateKeyValidator().loadKeyPairs(original.privateKeyFile()).getFirst();
            var generator = java.security.KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            KeyPair trusted = generator.generateKeyPair();
            fixture.trustedIssuer.set(trusted.getPublic());
            KeyPair signer = trustedIssuer ? trusted : generator.generateKeyPair();
            var certificate = OpenSshCertificateBuilder.userCertificate()
                    .publicKey(matchingKey ? key.getPublic() : generator.generateKeyPair().getPublic())
                    .id("fixture").principals(List.of(matchingPrincipal ? ACCOUNT : "other-account")).sign(signer);
            Path certificateFile = Files.writeString(directory.resolve("fixture-cert.pub"), PublicKeyEntry.toString(certificate));
            var parameters = new SshConnectionParameters(HOST, fixture.parameters.port(), ACCOUNT,
                    new SshAuthentication.PublicKeyFile(original.privateKeyFile(), null, certificateFile));
            var setup = new ApacheMinaSshConnectionSetup(fixture.clients,
                    new HostKeyPolicy(fixture.pins, _ -> HostKeyDecision.TRUST_AND_STORE));

            boolean succeeds = trustedIssuer && matchingKey && matchingPrincipal;
            if (succeeds) {
                setup.verifySelectedKey(parameters, KeyUtils.getFingerPrint(certificate));
            } else {
                assertThatThrownBy(() -> setup.verifySelectedKey(parameters, KeyUtils.getFingerPrint(certificate)))
                        .isInstanceOf(SshAuthenticationException.class);
            }
            assertThat(fixture.authenticated).hasValue(succeeds ? 1 : 0);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 3})
    void encryptedKeyUnlockIsBoundedAndWipesTransientAnswers(int correctAttempt) throws Exception {
        try (var fixture = new Fixture()) {
            Path encrypted = directory.resolve("encrypted-key");
            var context = new OpenSSHKeyEncryptionContext();
            context.setCipherType("256");
            context.setPassword("synthetic-protected-key");
            var unencrypted = (SshAuthentication.PublicKeyFile) fixture.parameters.authentication();
            var key = new SshPrivateKeyValidator().loadKeyPairs(unencrypted.privateKeyFile()).getFirst();
            try (OutputStream output = Files.newOutputStream(encrypted)) {
                OpenSSHKeyPairResourceWriter.INSTANCE.writePrivateKey(key, "", context, output);
            }
            assertThat(new SshPrivateKeyValidator().validate(encrypted).needsPassphrase()).isTrue();
            var requests = new ArrayList<Integer>();
            var responses = new ArrayList<char[]>();
            var authentication = new SshAuthentication.PublicKeyFile(encrypted, (destination, path, attempt) -> {
                assertThat(destination.host()).isEqualTo(HOST);
                assertThat(destination.account()).isEqualTo(ACCOUNT);
                assertThat(destination.purpose()).isEqualTo(SshConnectionPurpose.KEY_VERIFICATION);
                assertThat(path).isEqualTo(encrypted);
                requests.add(attempt);
                char[] answer = (attempt == correctAttempt ? "synthetic-protected-key" : "synthetic-wrong-key").toCharArray();
                responses.add(answer);
                return answer;
            });
            var parameters = new SshConnectionParameters(HOST, fixture.parameters.port(), ACCOUNT, authentication);
            var setup = new ApacheMinaSshConnectionSetup(fixture.clients,
                    new HostKeyPolicy(fixture.pins, _ -> HostKeyDecision.TRUST_AND_STORE));
            if (correctAttempt == 0) {
                assertThatThrownBy(() -> setup.verifySelectedKey(parameters, fixture.userFingerprint))
                        .isInstanceOf(IOException.class).hasMessage("Unable to read private key");
                assertThat(fixture.authenticated).hasValue(0);
            } else {
                setup.verifySelectedKey(parameters, fixture.userFingerprint);
                assertThat(fixture.authenticated).hasValue(1);
            }
            assertThat(requests).containsExactlyElementsOf(correctAttempt == 1 ? List.of(1) : List.of(1, 2, 3));
            assertThat(responses).allSatisfy(answer -> assertThat(answer).containsOnly('\0'));

            var cancelled = new SshConnectionParameters(HOST, fixture.parameters.port(), ACCOUNT,
                    new SshAuthentication.PublicKeyFile(encrypted, (_, _, _) -> null));
            assertThatThrownBy(() -> setup.verifySelectedKey(cancelled, fixture.userFingerprint))
                    .isInstanceOf(InterruptedIOException.class).hasMessageContaining("cancelled");
            Thread.interrupted();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void selectedKeyVerificationRequiresTheSelectedSigner(boolean acceptsWithoutAuthentication) throws Exception {
        try (var fixture = new Fixture(true, acceptsWithoutAuthentication)) {
            var setup = new ApacheMinaSshConnectionSetup(fixture.clients,
                    new HostKeyPolicy(fixture.pins, _ -> HostKeyDecision.TRUST_AND_STORE));
            if (acceptsWithoutAuthentication) {
                assertThatThrownBy(() -> setup.verifySelectedKey(fixture.parameters, fixture.userFingerprint))
                        .isInstanceOf(SshAuthenticationException.class).hasMessageContaining("proof");
            } else {
                assertThatThrownBy(() -> setup.verifySelectedKey(fixture.parameters, fixture.hostFingerprint))
                        .isInstanceOf(SshAuthenticationException.class).hasMessageContaining("does not match");
                assertThat(fixture.authenticated).hasValue(0);

                var first = setup.verifySelectedKey(fixture.parameters, fixture.userFingerprint);
                var second = setup.verifySelectedKey(fixture.parameters, fixture.userFingerprint);
                assertThat(first.attemptId()).isNotEqualTo(second.attemptId());
                assertThat(first.account()).isEqualTo(ACCOUNT);
                assertThat(first.purpose()).isEqualTo(SshConnectionPurpose.KEY_VERIFICATION);
                assertThat(fixture.authenticated).hasValue(2);
                assertThat(fixture.transportClosed.await(5, SECONDS)).isTrue();
                assertThat(fixture.commandStarted.getCount()).isEqualTo(1);
            }
        }
    }

    @ParameterizedTest
    @EnumSource(value = SshConnectionPurpose.class, names = {"SHELL", "SFTP", "PROBE"})
    void honorsTrustAndSelectedPublicKeyForEveryPurpose(SshConnectionPurpose purpose) throws Exception {
        try (var fixture = new Fixture()) {
            var rejected = new AtomicInteger();
            assertThatThrownBy(() -> fixture.run(purpose,
                    new HostKeyPolicy(fixture.pins, _ -> {
                        rejected.incrementAndGet();
                        return HostKeyDecision.REJECT;
                    }))).isInstanceOf(IOException.class);
            assertThat(rejected).hasValue(1);
            assertThat(fixture.authenticated).hasValue(0);

            var accepted = new AtomicInteger();
            var policy = new HostKeyPolicy(fixture.pins, _ -> {
                accepted.incrementAndGet();
                return HostKeyDecision.TRUST_AND_STORE;
            });
            fixture.run(purpose, policy);
            fixture.run(purpose, policy);
            assertThat(accepted).hasValue(1);
            assertThat(fixture.authenticated).hasValue(2);
            assertThat(fixture.pins.find(HOST, fixture.parameters.port())).isPresent();
        }
    }

    @Test
    void newerOperationsRecheckTrustAndHaveIndependentAttempts() throws Exception {
        try (var fixture = new Fixture()) {
            var policy = new HostKeyPolicy(fixture.pins, _ -> HostKeyDecision.TRUST_AND_STORE);
            var connector = new ApacheMinaSshShellSessionConnector(fixture.clients, policy);
            var setup = new ApacheMinaSshConnectionSetup(fixture.clients, policy);
            try (var shell = connector.connect(fixture.parameters, new TerminalSize(80, 24), _ -> {});
                 var sftp = setup.openSftp(fixture.parameters)) {
                SshConnectionBinding shellBinding = shell.connectionBinding().orElseThrow();
                assertThat(shellBinding.host()).isEqualTo(HOST);
                assertThat(shellBinding.port()).isEqualTo(fixture.parameters.port());
                assertThat(shellBinding.account()).isEqualTo(ACCOUNT);
                assertThat(shellBinding.hostKey().status()).isEqualTo(HostKeyVerificationStatus.TRUSTED_NEW_KEY);
                assertThat(sftp.binding().purpose()).isEqualTo(SshConnectionPurpose.SFTP);
                try (var probe = setup.openProbe(fixture.parameters, PROBE.command())) {
                    assertThat(probe.binding().purpose()).isEqualTo(SshConnectionPurpose.PROBE);
                    assertThat(probe.binding().hostKey().status()).isEqualTo(HostKeyVerificationStatus.KNOWN_MATCH);
                    assertThat(Set.of(shellBinding.attemptId(), sftp.binding().attemptId(), probe.binding().attemptId())).hasSize(3);
                    assertThat(fixture.live).hasSize(3);
                }

                assertThat(sftp.channel().stat("/fixture.txt").getSize()).isEqualTo(7);
                assertThat(shell.state()).isEqualTo(SshConnectionState.CONNECTED);

                // Change the accepted pin while the shell and SFTP leases remain open.
                KeyPair differentKey = java.security.KeyPairGenerator.getInstance("RSA").generateKeyPair();
                Files.delete(directory.resolve("known-hosts"));
                fixture.pins.store(HostKeyIdentity.fromPublicKey(HOST, fixture.parameters.port(), differentKey.getPublic()));
                assertThatThrownBy(() -> setup.openProbe(fixture.parameters, PROBE.command())).isInstanceOf(IOException.class);
                assertThat(fixture.authenticated).hasValue(3);
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"true,true,true,true", "true,false,true,false", "false,true,true,false", "true,true,false,false"})
    void pinnedProbeRequiresCurrentSavedAndReviewedIdentity(boolean pinned, boolean reviewed, boolean approvalCurrent, boolean allowed)
            throws Exception {
        try (var fixture = new Fixture()) {
            var prompts = new AtomicInteger();
            var policy = new HostKeyPolicy(fixture.pins, identity -> {
                prompts.incrementAndGet();
                return HostKeyDecision.TRUST_AND_STORE;
            });
            if (pinned) {
                fixture.pins.store(HostKeyIdentity.fromPublicKey(HOST, fixture.parameters.port(), fixture.hostPublicKey));
            }
            var probe = new ApacheMinaSshProbeExecutor(fixture.clients, policy);
            var definition = StandardProbeCatalog.definitions().getFirst();
            var fingerprint = reviewed ? fixture.hostFingerprint : "SHA256:different";
            var checks = new AtomicInteger();
            java.util.function.BooleanSupplier approval = () -> approvalCurrent || checks.incrementAndGet() < 3;
            if (allowed) {
                var result = probe.executePinned(fixture.parameters, definition, fingerprint, approval);
                assertThat(StandardProbeCatalog.hasPositiveEvidence(definition, result, ACCOUNT)).isTrue();
                assertThat(fixture.commandStarted.getCount()).isZero();
            } else {
                assertThatThrownBy(() -> probe.executePinned(fixture.parameters, definition, fingerprint, approval))
                        .isInstanceOf(IOException.class);
                assertThat(fixture.commandStarted.getCount()).isOne();
            }
            assertThat(prompts).hasValue(0);
            assertThat(fixture.authenticated).hasValue(allowed ? 1 : 0);
        }
    }

    @Test
    void cancellingAnOpenProbeReleasesItsCommandAndTransport() throws Exception {
        try (var fixture = new Fixture(false)) {
            var policy = new HostKeyPolicy(fixture.pins, _ -> HostKeyDecision.TRUST_AND_STORE);
            var probe = new ApacheMinaSshProbeExecutor(fixture.clients, policy);
            var result = new CompletableFuture<Throwable>();
            Thread worker = Thread.ofVirtual().start(() -> {
                try {
                    probe.execute(fixture.parameters, PROBE);
                    result.complete(null);
                } catch (IOException failure) {
                    result.complete(failure);
                }
            });
            assertThat(fixture.commandStarted.await(5, SECONDS)).isTrue();
            worker.interrupt();
            assertThat(result.get(4, SECONDS)).isInstanceOf(InterruptedIOException.class);
            assertThat(fixture.commandDestroyed.await(5, SECONDS)).isTrue();
            assertThat(fixture.transportClosed.await(5, SECONDS)).isTrue();
        }
    }

    private final class Fixture implements AutoCloseable {
        private final AtomicInteger authenticated = new AtomicInteger();
        private final AtomicReference<PublicKey> trustedIssuer = new AtomicReference<>();
        private final Set<Session> live = ConcurrentHashMap.newKeySet();
        private final SshClientFactory clients = new SshClientFactory() {
            @Override
            protected HostConfigEntryResolver hostConfigResolver() {
                return HostConfigEntryResolver.EMPTY;
            }
        };
        private final FileKnownHostsStore pins = new FileKnownHostsStore(directory.resolve("known-hosts"));
        private final SshServer server = SshServer.setUpDefaultServer();
        private final CountDownLatch commandStarted = new CountDownLatch(1);
        private final CountDownLatch commandDestroyed = new CountDownLatch(1);
        private final CountDownLatch transportClosed = new CountDownLatch(1);
        private final AtomicReference<Session> shellTransport = new AtomicReference<>();
        private final AtomicReference<FixtureCommand> shellCommand = new AtomicReference<>();
        private final AtomicReference<Session> companionTransport = new AtomicReference<>();
        private final AtomicReference<String> companionTerminal = new AtomicReference<>();
        private final SshConnectionParameters parameters;
        private final String userFingerprint;
        private final String hostFingerprint;
        private final PublicKey hostPublicKey;

        Fixture() throws Exception {
            this(true);
        }

        Fixture(boolean exitOnStart) throws Exception {
            this(exitOnStart, false);
        }

        Fixture(boolean exitOnStart, boolean acceptsWithoutAuthentication) throws Exception {
            Path key = directory.resolve("fixture-key");
            try (InputStream source = getClass().getResourceAsStream("/ssh/id_rsa_test")) {
                Files.copy(source, key);
            }
            KeyPair selected = new SshPrivateKeyValidator().loadKeyPairs(key).getFirst();
            userFingerprint = KeyUtils.getFingerPrint(selected.getPublic());
            var generator = java.security.KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            KeyPair hostKey = generator.generateKeyPair();
            hostPublicKey = hostKey.getPublic();
            hostFingerprint = KeyUtils.getFingerPrint(hostPublicKey);
            server.setKeyPairProvider(KeyPairProvider.wrap(hostKey));
            if (acceptsWithoutAuthentication) {
                server.setUserAuthFactories(List.of(UserAuthNoneFactory.INSTANCE));
            }
            server.setPublickeyAuthenticator((account, presented, _) -> ACCOUNT.equals(account)
                    && (presented instanceof OpenSshCertificate certificate
                        ? trustedIssuer.get() != null && KeyUtils.compareKeys(trustedIssuer.get(), certificate.getCaPubKey())
                        : KeyUtils.compareKeys(selected.getPublic(), presented)));
            server.addSessionListener(new SessionListener() {
                @Override
                public void sessionEvent(Session session, Event event) {
                    if (event == Event.Authenticated) {
                        live.add(session);
                        authenticated.incrementAndGet();
                    }
                }

                @Override
                public void sessionClosed(Session session) {
                    if (live.remove(session)) {
                        transportClosed.countDown();
                    }
                }
            });
            var remote = Files.createDirectory(directory.resolve("remote"));
            Files.writeString(remote.resolve("fixture.txt"), "fixture");
            server.setFileSystemFactory(new VirtualFileSystemFactory(remote));
            server.setSubsystemFactories(List.of(new SftpSubsystemFactory.Builder().build()));
            server.setShellFactory(_ -> new FixtureCommand(false));
            server.setCommandFactory((_, command) -> new FixtureCommand(exitOnStart, command));
            server.setHost(HOST);
            server.setPort(0);
            server.start();
            parameters = new SshConnectionParameters(HOST, server.getPort(), ACCOUNT, new SshAuthentication.PublicKeyFile(key));
        }

        void run(SshConnectionPurpose purpose, HostKeyPolicy policy) throws Exception {
            switch (purpose) {
                case SHELL -> {
                    var connector = new ApacheMinaSshShellSessionConnector(clients, policy);
                    try (var session = connector.connect(parameters, new TerminalSize(80, 24), _ -> {})) {
                        assertThat(session.connectionBinding().orElseThrow().purpose()).isEqualTo(purpose);
                    }
                }
                case SFTP -> {
                    var sftp = new ApacheMinaSftpTransferService(clients, policy);
                    try {
                        assertThat(sftp.list(parameters, ".")).extracting(SftpFileEntry::name).containsExactly("fixture.txt");
                    } finally {
                        sftp.closeAsync().toCompletableFuture().get(5, SECONDS);
                    }
                }
                case PROBE -> {
                    var probe = new ApacheMinaSshProbeExecutor(clients, policy);
                    assertThat(probe.execute(parameters, PROBE).status()).isEqualTo(SshProbeStatus.SUCCEEDED);
                }
                case KEY_VERIFICATION -> throw new AssertionError("Use the selected-key verification test");
            }
        }

        @Override
        public void close() throws IOException {
            server.close();
        }

        private final class FixtureCommand implements Command {
            private final boolean exitOnStart;
            private final String command;
            private ExitCallback callback;
            private InputStream input;
            private OutputStream output;

            FixtureCommand(boolean exitOnStart) {
                this(exitOnStart, "");
            }

            FixtureCommand(boolean exitOnStart, String command) {
                this.exitOnStart = exitOnStart;
                this.command = command;
            }

            @Override
            public void start(ChannelSession channel, Environment environment) throws IOException {
                if (command.isEmpty()) {
                    shellTransport.set(channel.getSession());
                    shellCommand.set(this);
                }
                commandStarted.countDown();
                if (exitOnStart) {
                    if ("whoami".equals(command)) {
                        output.write((ACCOUNT + "\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
                        output.flush();
                    }
                    if (command.equals(SshTmuxTimeout.cancel(TMUX_GENERATION).command())) {
                        companionTransport.set(channel.getSession());
                        companionTerminal.set(environment.getEnv().get("TERM"));
                        output.write("audatty-timeout-1 cancelled\n".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
                        output.flush();
                    }
                    callback.onExit(0);
                }
            }

            @Override
            public void destroy(ChannelSession channel) {
                commandDestroyed.countDown();
            }

            @Override
            public void setExitCallback(ExitCallback value) {
                callback = value;
            }

            @Override
            public void setInputStream(InputStream input) { this.input = input; }

            @Override
            public void setOutputStream(OutputStream output) {
                this.output = output;
            }

            @Override
            public void setErrorStream(OutputStream error) {}
        }
    }
}
