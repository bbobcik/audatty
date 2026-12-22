package cz.auderis.audatty.ssh;

import org.apache.sshd.client.config.hosts.HostConfigEntryResolver;

import cz.auderis.audatty.ssh.hostkey.FileKnownHostsStore;
import cz.auderis.audatty.ssh.hostkey.HostKeyDecision;
import cz.auderis.audatty.ssh.hostkey.HostKeyPolicy;
import cz.auderis.audatty.ssh.probe.ApacheMinaSshProbeExecutor;
import cz.auderis.audatty.ssh.probe.SshProbeStatus;
import cz.auderis.audatty.ssh.probe.StandardProbeCatalog;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.ImageFromDockerfile;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Provides apache mina ssh shell session connector it behavior for SSH transport code.
 */

@Testcontainers
final class ApacheMinaSshShellSessionConnectorIT {

    private static final String PASSWORD = "secret";
    private static final String READY_PREFIX = "AUDATTY_IT:";

    @Container
    private static final GenericContainer<?> SSH_SERVER = new GenericContainer<>(sshServerImage())
            .withExposedPorts(22)
            .waitingFor(Wait.forListeningPort()
                            .withStartupTimeout(Duration.ofSeconds(60)));

    @TempDir
    private Path tempDir;

    /**
     * Coordinates the ssh cases helper behavior for the surrounding workflow.
     */
    private static Stream<Arguments> sshCases() {
        return Stream.of(
                Arguments.of(new SshCase("bash with password authentication", "audatty_bash", AuthenticationKind.PASSWORD, "/bin/bash")),
                Arguments.of(new SshCase("bash with public-key authentication", "audatty_bash", AuthenticationKind.PUBLIC_KEY, "/bin/bash")),
                Arguments.of(new SshCase("zsh with password authentication", "audatty_zsh", AuthenticationKind.PASSWORD, "/bin/zsh")),
                Arguments.of(new SshCase("zsh with public-key authentication", "audatty_zsh", AuthenticationKind.PUBLIC_KEY, "/bin/zsh"))
        );
    }

    /**
     * Coordinates the ssh server image helper behavior for the surrounding workflow.
     */
    static ImageFromDockerfile sshServerImage() {
        return new ImageFromDockerfile("audatty-ssh-integration-test", false)
                .withFileFromClasspath("authorized_keys", "ssh/authorized_keys")
                .withDockerfileFromBuilder(builder -> builder
                        .from("alpine:3.20")
                        .run("apk add --no-cache openssh-server bash zsh shadow vim less htop tmux")
                        .run("adduser -D -s /bin/bash audatty_bash"
                                + " && echo 'audatty_bash:secret' | chpasswd"
                                + " && adduser -D -s /bin/zsh audatty_zsh"
                                + " && echo 'audatty_zsh:secret' | chpasswd")
                        .run("mkdir -p /run/sshd && ssh-keygen -A")
                        .copy("authorized_keys", "/tmp/authorized_keys")
                        .run("for user in audatty_bash audatty_zsh; do"
                                + " mkdir -p /home/$user/.ssh"
                                + " && cp /tmp/authorized_keys /home/$user/.ssh/authorized_keys"
                                + " && chown -R $user:$user /home/$user/.ssh"
                                + " && chmod 700 /home/$user/.ssh"
                                + " && chmod 600 /home/$user/.ssh/authorized_keys;"
                                + " done")
                        .run("printf '%s\\n'"
                                + " 'PasswordAuthentication yes'"
                                + " 'PubkeyAuthentication yes'"
                                + " 'PubkeyAcceptedAlgorithms +ssh-rsa'"
                                + " 'PermitRootLogin no'"
                                + " 'UsePAM no'"
                                + " >> /etc/ssh/sshd_config")
                        .expose(22)
                        .cmd("/usr/sbin/sshd", "-D", "-e", "-o", "AllowTcpForwarding=local",
                                "-o", "PermitOpen=127.0.0.1:22")
                        .build());
    }

    /** Runs the platform probe over its own connection, as Detect Platform does. */
    private static void assertReadsDistributionRelease(SshConnectionParameters shell, HostKeyPolicy hostKeyPolicy) throws IOException {
        var executor = new ApacheMinaSshProbeExecutor(
                new SshClientFactory() {
                    @Override
                    protected HostConfigEntryResolver hostConfigResolver() {
                        return HostConfigEntryResolver.EMPTY;
                    }
                },
                hostKeyPolicy);
        var probe = StandardProbeCatalog.definitions().stream()
                .filter(definition -> definition.id().equals("platform-release")).findFirst().orElseThrow();

        var result = executor.execute(new SshConnectionParameters(shell.host(), shell.port(),
                shell.username(), shell.authentication(), null, null, List.of()), probe);

        assertThat(result.status()).isEqualTo(SshProbeStatus.SUCCEEDED);
        assertThat(result.parsedFields().get("release")).matches("alpine 3\\.20\\.\\d+");
    }

    /**
     * Coordinates the copy private key helper behavior for the surrounding workflow.
     */
    private static Path copyPrivateKey(Path tempDir) throws IOException {
        Path privateKey = tempDir.resolve("id_rsa_test");
        try (
                InputStream input = ApacheMinaSshShellSessionConnectorIT.class
                        .getClassLoader()
                        .getResourceAsStream("ssh/id_rsa_test")
        ) {
            if (input == null) {
                throw new IOException("Missing test private-key resource");
            }
            Files.copy(input, privateKey);
        }
        return privateKey;
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("sshCases")
    void shouldOpenInteractiveShellAgainstRealSshServer(SshCase sshCase) throws Exception {
        // Given
        Path knownHostsFile = tempDir.resolve("known_hosts");
        HostKeyPolicy hostKeyPolicy = new HostKeyPolicy(
                new FileKnownHostsStore(knownHostsFile),
                identity -> HostKeyDecision.TRUST_AND_STORE);
        ApacheMinaSshShellSessionConnector connector = new ApacheMinaSshShellSessionConnector(
                new SshClientFactory() {
                    @Override
                    protected HostConfigEntryResolver hostConfigResolver() {
                        return HostConfigEntryResolver.EMPTY;
                    }
                },
                hostKeyPolicy);
        String expectedResponse = READY_PREFIX + sshCase.expectedShell();
        OutputProbe outputProbe = new OutputProbe(expectedResponse);
        SshConnectionParameters parameters = new SshConnectionParameters(
                SSH_SERVER.getHost(),
                SSH_SERVER.getMappedPort(22),
                sshCase.username(),
                sshCase.authentication(tempDir),
                null,
                null,
                List.of(new SshPortForwardingRule("integration-check", SshPortForwardingKind.LOCAL, true,
                        "127.0.0.1", freeLocalPort(), "127.0.0.1", 22)));
        int forwardPort = parameters.portForwardingRules().getFirst().bindPort();
        assertReadsDistributionRelease(parameters, hostKeyPolicy);

        SshShellSession session = null;
        try {
            // When
            session = connector.connect(parameters, new TerminalSize(80, 24), outputProbe);
            try (Socket forwarded = new Socket()) {
                forwarded.connect(new InetSocketAddress("127.0.0.1", forwardPort), 5_000);
                forwarded.setSoTimeout(5_000);
                assertThat(new String(forwarded.getInputStream().readNBytes(4), StandardCharsets.US_ASCII)).isEqualTo("SSH-");
            }
            boolean exitRemotely = sshCase.authenticationKind() == AuthenticationKind.PASSWORD;
            String command = "printf '" + READY_PREFIX + "%s\\n' \"$SHELL\"" + (exitRemotely ? "; exit\n" : "\n");
            session.write(command.getBytes(StandardCharsets.UTF_8));

            // Then
            assertThat(outputProbe.await(Duration.ofSeconds(10)))
                    .describedAs("SSH shell output should contain %s", expectedResponse)
                    .isTrue();
            assertThat(outputProbe.failure()).isNull();
            assertThat(outputProbe.output()).contains(expectedResponse);
            if (exitRemotely) {
                assertThat(outputProbe.remoteClosed.await(10, TimeUnit.SECONDS)).isTrue();
                assertThat(outputProbe.released.await(10, TimeUnit.SECONDS)).isTrue();
            } else {
                session.close();
            }
            assertThatThrownBy(() -> {
                try (Socket forwarded = new Socket()) {
                    forwarded.connect(new InetSocketAddress("127.0.0.1", forwardPort), 1_000);
                }
            }).isInstanceOf(java.net.ConnectException.class);
            session.close();
            assertThat(Files.readString(knownHostsFile, StandardCharsets.UTF_8))
                    .contains(SSH_SERVER.getHost() + ":" + SSH_SERVER.getMappedPort(22));
        } finally {
            if (session != null) {
                session.close();
            }
        }
    }

    private static int freeLocalPort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            return socket.getLocalPort();
        }
    }

    /**
     * Provides authentication kind behavior for the surrounding package.
     */
    private enum AuthenticationKind {
        PASSWORD,
        PUBLIC_KEY
    }

    /**
     * Carries ssh case data across SSH transport boundaries.
     */
    private record SshCase(
            String label,
            String username,
            AuthenticationKind authenticationKind,
            String expectedShell
    ) {

        /**
         * Coordinates the authentication helper behavior for the surrounding workflow.
         */
        private SshAuthentication authentication(Path tempDir) throws IOException {
            return switch (authenticationKind) {
                case PASSWORD -> new SshAuthentication.Password(PASSWORD.toCharArray());
                case PUBLIC_KEY -> new SshAuthentication.PublicKeyFile(copyPrivateKey(tempDir));
            };
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public String toString() {
            return label;
        }
    }

    /**
     * Provides output probe behavior for SSH transport code.
     */
    private static final class OutputProbe implements SshShellSessionListener {

        private final String token;
        private final CountDownLatch ready = new CountDownLatch(1);
        private final CountDownLatch remoteClosed = new CountDownLatch(1);
        private final CountDownLatch released = new CountDownLatch(1);
        private final StringBuffer output = new StringBuffer();
        private final AtomicReference<String> failure = new AtomicReference<>();

        private OutputProbe(String token) {
            this.token = token;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public void onEvent(SshShellSessionEvent event) {
            if (event.type() == SshShellSessionEventType.OUTPUT) {
                output.append(new String(event.bytes(), StandardCharsets.UTF_8));
                if (output.indexOf(token) >= 0) {
                    ready.countDown();
                }
            } else if (event.type() == SshShellSessionEventType.FAILURE) {
                failure.set(event.message());
                ready.countDown();
            } else if (event.type() == SshShellSessionEventType.CLOSED) {
                remoteClosed.countDown();
            } else if (event.type() == SshShellSessionEventType.STATE && "DISCONNECTED".equals(event.message())) {
                released.countDown();
            }
        }

        private boolean await(Duration timeout) throws InterruptedException {
            return ready.await(timeout.toMillis(), TimeUnit.MILLISECONDS);
        }

        private String output() {
            return output.toString();
        }

        private String failure() {
            return failure.get();
        }
    }
}
