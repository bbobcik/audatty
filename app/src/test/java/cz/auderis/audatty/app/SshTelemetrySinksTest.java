package cz.auderis.audatty.app;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import cz.auderis.audatty.app.logging.AudattyLogging;
import cz.auderis.audatty.app.logging.InternalLogRecord;
import cz.auderis.audatty.app.mcp.AppMcpSessionRegistry;
import cz.auderis.audatty.ssh.ApacheMinaSftpTransferService;
import cz.auderis.audatty.ssh.ApacheMinaSshShellSessionConnector;
import cz.auderis.audatty.ssh.SshAuthentication;
import cz.auderis.audatty.ssh.SshAuthenticationException;
import cz.auderis.audatty.ssh.SshClientFactory;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import cz.auderis.audatty.ssh.SshShellSessionEvent;
import cz.auderis.audatty.ssh.hostkey.FileKnownHostsStore;
import cz.auderis.audatty.ssh.hostkey.HostKeyDecision;
import cz.auderis.audatty.ssh.hostkey.HostKeyIdentity;
import cz.auderis.audatty.ssh.hostkey.HostKeyPolicy;
import cz.auderis.audatty.ssh.probe.ApacheMinaSshProbeExecutor;
import cz.auderis.audatty.ssh.probe.SshProbeDefinition;
import cz.auderis.audatty.ssh.probe.SshProbeStatus;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.apache.sshd.client.config.hosts.HostConfigEntryResolver;
import org.apache.sshd.client.config.hosts.ConfigFileHostEntryResolver;
import org.apache.sshd.common.file.virtualfs.VirtualFileSystemFactory;
import org.apache.sshd.common.keyprovider.KeyPairProvider;
import org.apache.sshd.server.Environment;
import org.apache.sshd.server.ExitCallback;
import org.apache.sshd.server.SshServer;
import org.apache.sshd.server.auth.keyboard.UserAuthKeyboardInteractiveFactory;
import org.apache.sshd.server.auth.password.UserAuthPasswordFactory;
import org.apache.sshd.server.channel.ChannelSession;
import org.apache.sshd.server.command.Command;
import org.apache.sshd.sftp.server.SftpSubsystemFactory;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPairGenerator;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SshTelemetrySinksTest {
    private static final String MARKER = "synthetic-auth-marker-ATY25";
    private static final String REJECTED_MARKER = "synthetic-rejected-auth-marker-ATY25";
    private static final List<String> PURPOSES = List.of("SHELL", "SFTP", "PROBE");
    private static final String LOOPBACK = "127.0.0.1";

    @TempDir Path temp;

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void dropsLibraryEventsBeforeFormattingAndKeepsSafeApplicationTelemetry(boolean keyboardInteractive) throws Exception {
        Path console = temp.resolve("console.log");
        Path logs = temp.resolve("supplied-logs");
        Process child = new ProcessBuilder(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-Duser.home=" + temp, "-cp", System.getProperty("audatty.test.classpath"), Fixture.class.getName(),
                Boolean.toString(keyboardInteractive), logs.toString())
                .redirectErrorStream(true).redirectOutput(console.toFile()).start();

        try {
            assertThat(child.waitFor(30, TimeUnit.SECONDS)).as("logging fixture exited").isTrue();
            String output = Files.readString(console);
            assertThat(child.exitValue()).as("fixture output: %s", output).isZero();
            assertSafeTelemetry(output);
            try (var files = Files.newDirectoryStream(logs, "audatty-*.log")) {
                var runFiles = new ArrayList<Path>();
                files.forEach(runFiles::add);
                assertThat(runFiles).hasSize(1);
                assertSafeTelemetry(Files.readString(runFiles.getFirst()));
            }
            assertThat(temp.resolve("ignored-logs")).doesNotExist();
        } finally {
            if (child.isAlive()) {
                child.destroyForcibly();
            }
            child.waitFor(10, TimeUnit.SECONDS);
        }
    }

    private static void assertSafeTelemetry(String text) {
        assertThat(text).contains("reason=OPENSSH_PROXY_RULE", "A matching OpenSSH ProxyJump or ProxyCommand rule requires a proxy.")
                .doesNotContain(MARKER, REJECTED_MARKER);
        for (String purpose : PURPOSES) {
            assertThat(text).containsSubsequence(
                    "SSH authentication purpose=" + purpose + " status=STARTED",
                    "SSH authentication purpose=" + purpose + " status=FAILED reason=REJECTED",
                    "SSH authentication purpose=" + purpose + " status=STARTED",
                    "SSH authentication purpose=" + purpose + " status=SUCCEEDED");
        }
    }

    static final class Fixture {
        public static void main(String[] arguments) throws Exception {
            AudattyLogging.bootstrap(Path.of(arguments[1]));
            AudattyLogging.bootstrap(Path.of(System.getProperty("user.home"), "ignored-logs"));
            var logger = LoggerFactory.getLogger(Fixture.class);
            assertThat(logger.isDebugEnabled()).isFalse();
            AudattyLogging.recordAt(cz.auderis.audatty.app.logging.InternalLogLevel.DEBUG);
            assertThat(logger.isDebugEnabled()).isTrue();
            assertThat(logger.isTraceEnabled()).isFalse();
            AudattyLogging.recordAt(cz.auderis.audatty.app.logging.InternalLogLevel.TRACE);
            assertThat(logger.isTraceEnabled()).isTrue();
            assertNoLibraryFormatting();
            AudattyLogging.recordAt(cz.auderis.audatty.app.logging.InternalLogLevel.INFO);
            assertThat(logger.isDebugEnabled()).isFalse();
            rejectUnreviewedProxy();
            runConnections(Boolean.parseBoolean(arguments[0]));
            var records = AudattyLogging.internalLogBuffer().snapshot().chronologicalMessages();
            assertSafeTelemetry(String.join("\n", records.stream().map(InternalLogRecord::message).toList()));
            assertThat(records).allSatisfy(record -> assertThat(record.throwableText()).doesNotContain(MARKER, REJECTED_MARKER));
            assertThat(cz.auderis.audatty.app.mcp.McpFixtureAccess.diagnostics(new AppMcpSessionRegistry())).isEmpty();
        }

        private static void rejectUnreviewedProxy() throws Exception {
            var config = Files.writeString(Path.of(System.getProperty("user.home"), "ssh-config"),
                    "Host 127.0.0.1\n    ProxyCommand " + MARKER + "\n");
            var factory = new SshClientFactory() {
                @Override
                protected HostConfigEntryResolver hostConfigResolver() {
                    return new ConfigFileHostEntryResolver(config);
                }
            };
            var connector = new ApacheMinaSshShellSessionConnector(factory, null);
            var parameters = new SshConnectionParameters(LOOPBACK, 3022, "fixture-user", new SshAuthentication.Password(new char[0]));
            assertThatThrownBy(() -> connector.connect(parameters, new TerminalSize(80, 24), _ -> {}))
                    .isInstanceOf(java.io.IOException.class).hasMessageNotContaining(MARKER);
        }

        private static void assertNoLibraryFormatting() {
            var context = (LoggerContext) LoggerFactory.getILoggerFactory();
            AtomicBoolean formatted = new AtomicBoolean();
            Object sensitiveArgument = new Object() {
                @Override
                public String toString() {
                    formatted.set(true);
                    return MARKER;
                }
            };
            for (String name : new String[] {
                    "org.apache.sshd.client.auth.password.UserAuthPassword",
                    "org.apache.sshd.client.auth.keyboard.UserAuthKeyboardInteractive",
                    "org.apache.sshd.client.session.ClientSessionImpl",
                    "org.apache.mina.transport.socket.nio.NioSocketConnector"
            }) {
                var library = context.getLogger(name);
                assertThat(library.getEffectiveLevel()).isEqualTo(Level.OFF);
                library.setLevel(Level.TRACE);
                library.trace("Fixture argument {}", sensitiveArgument);
                library.warn("Fixture warning " + MARKER, new IllegalStateException(MARKER));
            }
            assertThat(formatted).isFalse();
        }

        private static void runConnections(boolean keyboardInteractive) throws Exception {
            var generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            var hostKey = generator.generateKeyPair();
            var home = Path.of(System.getProperty("user.home"));
            var sftpRoot = Files.createDirectory(home.resolve("server-files"));
            Files.createFile(sftpRoot.resolve("markerless-file"));
            var successfulAttempts = new AtomicInteger();
            var rejectedAttempts = new AtomicInteger();
            try (SshServer server = SshServer.setUpDefaultServer()) {
                server.setHost(LOOPBACK);
                server.setPort(0);
                server.setKeyPairProvider(KeyPairProvider.wrap(hostKey));
                server.setUserAuthFactories(List.of(keyboardInteractive
                        ? UserAuthKeyboardInteractiveFactory.INSTANCE : UserAuthPasswordFactory.INSTANCE));
                server.setPasswordAuthenticator((user, password, session) -> {
                    if (MARKER.equals(password)) {
                        successfulAttempts.incrementAndGet();
                        return true;
                    }
                    if (REJECTED_MARKER.equals(password)) {
                        rejectedAttempts.incrementAndGet();
                    }
                    return false;
                });
                server.setShellFactory(_ -> new FixtureCommand(false));
                server.setCommandFactory((_, _) -> new FixtureCommand(true));
                server.setSubsystemFactories(List.of(new SftpSubsystemFactory()));
                server.setFileSystemFactory(new VirtualFileSystemFactory(sftpRoot));
                server.start();

                int port = ((InetSocketAddress) server.getBoundAddresses().iterator().next()).getPort();
                var pins = new FileKnownHostsStore(home.resolve("fixture-known-hosts"));
                pins.store(HostKeyIdentity.fromPublicKey(LOOPBACK, port, hostKey.getPublic()));
                var hostPolicy = new HostKeyPolicy(pins, _ -> HostKeyDecision.REJECT);
                var matchingConfig = Files.writeString(home.resolve("matching-ssh-config"), """
                        Host 127.0.0.1
                            IdentityFile profile-key
                            CertificateFile other-certificate
                            IdentityAgent other-agent
                        Host *
                            IdentityFile wildcard-key
                        """);
                var clients = new SshClientFactory() {
                    @Override
                    protected HostConfigEntryResolver hostConfigResolver() {
                        return new ConfigFileHostEntryResolver(matchingConfig);
                    }
                };
                var good = parameters(port, MARKER);
                var bad = parameters(port, REJECTED_MARKER);

                var shell = new ApacheMinaSshShellSessionConnector(clients, hostPolicy);
                var size = new TerminalSize(80, 24);
                var events = new ArrayList<SshShellSessionEvent>();
                assertRejected(() -> shell.connect(bad, size, events::add));
                assertThat(events).anySatisfy(event -> assertThat(event.attributes())
                        .containsEntry("step", "AUTHENTICATING").containsEntry("status", "FAILED")
                        .containsEntry("detail", "SSH authentication was rejected"));
                try (var session = shell.connect(good, size, _ -> {})) {
                    assertThat(session).isNotNull();
                }

                var sftp = new ApacheMinaSftpTransferService(clients, hostPolicy);
                assertRejected(() -> sftp.list(bad, "/"));
                assertThat(sftp.list(good, "/")).hasSize(1);

                var probe = new ApacheMinaSshProbeExecutor(clients, hostPolicy);
                var definition = SshProbeDefinition.readOnly("fixture", "Fixture", "", "fixture", List.of());
                assertRejected(() -> probe.execute(bad, definition));
                assertThat(probe.execute(good, definition).status()).isEqualTo(SshProbeStatus.SUCCEEDED);
                assertThat(successfulAttempts).hasValue(3);
                assertThat(rejectedAttempts).hasValue(3);
            }
        }

        private static SshConnectionParameters parameters(int port, String password) {
            return new SshConnectionParameters(LOOPBACK, port, "fixture", new SshAuthentication.Password(password.toCharArray()));
        }

        private static void assertRejected(ThrowingCallable call) {
            assertThatThrownBy(call).isInstanceOf(SshAuthenticationException.class)
                    .hasMessage("SSH authentication was rejected").hasNoCause().hasNoSuppressedExceptions();
        }
    }

    private static final class FixtureCommand implements Command {
        private final boolean exitOnStart;
        private ExitCallback callback;

        private FixtureCommand(boolean exitOnStart) {
            this.exitOnStart = exitOnStart;
        }

        @Override
        public void start(ChannelSession channel, Environment environment) {
            if (exitOnStart) {
                callback.onExit(0);
            }
        }

        @Override
        public void destroy(ChannelSession channel) {
        }

        @Override
        public void setExitCallback(ExitCallback callback) {
            this.callback = callback;
        }

        @Override
        public void setInputStream(InputStream input) {
        }

        @Override
        public void setOutputStream(OutputStream output) {
        }

        @Override
        public void setErrorStream(OutputStream error) {
        }
    }
}
