package cz.auderis.audatty.ssh;

import cz.auderis.audatty.ssh.hostkey.FileKnownHostsStore;
import cz.auderis.audatty.ssh.hostkey.HostKeyDecision;
import cz.auderis.audatty.ssh.hostkey.HostKeyPolicy;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.apache.sshd.client.config.hosts.HostConfigEntryResolver;
import org.apache.sshd.common.SshConstants;
import org.apache.sshd.common.keyprovider.KeyPairProvider;
import org.apache.sshd.common.util.buffer.Buffer;
import org.apache.sshd.server.SshServer;
import org.apache.sshd.server.auth.keyboard.InteractiveChallenge;
import org.apache.sshd.server.auth.keyboard.KeyboardInteractiveAuthenticator;
import org.apache.sshd.server.auth.keyboard.UserAuthKeyboardInteractive;
import org.apache.sshd.server.auth.keyboard.UserAuthKeyboardInteractiveFactory;
import org.apache.sshd.server.session.ServerSession;
import org.apache.sshd.sftp.server.SftpSubsystemFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.file.Path;
import java.security.KeyPairGenerator;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SshKeyboardInteractiveTest {
    private static final String HOST = "127.0.0.1";
    private static final String ACCOUNT = "fixture-user";
    private static final String FIRST_ANSWER = "fixture-password";
    private static final String OTP = "fixture-code";
    @TempDir
    Path directory;

    @ParameterizedTest
    @CsvSource({"false, 0", "false, 2", "true, 0"})
    void respectsHostTrustAndExplicitAnswers(boolean rejectHost, int cancelRound) throws Exception {
        try (var server = fixture()) {
            var destinationPort = server.getPort();
            var rounds = new ArrayList<Integer>();
            var responses = new ArrayList<char[]>();
            var received = new ArrayList<SshAuthPrompt.Round>();
            var authentication = new SshAuthentication.KeyboardInteractive((destination, round) -> {
                assertThat(destination).isEqualTo(new SshAuthPrompt.Destination(HOST, destinationPort, ACCOUNT,
                        SshSessionAuthentication.Purpose.SFTP));
                rounds.add(round.number());
                received.add(round);
                if (round.number() == cancelRound) {
                    return null;
                }
                assertThat(round.questions()).hasSize(1);
                char[] response = switch (round.number()) {
                    case 1 -> FIRST_ANSWER.toCharArray();
                    case 2 -> OTP.toCharArray();
                    default -> throw new AssertionError("Unexpected authentication round");
                };
                responses.add(response);
                return List.of(response);
            });
            var setup = new ApacheMinaSshConnectionSetup(clients(), new HostKeyPolicy(
                    new FileKnownHostsStore(directory.resolve("known-hosts")),
                    _ -> rejectHost ? HostKeyDecision.REJECT : HostKeyDecision.TRUST_AND_STORE));
            var parameters = new SshConnectionParameters(HOST, destinationPort, ACCOUNT, authentication);
            if (rejectHost || cancelRound != 0) {
                assertThatThrownBy(() -> setup.openSftp(parameters)).isInstanceOf(
                        rejectHost ? IOException.class : InterruptedIOException.class);
                Thread.interrupted();
            } else {
                try (var lease = setup.openSftp(parameters)) {
                    assertThat(lease.binding().account()).isEqualTo(ACCOUNT);
                }
            }
            assertThat(rounds).containsExactlyElementsOf(rejectHost ? List.of() : List.of(1, 2));
            if (!rejectHost) {
                assertThat(received.getFirst().questions()).containsExactly(new SshAuthPrompt.Question("Password:", false));
                assertThat(received.getLast().questions()).containsExactly(new SshAuthPrompt.Question("One-time code:", true));
                assertThat(received.getLast().instructions()).startsWith("Second step").doesNotContain("\033", "\u202e");
            }
            assertThat(responses).allSatisfy(value -> assertThat(value).containsOnly('\0'));
        }
    }

    @Test
    void interruptingConnectDismissesThePendingChallenge() throws Exception {
        try (var server = fixture()) {
            var promptStarted = new CountDownLatch(1);
            var promptStopped = new CountDownLatch(1);
            var authentication = new SshAuthentication.KeyboardInteractive((_, _) -> {
                promptStarted.countDown();
                try {
                    new CountDownLatch(1).await(10, SECONDS);
                    throw new IOException("Fixture cancelled too late");
                } catch (InterruptedException expected) {
                    promptStopped.countDown();
                    return null;
                }
            });
            var connector = new ApacheMinaSshShellSessionConnector(clients(), new HostKeyPolicy(
                    new FileKnownHostsStore(directory.resolve("known-hosts")), _ -> HostKeyDecision.TRUST_AND_STORE));
            var parameters = new SshConnectionParameters(HOST, server.getPort(), ACCOUNT, authentication);
            var completion = new CompletableFuture<Throwable>();
            Thread worker = Thread.ofVirtual().start(() -> {
                try (var lease = connector.connect(parameters, new TerminalSize(80, 24), _ -> {})) {
                    completion.complete(new AssertionError("Login unexpectedly succeeded " + lease.state()));
                } catch (IOException | RuntimeException failure) {
                    completion.complete(failure);
                }
            });
            assertThat(promptStarted.await(5, SECONDS)).isTrue();
            worker.interrupt();
            assertThat(completion.get(5, SECONDS)).isInstanceOf(InterruptedIOException.class);
            assertThat(promptStopped.await(5, SECONDS)).isTrue();
        }
    }

    private static SshClientFactory clients() {
        return new SshClientFactory() {
            @Override
            protected HostConfigEntryResolver hostConfigResolver() {
                return HostConfigEntryResolver.EMPTY;
            }
        };
    }

    private static SshServer fixture() throws Exception {
        var server = SshServer.setUpDefaultServer();
        var generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        server.setKeyPairProvider(KeyPairProvider.wrap(generator.generateKeyPair()));
        server.setUserAuthFactories(List.of(new UserAuthKeyboardInteractiveFactory() {
            @Override
            public UserAuthKeyboardInteractive createUserAuth(ServerSession session) {
                return new UserAuthKeyboardInteractive() {
                    private boolean second;

                    @Override
                    protected Boolean doValidateAuthResponse(ServerSession session, String username,
                                                            KeyboardInteractiveAuthenticator verifier, Buffer buffer) throws IOException {
                        int command = buffer.getUByte();
                        long count = buffer.getUInt();
                        String answer = buffer.getString();
                        if (command != SshConstants.SSH_MSG_USERAUTH_INFO_RESPONSE || count != 1 || !ACCOUNT.equals(username)) {
                            return false;
                        }
                        if (second) {
                            return OTP.equals(answer);
                        }
                        if (!FIRST_ANSWER.equals(answer)) {
                            return false;
                        }
                        second = true;
                        var challenge = new InteractiveChallenge();
                        challenge.setInteractionName("Verification code");
                        challenge.setInteractionInstruction("Second step\033\u202e");
                        challenge.addPrompt("One-time code:", true);
                        session.writePacket(challenge.append(session.createBuffer(SshConstants.SSH_MSG_USERAUTH_INFO_REQUEST)));
                        return null;
                    }
                };
            }
        }));
        server.setKeyboardInteractiveAuthenticator(new KeyboardInteractiveAuthenticator() {
            @Override
            public InteractiveChallenge generateChallenge(ServerSession session, String username, String lang, String methods) {
                var challenge = new InteractiveChallenge();
                challenge.setInteractionName("Login");
                challenge.addPrompt("Password:", false);
                return challenge;
            }

            @Override
            public boolean authenticate(ServerSession session, String username, List<String> response) {
                return false;
            }
        });
        server.setSubsystemFactories(List.of(new SftpSubsystemFactory.Builder().build()));
        server.setHost(HOST);
        server.setPort(0);
        server.start();
        return server;
    }
}
