package cz.auderis.audatty.app.session;

import cz.auderis.audatty.app.mcp.AppMcpAuthorityFixture;
import cz.auderis.audatty.app.mcp.AppMcpSessionRegistry;
import cz.auderis.audatty.app.mcp.SessionReceiptFixture;
import cz.auderis.audatty.app.InputTargetFixture;
import cz.auderis.audatty.app.sftp.SftpTransferActivity;
import cz.auderis.audatty.app.diagnostics.UserDiagnostic;
import cz.auderis.audatty.ssh.SshAuthentication;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import cz.auderis.audatty.ssh.SshConnectCleanupException;
import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshPortForwardingKind;
import cz.auderis.audatty.ssh.SshPortForwardingRule;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.ssh.SshShellSessionConnector;
import cz.auderis.audatty.ssh.SshShellSessionEvent;
import cz.auderis.audatty.ssh.SshShellSessionEventType;
import cz.auderis.audatty.ssh.SshShellSessionListener;
import cz.auderis.audatty.app.semantic.SessionIdentity;
import cz.auderis.audatty.app.semantic.SessionShellState;
import cz.auderis.audatty.settings.McpAccessPreset;
import cz.auderis.audatty.settings.ShellTimeoutSettings;
import cz.auderis.audatty.terminal.core.TerminalScreen;
import cz.auderis.audatty.terminal.core.TerminalSize;
import cz.auderis.audatty.terminal.core.paste.PasteInspectionAction;
import cz.auderis.audatty.terminal.swing.TerminalHyperlinkActivation;
import cz.auderis.audatty.terminal.swing.TerminalPanel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import javax.swing.SwingUtilities;
import java.time.Duration;
import java.awt.event.KeyEvent;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import static cz.auderis.audatty.app.mcp.AppMcpAuthorityFixture.client;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Provides terminal session coordinator test behavior for desktop application code.
 */

class TerminalSessionCoordinatorTest {

    @Test
    void sudoChallengeBlocksInputAndDeliversOnlyToItsCurrentAttempt() throws Exception {
        var listeners = new LinkedBlockingQueue<SshShellSessionListener>();
        var ready = new LinkedBlockingQueue<TerminalSessionCoordinator.SudoEvent>();
        var diagnostics = new LinkedBlockingQueue<UserDiagnostic>();
        var publicKey = java.security.KeyPairGenerator.getInstance("Ed25519").generateKeyPair().getPublic();
        FakeSession session = new FakeSession() {
            @Override public java.util.Optional<cz.auderis.audatty.ssh.SshConnectionBinding> connectionBinding() {
                var host = cz.auderis.audatty.ssh.hostkey.HostKeyIdentity.fromPublicKey("host", 22, publicKey);
                var verified = cz.auderis.audatty.ssh.hostkey.HostKeyVerificationResult.accepted(host,
                        cz.auderis.audatty.ssh.hostkey.HostKeyVerificationStatus.KNOWN_MATCH);
                return java.util.Optional.of(new cz.auderis.audatty.ssh.SshConnectionBinding(java.util.UUID.randomUUID(),
                        cz.auderis.audatty.ssh.SshConnectionPurpose.SHELL, "host", 22, "user",
                        java.net.InetSocketAddress.createUnresolved("host", 22), verified));
            }
        };
        SshShellSessionConnector connector = (parameters, size, listener) -> { listeners.add(listener); return session; };
        var panel = new TerminalPanel(new TerminalScreen(new TerminalSize(80, 25), 100));
        String token = "0123456789abcdef0123456789abcdef";
        try (var coordinator = new TerminalSessionCoordinator(panel, connector)) {
            coordinator.setSudoRequestHandler(ready::add);
            coordinator.setDiagnosticConsumer(diagnostics::add);
            coordinator.connect(parameters());
            var listener = listeners.poll(5, TimeUnit.SECONDS);
            assertThat(listener).isNotNull();
            awaitCondition(coordinator::canDisconnect);
            listener.onEvent(SshShellSessionEvent.output(("\033]8249;audatty-sudo;1;challenge;" + token + "\007").getBytes(StandardCharsets.US_ASCII)));
            awaitCondition(() -> !session.writes.isEmpty());
            assertThat(new String(session.writes.getFirst(), StandardCharsets.US_ASCII)).isEqualTo(token + "\n");
            SwingUtilities.invokeAndWait(() -> assertThat(coordinator.replayInputSequence("other")).isFalse());
            listener.onEvent(SshShellSessionEvent.output(("\033]8249;audatty-sudo;1;ready;" + token + ";75736572;686f7374;6964\007").getBytes(StandardCharsets.US_ASCII)));
            var request = ready.poll(5, TimeUnit.SECONDS);
            assertThat(request).isNotNull();
            var requestId = request.requestId();
            SwingUtilities.invokeAndWait(() -> {
                assertThat(coordinator.sendSudoResponse(token, requestId, "synthetic".toCharArray())).isTrue();
                coordinator.sudoDialogEnded(token, requestId);
            });
            assertThat(coordinator.awaitInputWritten(Duration.ofSeconds(5))).isTrue();
            assertThat(new String(session.writes.get(1), StandardCharsets.US_ASCII)).isEqualTo(token + ":c3ludGhldGlj\n");
            listener.onEvent(SshShellSessionEvent.output(("\033]8249;audatty-sudo;1;finished;" + token + "\007").getBytes(StandardCharsets.US_ASCII)));
            awaitCondition(() -> !coordinator.isSudoRequestCurrent(token, requestId));
            assertThat(coordinator.sendSudoResponse(token, requestId, "synthetic".toCharArray())).isFalse();
            awaitCondition(() -> diagnostics.stream().anyMatch(item -> item.message().contains("delivery is uncertain")));
            var warning = diagnostics.stream().filter(item -> item.message().contains("delivery is uncertain")).findFirst().orElseThrow();
            assertThat(warning.message()).contains("delivery is uncertain").doesNotContain("synthetic");
            assertThat(warning.safeLogMessage()).isEqualTo(warning.message());
            assertThat(ready.poll(5, TimeUnit.SECONDS).requestId()).isEqualTo(requestId);
            listener.onEvent(SshShellSessionEvent.output(("\033]8249;audatty-sudo;1;challenge;" + token + "\007").getBytes(StandardCharsets.US_ASCII)));
            awaitCondition(() -> session.writes.size() >= 3);
            listener.onEvent(SshShellSessionEvent.output(("\033]8249;audatty-sudo;1;ready;" + token + ";75736572;686f7374;6964\007").getBytes(StandardCharsets.US_ASCII)));
            var second = ready.poll(5, TimeUnit.SECONDS);
            assertThat(second).isNotNull();
            assertThat(second.requestId()).isNotEqualTo(requestId);
            coordinator.disconnect();
            var closed = ready.poll(5, TimeUnit.SECONDS);
            assertThat(closed).isNotNull();
            assertThat(closed.requestId()).isEqualTo(second.requestId());
            assertThat(closed.signal().kind()).isEqualTo(cz.auderis.audatty.terminal.core.SudoAskpassSignal.Kind.FINISHED);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void interruptedHoldDiagnosticSurvivesDisconnectUntilReplacement(boolean explicitDisconnect) throws Exception {
        var logger = (ch.qos.logback.classic.Logger) org.slf4j.LoggerFactory.getLogger(ShellTimeoutProtection.class);
        var captured = new ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent>();
        captured.start();
        logger.addAppender(captured);
        var connector = new FakeConnector();
        var panel = new TerminalPanel(new TerminalScreen(new TerminalSize(80, 25), 100));
        String recovery = "The connection closed during the shell hold. Reconnect and check the shell state.";
        try (var coordinator = new TerminalSessionCoordinator(panel, connector)) {
            coordinator.connect(parameters());
            awaitConnection(connector, coordinator);
            SwingUtilities.invokeAndWait(() -> {
                timeoutReport(panel, "prompt;-;-;bash;1;60;900;default");
                coordinator.holdShell();
                assertThat(coordinator.replayInputSequence("blocked")).isFalse();
            });
            if (explicitDisconnect) coordinator.disconnect();
            else connector.listener.onEvent(new SshShellSessionEvent(SshShellSessionEventType.CLOSED, null, ""));
            awaitCondition(coordinator::canConnect);
            SwingUtilities.invokeAndWait(() -> assertThat(coordinator.shellTimeoutDiagnostic()).isEqualTo(recovery));
            assertThat(captured.list).extracting(ch.qos.logback.classic.spi.ILoggingEvent::getFormattedMessage)
                    .anyMatch(message -> message.contains(recovery));
            coordinator.connect(parameters());
            awaitCondition(() -> connector.connectCount == 2 && coordinator.canDisconnect());
            SwingUtilities.invokeAndWait(() -> assertThat(coordinator.shellTimeoutDiagnostic()).isEmpty());
        } finally {
            logger.detachAppender(captured);
            captured.stop();
        }
    }

    @ParameterizedTest
    @CsvSource({"-,unknown", "0,disabled"})
    void reportsBothLegacyMismatchAndMissingDeadlineOnce(String timeout, String reason) throws Exception {
        var clock = new java.util.concurrent.atomic.AtomicLong();
        var logger = (ch.qos.logback.classic.Logger) org.slf4j.LoggerFactory.getLogger(ShellTimeoutProtection.class);
        var captured = new ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent>();
        captured.start();
        logger.addAppender(captured);
        var connector = new FakeConnector();
        var panel = new TerminalPanel(new TerminalScreen(new TerminalSize(80, 25), 100));
        try (var coordinator = new TerminalSessionCoordinator(panel, connector, null, clock::get)) {
            coordinator.setShellTimeoutSettings(new ShellTimeoutSettings(null, 0, 120,
                    ShellTimeoutSettings.Hold.WHEN_UNATTENDED, 9999, "default", false, false));
            coordinator.connect(parameters());
            awaitConnection(connector, coordinator);
            SwingUtilities.invokeAndWait(() -> {
                timeoutReport(panel, "prompt;-;-;bash;1;" + timeout + ";900;default");
                String message = coordinator.shellTimeoutDiagnostic();
                assertThat(message).contains(reason, "900", "9999", "Set Up Shell Timeout");
                assertThat(coordinator.canHoldShell()).isFalse();
                assertThat(coordinator.shellTimeoutDiagnostic()).isEqualTo(message);
                assertThat(captured.list).extracting(ch.qos.logback.classic.spi.ILoggingEvent::getFormattedMessage)
                        .filteredOn(line -> line.contains(message)).hasSize(1);
                timeoutReport(panel, "leave;-;-;bash;1");
                coordinator.shellTimeoutDiagnostic();
                clock.set(java.time.Duration.ofMinutes(5).toNanos());
                timeoutReport(panel, "prompt;-;-;bash;2;" + timeout + ";900;default");
                timeoutReport(panel, 2, "prompt;-;-;bash;3;900;hold");
                assertThat(coordinator.shellTimeoutDiagnostic()).isEmpty();
                assertThat(captured.list).extracting(ch.qos.logback.classic.spi.ILoggingEvent::getFormattedMessage)
                        .filteredOn(line -> line.contains("repeatedPrompts="))
                        .satisfiesExactly(first -> assertThat(first).contains("PERSISTING", "repeatedPrompts=1"),
                                second -> assertThat(second).contains("RECOVERED", "repeatedPrompts=0"));
                assertThat(coordinator.canHoldShell()).isTrue();
            });
        } finally {
            logger.detachAppender(captured);
            captured.stop();
        }
    }

    @ParameterizedTest
    @CsvSource({"CANCELLED, none", "UNAVAILABLE, none", "REJECTED, none", "UNAVAILABLE, active", "UNAVAILABLE, retired"})
    void disconnectedAttemptPublishesLateCancellationDiagnostic(String cancellationStatus, String replacement) throws Exception {
        var callbacks = new LinkedBlockingQueue<Runnable>();
        var listeners = new LinkedBlockingQueue<SshShellSessionListener>();
        var logger = (ch.qos.logback.classic.Logger) org.slf4j.LoggerFactory.getLogger(ShellTimeoutProtection.class);
        var captured = new ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent>();
        captured.start();
        logger.addAppender(captured);
        var key = cz.auderis.audatty.ssh.hostkey.HostKeyIdentity.fromPublicKey("host", 22,
                java.security.KeyPairGenerator.getInstance("Ed25519").generateKeyPair().getPublic());
        var binding = new cz.auderis.audatty.ssh.SshConnectionBinding(java.util.UUID.randomUUID(),
                cz.auderis.audatty.ssh.SshConnectionPurpose.SHELL, "host", 22, "user",
                java.net.InetSocketAddress.createUnresolved("host", 22),
                cz.auderis.audatty.ssh.hostkey.HostKeyVerificationResult.accepted(key,
                        cz.auderis.audatty.ssh.hostkey.HostKeyVerificationStatus.KNOWN_MATCH));
        SshShellSessionConnector connector = (parameters, size, listener) -> {
            listeners.add(listener);
            return new FakeSession() {
                private int calls;
                @Override public java.util.Optional<cz.auderis.audatty.ssh.SshConnectionBinding> connectionBinding() {
                    return java.util.Optional.of(binding);
                }
                @Override public cz.auderis.audatty.ssh.SshTmuxTimeout.Response tmuxTimeout(
                        cz.auderis.audatty.ssh.SshTmuxTimeout.Request request) {
                    return new cz.auderis.audatty.ssh.SshTmuxTimeout.Response(++calls == 1
                            ? cz.auderis.audatty.ssh.SshTmuxTimeout.Status.ARMED
                            : cz.auderis.audatty.ssh.SshTmuxTimeout.Status.valueOf(cancellationStatus), null, null);
                }
            };
        };
        var panel = new TerminalPanel(new TerminalScreen(new TerminalSize(80, 25), 100));
        var control = new TmuxTimeoutControl(callbacks::add);
        String recovery = "Cancellation of detached tmux protection was unconfirmed. Check the pane before its deadline.";
        try (var coordinator = new TerminalSessionCoordinator(panel, connector, null, System::nanoTime, control)) {
            SwingUtilities.invokeAndWait(() -> coordinator.setShellTimeoutSettings(new ShellTimeoutSettings(
                    null, 0, 120, ShellTimeoutSettings.Hold.OFF, 900, "default", false, true)));
            coordinator.connect(parameters());
            assertThat(listeners.poll(5, TimeUnit.SECONDS)).isNotNull();
            awaitCondition(coordinator::canDisconnect);
            SwingUtilities.invokeAndWait(() -> timeoutReport(panel, "prompt;tmux-1;%1;bash;1;60;900;default"));
            var armed = callbacks.poll(5, TimeUnit.SECONDS);
            assertThat(armed).isNotNull();
            SwingUtilities.invokeAndWait(armed);
            var attemptField = TerminalSessionCoordinator.class.getDeclaredField("currentAttempt");
            attemptField.setAccessible(true);
            var oldAttempt = (SessionConnectionAttempt) attemptField.get(coordinator);
            coordinator.disconnect();
            var cancellation = callbacks.poll(5, TimeUnit.SECONDS);
            assertThat(cancellation).isNotNull();
            if (!replacement.equals("none")) {
                oldAttempt.stop();
                awaitCondition(coordinator::canConnect);
                coordinator.connect(parameters());
                var newListener = listeners.poll(5, TimeUnit.SECONDS);
                assertThat(newListener).isNotNull();
                awaitCondition(coordinator::canDisconnect);
                if (replacement.equals("retired")) {
                    newListener.onEvent(new SshShellSessionEvent(SshShellSessionEventType.CLOSED, null, ""));
                    awaitCondition(coordinator::canConnect);
                }
            }
            SwingUtilities.invokeAndWait(cancellation);
            if (replacement.equals("none")) awaitCondition(coordinator::canConnect);
            SwingUtilities.invokeAndWait(() -> assertThat(coordinator.shellTimeoutDiagnostic())
                    .isEqualTo(!replacement.equals("none") || cancellationStatus.equals("CANCELLED") ? "" : recovery));
            assertThat(captured.list.stream().anyMatch(event -> event.getFormattedMessage().contains(recovery)))
                    .isEqualTo(!cancellationStatus.equals("CANCELLED"));
            if (replacement.equals("none")) awaitCondition(() -> !coordinator.hasPendingCleanup());
        } finally {
            logger.detachAppender(captured);
            captured.stop();
        }
    }

    @Test
    void terminalSignalPreventsQueuedTmuxReadyFromDispatchingHold() throws Exception {
        var callbacks = new LinkedBlockingQueue<Runnable>();
        var calls = new AtomicInteger();
        var barrier = new CountDownLatch(1);
        var key = cz.auderis.audatty.ssh.hostkey.HostKeyIdentity.fromPublicKey("host", 22,
                java.security.KeyPairGenerator.getInstance("Ed25519").generateKeyPair().getPublic());
        var binding = new cz.auderis.audatty.ssh.SshConnectionBinding(java.util.UUID.randomUUID(),
                cz.auderis.audatty.ssh.SshConnectionPurpose.SHELL, "host", 22, "user",
                java.net.InetSocketAddress.createUnresolved("host", 22),
                cz.auderis.audatty.ssh.hostkey.HostKeyVerificationResult.accepted(key,
                        cz.auderis.audatty.ssh.hostkey.HostKeyVerificationStatus.KNOWN_MATCH));
        var policy = new ShellTimeoutSettings(null, 0, 120, ShellTimeoutSettings.Hold.OFF, 900, "default", false, true);
        var desktop = new ShellTimeoutProtection.Desktop() {
            @Override public ShellTimeoutSettings settings() { return policy; }
            @Override public boolean current(SessionConnectionAttempt attempt) { return true; }
            @Override public boolean alternateScreen() { return true; }
            @Override public long nanoTime() { return 0; }
            @Override public long clockOrigin() { return 0; }
            @Override public String sessionId() { return "test"; }
            @Override public void inputBlocked(ShellTimeoutProtection owner, boolean blocked) { }
        };
        var control = new TmuxTimeoutControl(callbacks::add);
        var attempt = new SessionConnectionAttempt((owner, bytes) -> {}, owner -> {}, (owner, failure) -> {});
        attempt.verifiedBinding = java.util.Optional.of(binding);
        attempt.handle = new FakeSession() {
            @Override public cz.auderis.audatty.ssh.SshTmuxTimeout.Response tmuxTimeout(
                    cz.auderis.audatty.ssh.SshTmuxTimeout.Request request) {
                int call = calls.incrementAndGet();
                return new cz.auderis.audatty.ssh.SshTmuxTimeout.Response(call == 2
                        ? cz.auderis.audatty.ssh.SshTmuxTimeout.Status.READY
                        : cz.auderis.audatty.ssh.SshTmuxTimeout.Status.ARMED,
                        null, call == 2 ? "0123456789abcdef01234567" : null);
            }
        };
        var owner = new ShellTimeoutProtection(attempt, control, desktop);
        try {
            SwingUtilities.invokeAndWait(() -> owner.onSignal(new cz.auderis.audatty.terminal.core.ShellTimeoutSignal(
                    cz.auderis.audatty.terminal.core.ShellTimeoutSignal.Kind.PROMPT, "tmux-1", "%1", "bash", 1, 60, 900, "default")));
            var armed = callbacks.poll(5, TimeUnit.SECONDS);
            assertThat(armed).isNotNull();
            SwingUtilities.invokeAndWait(armed);
            SwingUtilities.invokeAndWait(owner::hold);
            var ready = callbacks.poll(5, TimeUnit.SECONDS);
            assertThat(ready).isNotNull();
            attempt.finish(() -> {}, false);
            SwingUtilities.invokeAndWait(ready);
            var fence = new FakeSession() {
                @Override public cz.auderis.audatty.ssh.SshTmuxTimeout.Response tmuxTimeout(
                        cz.auderis.audatty.ssh.SshTmuxTimeout.Request request) {
                    barrier.countDown();
                    return cz.auderis.audatty.ssh.SshTmuxTimeout.Response.unavailable();
                }
            };
            assertThat(control.submit(fence, cz.auderis.audatty.ssh.SshTmuxTimeout.acknowledge(120, 0),
                    () -> true, ignored -> {})).isTrue();
            assertThat(barrier.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(calls).hasValue(2);
        } finally {
            SwingUtilities.invokeAndWait(() -> owner.connectionClosed(false));
            attempt.stop();
            control.close();
        }
    }

    @Test
    void repeatedOldCancellationDoesNotConsumeLiveReplacementGeneration() throws Exception {
        var callbacks = new LinkedBlockingQueue<Runnable>();
        var active = new java.util.concurrent.atomic.AtomicReference<SessionConnectionAttempt>();
        var oldCalls = new AtomicInteger();
        var newCalls = new AtomicInteger();
        var key = cz.auderis.audatty.ssh.hostkey.HostKeyIdentity.fromPublicKey("host", 22,
                java.security.KeyPairGenerator.getInstance("Ed25519").generateKeyPair().getPublic());
        var binding = new cz.auderis.audatty.ssh.SshConnectionBinding(java.util.UUID.randomUUID(),
                cz.auderis.audatty.ssh.SshConnectionPurpose.SHELL, "host", 22, "user",
                java.net.InetSocketAddress.createUnresolved("host", 22),
                cz.auderis.audatty.ssh.hostkey.HostKeyVerificationResult.accepted(key,
                        cz.auderis.audatty.ssh.hostkey.HostKeyVerificationStatus.KNOWN_MATCH));
        var policy = new ShellTimeoutSettings(null, 0, 120, ShellTimeoutSettings.Hold.OFF, 900, "default", false, true);
        var desktop = new ShellTimeoutProtection.Desktop() {
            @Override public ShellTimeoutSettings settings() { return policy; }
            @Override public boolean current(SessionConnectionAttempt attempt) { return active.get() == attempt; }
            @Override public boolean alternateScreen() { return false; }
            @Override public long nanoTime() { return 0; }
            @Override public long clockOrigin() { return 0; }
            @Override public String sessionId() { return "test"; }
            @Override public void inputBlocked(ShellTimeoutProtection owner, boolean blocked) { }
        };
        var control = new TmuxTimeoutControl(callbacks::add);
        var oldAttempt = new SessionConnectionAttempt((attempt, bytes) -> {}, attempt -> {}, (attempt, failure) -> {});
        var newAttempt = new SessionConnectionAttempt((attempt, bytes) -> {}, attempt -> {}, (attempt, failure) -> {});
        oldAttempt.verifiedBinding = java.util.Optional.of(binding);
        newAttempt.verifiedBinding = java.util.Optional.of(binding);
        oldAttempt.handle = new FakeSession() {
            @Override public cz.auderis.audatty.ssh.SshTmuxTimeout.Response tmuxTimeout(
                    cz.auderis.audatty.ssh.SshTmuxTimeout.Request request) {
                return new cz.auderis.audatty.ssh.SshTmuxTimeout.Response(oldCalls.incrementAndGet() == 1
                        ? cz.auderis.audatty.ssh.SshTmuxTimeout.Status.ARMED
                        : cz.auderis.audatty.ssh.SshTmuxTimeout.Status.CANCELLED, null, null);
            }
        };
        newAttempt.handle = new FakeSession() {
            @Override public cz.auderis.audatty.ssh.SshTmuxTimeout.Response tmuxTimeout(
                    cz.auderis.audatty.ssh.SshTmuxTimeout.Request request) {
                newCalls.incrementAndGet();
                return new cz.auderis.audatty.ssh.SshTmuxTimeout.Response(
                        cz.auderis.audatty.ssh.SshTmuxTimeout.Status.ARMED, null, null);
            }
        };
        var oldOwner = new ShellTimeoutProtection(oldAttempt, control, desktop);
        var newOwner = new ShellTimeoutProtection(newAttempt, control, desktop);
        var first = new AtomicInteger();
        var second = new AtomicInteger();
        try {
            active.set(oldAttempt);
            SwingUtilities.invokeAndWait(() -> oldOwner.onSignal(new cz.auderis.audatty.terminal.core.ShellTimeoutSignal(
                    cz.auderis.audatty.terminal.core.ShellTimeoutSignal.Kind.PROMPT, "tmux-1", "%1", "bash", 1, 60, 900, "default")));
            var oldArm = callbacks.poll(5, TimeUnit.SECONDS);
            assertThat(oldArm).isNotNull();
            SwingUtilities.invokeAndWait(oldArm);
            SwingUtilities.invokeAndWait(() -> {
                oldOwner.cancel(first::incrementAndGet);
                oldOwner.cancel(second::incrementAndGet);
            });
            var oldCancellation = callbacks.poll(5, TimeUnit.SECONDS);
            assertThat(oldCancellation).isNotNull();
            active.set(newAttempt);
            SwingUtilities.invokeAndWait(() -> newOwner.onSignal(new cz.auderis.audatty.terminal.core.ShellTimeoutSignal(
                    cz.auderis.audatty.terminal.core.ShellTimeoutSignal.Kind.PROMPT, "tmux-2", "%2", "bash", 1, 60, 900, "default")));
            var newArm = callbacks.poll(5, TimeUnit.SECONDS);
            assertThat(newArm).isNotNull();
            SwingUtilities.invokeAndWait(newArm);
            SwingUtilities.invokeAndWait(() -> {
                assertThat(newOwner.armedPanes()).isEqualTo(1);
                oldCancellation.run();
                assertThat(first).hasValue(1);
                assertThat(second).hasValue(1);
                assertThat(newOwner.armedPanes()).isEqualTo(1);
            });
            assertThat(oldCalls).hasValue(2);
            assertThat(newCalls).hasValue(1);
        } finally {
            oldAttempt.stop();
            newAttempt.stop();
            control.close();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void lateTmuxCancellationCannotClearReplacementAttemptProtection(boolean cancelled) throws Exception {
        var callbacks = new LinkedBlockingQueue<Runnable>();
        var listeners = new LinkedBlockingQueue<SshShellSessionListener>();
        var key = cz.auderis.audatty.ssh.hostkey.HostKeyIdentity.fromPublicKey("host", 22,
                java.security.KeyPairGenerator.getInstance("Ed25519").generateKeyPair().getPublic());
        var binding = new cz.auderis.audatty.ssh.SshConnectionBinding(java.util.UUID.randomUUID(),
                cz.auderis.audatty.ssh.SshConnectionPurpose.SHELL, "host", 22, "user",
                java.net.InetSocketAddress.createUnresolved("host", 22),
                cz.auderis.audatty.ssh.hostkey.HostKeyVerificationResult.accepted(key,
                        cz.auderis.audatty.ssh.hostkey.HostKeyVerificationStatus.KNOWN_MATCH));
        SshShellSessionConnector connector = (parameters, size, listener) -> {
            listeners.add(listener);
            return new FakeSession() {
                private int calls;
                @Override public java.util.Optional<cz.auderis.audatty.ssh.SshConnectionBinding> connectionBinding() {
                    return java.util.Optional.of(binding);
                }
                @Override public cz.auderis.audatty.ssh.SshTmuxTimeout.Response tmuxTimeout(
                        cz.auderis.audatty.ssh.SshTmuxTimeout.Request request) {
                    return new cz.auderis.audatty.ssh.SshTmuxTimeout.Response(
                            ++calls == 1 ? cz.auderis.audatty.ssh.SshTmuxTimeout.Status.ARMED
                                    : cancelled ? cz.auderis.audatty.ssh.SshTmuxTimeout.Status.CANCELLED
                                    : cz.auderis.audatty.ssh.SshTmuxTimeout.Status.UNAVAILABLE, null, null);
                }
            };
        };
        var panel = new TerminalPanel(new TerminalScreen(new TerminalSize(80, 25), 100));
        var control = new TmuxTimeoutControl(callbacks::add);
        try (var coordinator = new TerminalSessionCoordinator(panel, connector, null, System::nanoTime, control)) {
            SwingUtilities.invokeAndWait(() -> coordinator.setShellTimeoutSettings(new ShellTimeoutSettings(
                    null, 0, 120, ShellTimeoutSettings.Hold.OFF, 900, "default", false, true)));
            coordinator.connect(parameters());
            var oldListener = listeners.poll(5, TimeUnit.SECONDS);
            assertThat(oldListener).isNotNull();
            awaitCondition(coordinator::canDisconnect);
            SwingUtilities.invokeAndWait(() -> timeoutReport(panel, "prompt;tmux-1;%1;bash;1;60;900;default"));
            Runnable oldArm = callbacks.poll(5, TimeUnit.SECONDS);
            assertThat(oldArm).isNotNull();
            SwingUtilities.invokeAndWait(oldArm);

            var attemptField = TerminalSessionCoordinator.class.getDeclaredField("currentAttempt");
            attemptField.setAccessible(true);
            var oldAttempt = (SessionConnectionAttempt) attemptField.get(coordinator);
            var timeoutField = TerminalSessionCoordinator.class.getDeclaredField("timeoutController");
            timeoutField.setAccessible(true);
            var timeoutController = (SessionTimeoutController) timeoutField.get(coordinator);
            var continuations = new AtomicInteger();
            SwingUtilities.invokeAndWait(() -> timeoutController.cancelTmuxProtection(oldAttempt, continuations::incrementAndGet));
            Runnable oldCancellation = callbacks.poll(5, TimeUnit.SECONDS);
            assertThat(oldCancellation).isNotNull();
            oldListener.onEvent(new SshShellSessionEvent(SshShellSessionEventType.CLOSED, null, ""));
            awaitCondition(coordinator::canConnect);
            coordinator.connect(parameters());
            assertThat(listeners.poll(5, TimeUnit.SECONDS)).isNotNull();
            awaitCondition(coordinator::canDisconnect);
            SwingUtilities.invokeAndWait(() -> timeoutReport(panel, "prompt;tmux-2;%2;bash;1;60;900;default"));
            Runnable replacementArm = callbacks.poll(5, TimeUnit.SECONDS);
            assertThat(replacementArm).isNotNull();
            SwingUtilities.invokeAndWait(replacementArm);
            SwingUtilities.invokeAndWait(() -> {
                var warning = coordinator.shellTimeoutWarning();
                var diagnostic = coordinator.shellTimeoutDiagnostic();
                assertThat(coordinator.armedTmuxPanes()).isEqualTo(1);
                timeoutReport(panel, "prompt;-;-;bash;1;60;900;default");
                coordinator.holdShell();
                timeoutController.setTimeoutInputBlocked(oldAttempt.timeoutProtection, false);
                assertThat(panel.emitPasteText("blocked paste")).isFalse();
                assertThat(coordinator.replayInputSequence("blocked")).isFalse();
                oldCancellation.run();
                assertThat(coordinator.shellTimeoutWarning().panes()).containsAll(warning.panes());
                assertThat(coordinator.armedTmuxPanes()).isEqualTo(1);
                assertThat(coordinator.shellTimeoutDiagnostic()).isEqualTo(diagnostic);
                assertThat(continuations).hasValue(1);
            });
        }
    }

    @ParameterizedTest
    @CsvSource({"true, false", "false, false", "true, true", "false, true"})
    void shellHoldGatesInputUntilMatchingShellReportsStartedOrRejected(boolean ready, boolean automatic) throws Exception {
        var connector = new FakeConnector();
        var panel = new TerminalPanel(new TerminalScreen(new TerminalSize(80, 25), 100));
        try (var coordinator = new TerminalSessionCoordinator(panel, connector)) {
            coordinator.connect(parameters());
            awaitConnection(connector, coordinator);
            SwingUtilities.invokeAndWait(() -> {
                timeoutReport(panel, "prompt;-;-;bash;1;60;900;default");
                assertThat(coordinator.shellTimeoutWarning().text()).isEqualTo("01:00");
                if (automatic) {
                    coordinator.setShellTimeoutSettings(new ShellTimeoutSettings(
                            null, 0, 120, ShellTimeoutSettings.Hold.ON_DISPLAY_SLEEP,
                            900, "default", false, false));
                    coordinator.runAutomaticShellHold(true);
                } else {
                    coordinator.holdShell();
                }
                assertThat(coordinator.shellHeld()).isFalse();
                assertThat(coordinator.replayInputSequence("blocked")).isFalse();
                assertThat(panel.emitPasteText("blocked paste")).isFalse();
            });
            assertThat(coordinator.awaitInputWritten(Duration.ofSeconds(1))).isTrue();
            SwingUtilities.invokeAndWait(() -> {
                timeoutReport(panel, "ready;-;-;bash;2");
                assertThat(coordinator.replayInputSequence("still blocked")).isFalse();
                timeoutReport(panel, (ready ? "ready" : "rejected") + ";-;-;bash;1");
            });
            assertThat(coordinator.awaitInputWritten(Duration.ofSeconds(1))).isTrue();
            SwingUtilities.invokeAndWait(() -> {
                if (ready) {
                    assertThat(coordinator.replayInputSequence("still blocked")).isFalse();
                    timeoutReport(panel, "leave;-;-;bash;1");
                    timeoutReport(panel, "started;-;-;bash;1");
                }
                assertThat(coordinator.shellHeld()).isEqualTo(ready);
                assertThat(coordinator.replayInputSequence("resumed")).isTrue();
                timeoutReport(panel, "prompt;-;-;bash;2;60;900;default");
                assertThat(coordinator.shellHeld()).isFalse();
            });
            assertThat(coordinator.awaitInputWritten(Duration.ofSeconds(1))).isTrue();
            assertThat(connector.session.writes.stream().map(bytes -> new String(bytes, StandardCharsets.US_ASCII)))
                    .containsExactlyElementsOf(ready ? List.of("\u001b[983~", "\u001b[984~", "resumed")
                            : List.of("\u001b[983~", "resumed"));
        }
    }

    private static void timeoutReport(TerminalPanel panel, String payload) {
        timeoutReport(panel, 1, payload);
    }

    private static void timeoutReport(TerminalPanel panel, int version, String payload) {
        panel.acceptOutput(("\u001b]8247;audatty-timeout;" + version + ";" + payload + "\u0007").getBytes(StandardCharsets.US_ASCII));
    }

    @ParameterizedTest
    @ValueSource(longs = {999_999_999, Long.MAX_VALUE})
    void sendsTheCurrentHoldParametersAfterAVersionTwoReady(long duration) throws Exception {
        var connector = new FakeConnector();
        var panel = new TerminalPanel(new TerminalScreen(new TerminalSize(80, 25), 100));
        try (var coordinator = new TerminalSessionCoordinator(panel, connector)) {
            coordinator.connect(parameters());
            awaitConnection(connector, coordinator);
            SwingUtilities.invokeAndWait(() -> {
                timeoutReport(panel, 2, "prompt;-;-;bash;1;900;hold");
                coordinator.setShellTimeoutSettings(new ShellTimeoutSettings(null, 0, 120, null,
                        duration, "site_hold", false, false));
                assertThat(coordinator.canHoldShell()).isTrue();
                coordinator.holdShell();
                timeoutReport(panel, 1, "ready;-;-;bash;1");
                timeoutReport(panel, 2, "ready;-;-;bash;1");
            });
            assertThat(coordinator.awaitInputWritten(Duration.ofSeconds(1))).isTrue();
            var writes = connector.session.writes.stream().map(bytes -> new String(bytes, StandardCharsets.US_ASCII)).toList();
            assertThat(writes).hasSize(2);
            assertThat(writes.getFirst()).isEqualTo("\u001b[983~");
            String dispatch = writes.getLast();
            var parts = java.util.regex.Pattern.compile("\u001b\\[(99[01][0-9])~").matcher(dispatch);
            var hex = new StringBuilder();
            int frameEnd = 0;
            while (parts.find()) {
                assertThat(parts.start()).isEqualTo(frameEnd);
                hex.append(Character.forDigit(Integer.parseInt(parts.group(1)) - 9900, 16));
                frameEnd = parts.end();
            }
            assertThat(dispatch.substring(frameEnd)).isEqualTo("\u001b[984~");
            assertThat(new String(java.util.HexFormat.of().parseHex(hex), StandardCharsets.US_ASCII))
                    .isEqualTo(duration + ":site_hold");
            SwingUtilities.invokeAndWait(() -> {
                timeoutReport(panel, 2, "started;-;-;bash;1;6");
                assertThat(coordinator.shellHeld()).isFalse();
                timeoutReport(panel, 2, "started;-;-;bash;1;" + duration);
                assertThat(coordinator.shellHeld()).isTrue();
            });
        }
    }

    @ParameterizedTest
    @CsvSource({
            "CLOSED, IDLE_TIMEOUT, SSH connection timed out while idle. Reconnect to continue.",
            "CLOSED, REMOTE_DISCONNECT, The SSH server disconnected. Reconnect to continue.",
            "CLOSED, untrusted, SSH connection ended. Check connectivity and reconnect.",
            "FAILURE, TRANSPORT_ERROR, The SSH session ended with an error. Check the connection and reconnect. Verify the last command's outcome before repeating it."
    })
    void explainsCloseOnceInStatusAndLog(SshShellSessionEventType type, String reason, String expected) throws Exception {
        var logger = (ch.qos.logback.classic.Logger) org.slf4j.LoggerFactory.getLogger(TerminalSessionCoordinator.class);
        var captured = new ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent>();
        captured.start();
        logger.addAppender(captured);
        var connector = new FakeConnector();
        var panel = new TerminalPanel(new TerminalScreen(new TerminalSize(80, 25), 100));
        var messages = new java.util.concurrent.CopyOnWriteArrayList<String>();
        try (var coordinator = new TerminalSessionCoordinator(panel, connector)) {
            coordinator.setStatusConsumer(status -> {
                if (status.connectionState() == SshConnectionState.DISCONNECTED) messages.add(status.statusBarText("Disconnected"));
                if (status.connectionState() == SshConnectionState.FAILED) messages.add(status.message());
            });
            coordinator.connect(parameters());
            awaitConnection(connector, coordinator);
            var event = new SshShellSessionEvent(type, null, "unsafe detail",
                    java.util.Map.of("reason", reason));
            connector.listener.onEvent(event);
            connector.listener.onEvent(event);
            awaitCondition(() -> !messages.isEmpty());
            SwingUtilities.invokeAndWait(() -> assertThat(messages).singleElement().asString().endsWith(expected));
            var logged = captured.list.stream().map(ch.qos.logback.classic.spi.ILoggingEvent::getFormattedMessage).toList();
            assertThat(logged).filteredOn(line -> line.contains(expected)).hasSize(1);
            assertThat(logged).filteredOn(line -> line.contains("event=START")).singleElement().asString()
                    .contains("attempt=1", "trigger=INITIAL", "keepaliveSeconds=14400");
            assertThat(logged).filteredOn(line -> line.contains("event=END")).singleElement().asString()
                    .contains("reason=" + (reason.equals("untrusted") ? "UNKNOWN" : reason), "connectedMs=", "receivedBytes=");
            assertThat(logged).noneMatch(line -> line.contains("unsafe detail") || line.contains("untrusted"));
        } finally {
            logger.detachAppender(captured);
            captured.stop();
        }
    }

    @Test
    void earlyReadFailureNeverPublishesConnectedAndDrainsStartupOutput() throws Exception {
        FakeSession session = new FakeSession();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(25, 2), 10));
        CountDownLatch failed = new CountDownLatch(1);
        var states = new java.util.concurrent.CopyOnWriteArrayList<SshConnectionState>();
        SshShellSessionConnector connector = (parameters, size, listener) -> {
            listener.onEvent(SshShellSessionEvent.output("startup".getBytes(StandardCharsets.US_ASCII)));
            listener.onEvent(SshShellSessionEvent.failure(new IOException("read failed")));
            return session;
        };
        try (var coordinator = new TerminalSessionCoordinator(panel, connector)) {
            coordinator.setStatusConsumer(status -> {
                states.add(status.connectionState());
                if (status.connectionState() == SshConnectionState.FAILED) failed.countDown();
            });
            coordinator.connect(parameters());
            assertThat(failed.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(states).containsExactly(SshConnectionState.CONNECTING, SshConnectionState.FAILED);
            SwingUtilities.invokeAndWait(() -> assertThat(panel.visibleText()).contains("startup"));
        }
    }

    @ParameterizedTest
    @CsvSource({"CLOSED", "FAILURE"})
    void terminalEventClosesInputBeforeEdtProcessesQueuedWork(SshShellSessionEventType type) throws Exception {
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(30, 2), 10));
        CountDownLatch edtBlocked = new CountDownLatch(1);
        CountDownLatch releaseEdt = new CountDownLatch(1);
        CountDownLatch inputDone = new CountDownLatch(1);
        CountDownLatch ended = new CountDownLatch(1);
        AtomicBoolean accepted = new AtomicBoolean(true);
        try (var coordinator = new TerminalSessionCoordinator(panel, connector)) {
            coordinator.connect(parameters());
            awaitConnection(connector, coordinator);
            coordinator.setStatusConsumer(status -> {
                if (status.connectionState() == SshConnectionState.DISCONNECTED || status.connectionState() == SshConnectionState.FAILED) {
                    ended.countDown();
                }
            });
            SwingUtilities.invokeLater(() -> {
                edtBlocked.countDown();
                try { releaseEdt.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            });
            assertThat(edtBlocked.await(5, TimeUnit.SECONDS)).isTrue();
            SwingUtilities.invokeLater(() -> { accepted.set(coordinator.replayInputSequence("late")); inputDone.countDown(); });
            connector.listener.onEvent(SshShellSessionEvent.output("retained".getBytes(StandardCharsets.US_ASCII)));
            connector.listener.onEvent(new SshShellSessionEvent(type, null, "read failure"));
            releaseEdt.countDown();
            assertThat(inputDone.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(accepted).isFalse();
            assertThat(ended.await(5, TimeUnit.SECONDS)).isTrue();
            SwingUtilities.invokeAndWait(() -> assertThat(panel.visibleText()).contains("retained"));
            assertThat(connector.session.writes).isEmpty();
        } finally {
            releaseEdt.countDown();
        }
    }

    @Test
    void rejectionFeedbackIsCoalescedAndRearmsAfterCooldown() throws Exception {
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        var now = new java.util.concurrent.atomic.AtomicLong();
        List<UserDiagnostic> diagnostics = new java.util.concurrent.CopyOnWriteArrayList<>();
        try (var coordinator = new TerminalSessionCoordinator(panel, connector, null, now::get)) {
            coordinator.setDiagnosticConsumer(diagnostics::add);
            coordinator.connect(parameters());
            awaitConnection(connector, coordinator);
            String oversized = "a".repeat(1_048_577);
            assertThat(coordinator.replayInputSequence(oversized)).isFalse();
            assertThat(coordinator.replayInputSequence(oversized)).isFalse();
            assertThat(diagnostics).hasSize(1);
            assertThat(diagnostics.getFirst().message()).contains("1 MiB");
            now.set(TimeUnit.SECONDS.toNanos(6));
            assertThat(coordinator.replayInputSequence(oversized)).isFalse();
            assertThat(diagnostics).hasSize(2);
        }
    }

    @Test
    void deliversLargeEventThroughBoundedProductionHandoffInOrder() throws Exception {
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        byte[] input = new byte[1_100_000];
        for (int index = 0; index < input.length; index++) {
            input[index] = index % 40 == 39 ? (byte) '\n' : (byte) ('A' + index % 26);
        }
        var observed = new java.io.ByteArrayOutputStream();
        var delivered = new CountDownLatch(1);
        var largest = new AtomicInteger();
        try (TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector)) {
            coordinator.rawCommunicationCapture().addListener(packet -> {
                byte[] bytes = packet.bytes();
                largest.accumulateAndGet(bytes.length, Math::max);
                observed.writeBytes(bytes);
                if (observed.size() == input.length) delivered.countDown();
            });
            coordinator.connect(parameters());
            awaitConnection(connector, coordinator);
            SwingUtilities.invokeAndWait(() -> assertThat(coordinator.beginRawCapture()).isTrue());
            Thread producer = Thread.ofVirtual().start(() -> connector.listener.onEvent(SshShellSessionEvent.output(input)));
            assertThat(delivered.await(20, TimeUnit.SECONDS)).isTrue();
            producer.join();
            assertThat(observed.toByteArray()).isEqualTo(input);
            assertThat(largest.get()).isLessThanOrEqualTo(8_192);
            assertThat(coordinator.outputHighWaterBytes()).isLessThanOrEqualTo(1_048_576);
        }
    }

    @ParameterizedTest
    @CsvSource({"false, 1048577", "true, 1048576"})
    void rejectsOversizedReplayAsOneUnit(boolean bracketed, int characters) throws Exception {
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        List<UserDiagnostic> diagnostics = new java.util.concurrent.CopyOnWriteArrayList<>();
        try (TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector)) {
            coordinator.setDiagnosticConsumer(diagnostics::add);
            coordinator.connect(parameters());
            awaitConnection(connector, coordinator);
            SwingUtilities.invokeAndWait(() -> panel.screen().setBracketedPaste(bracketed));
            assertThat(coordinator.replayInputSequence("a".repeat(characters))).isFalse();
            assertThat(coordinator.replayInputSequence("a".repeat(characters))).isFalse();
            awaitWrites(coordinator);
            assertThat(connector.session.writes).isEmpty();
            assertThat(diagnostics).hasSize(1);
            assertThat(coordinator.semanticStateSource().snapshot().recentLocalActivities())
                    .noneMatch(activity -> activity.type().name().equals("INPUT_SEQUENCE_REPLAY"));
        }
    }

    @ParameterizedTest
    @CsvSource({"true", "false"})
    void shouldReplaceReconnectParametersOnSuccessfulEarlyEof(boolean keyAuthentication) throws Exception {
        var observed = new LinkedBlockingQueue<SshConnectionParameters>();
        var attempts = new AtomicInteger();
        SshShellSessionConnector connector = (parameters, size, listener) -> {
            observed.add(parameters);
            if (attempts.incrementAndGet() <= 2) {
                listener.onEvent(new SshShellSessionEvent(SshShellSessionEventType.CLOSED, null, ""));
            }
            return new FakeSession();
        };
        var first = new SshConnectionParameters("first", 22, "user", new SshAuthentication.PublicKeyFile(java.nio.file.Path.of("first_key")));
        var replacement = new SshConnectionParameters("replacement", 2222, "user",
                keyAuthentication ? new SshAuthentication.PublicKeyFile(java.nio.file.Path.of("replacement_key"))
                                  : new SshAuthentication.Password(new char[0]));
        var panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        try (var coordinator = new TerminalSessionCoordinator(panel, connector)) {
            for (var parameters : List.of(first, replacement)) {
                CountDownLatch ended = new CountDownLatch(1);
                coordinator.setStatusConsumer(status -> {
                    if (status.connectionState() == SshConnectionState.DISCONNECTED) {
                        ended.countDown();
                    }
                });
                coordinator.connect(parameters);
                assertThat(observed.poll(5, TimeUnit.SECONDS)).isEqualTo(parameters);
                assertThat(ended.await(5, TimeUnit.SECONDS)).isTrue();
            }
            assertThat(coordinator.canReconnect()).isEqualTo(keyAuthentication);
            coordinator.reconnect();
            if (keyAuthentication) {
                assertThat(observed.poll(5, TimeUnit.SECONDS)).isEqualTo(replacement);
            } else {
                SwingUtilities.invokeAndWait(() -> {});
                assertThat(observed).isEmpty();
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"false", "true"})
    void offersRetryAfterAFailedAttemptUntilTheNextOneStarts(boolean keyAuthentication) throws Exception {
        var fail = new java.util.concurrent.atomic.AtomicBoolean(true);
        SshShellSessionConnector connector = (parameters, size, listener) -> {
            if (fail.get()) throw new java.net.ConnectException("refused");
            return new FakeSession();
        };
        var parameters = new SshConnectionParameters("host", 22, "user", keyAuthentication
                ? new SshAuthentication.PublicKeyFile(java.nio.file.Path.of("key")) : new SshAuthentication.Password(new char[0]));
        try (var coordinator = new TerminalSessionCoordinator(new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10)), connector)) {
            var states = new LinkedBlockingQueue<SshConnectionState>();
            coordinator.setStatusConsumer(status -> {
                if (status.connectionState() != SshConnectionState.CONNECTING) states.add(status.connectionState());
            });
            assertThat(coordinator.canRetry()).isFalse();
            coordinator.connect(parameters);
            assertThat(states.poll(5, TimeUnit.SECONDS)).isNotNull();
            assertThat(coordinator.canRetry()).isTrue();
            assertThat(coordinator.canReconnect()).isFalse();
            assertThat(coordinator.developmentJobParameters()).isNull();

            fail.set(false);
            states.clear();
            coordinator.connect(parameters);
            assertThat(states.poll(5, TimeUnit.SECONDS)).isEqualTo(SshConnectionState.CONNECTED);
            assertThat(coordinator.canRetry()).isFalse();
            assertThat(coordinator.canReconnect()).isEqualTo(keyAuthentication);
        }
    }

    @Test
    void freshCaptureClearsPriorAttemptContentAndKeepsLiveTerminalModes() throws Exception {
        var listeners = new LinkedBlockingQueue<SshShellSessionListener>();
        var publicKey = java.security.KeyPairGenerator.getInstance("Ed25519").generateKeyPair().getPublic();
        SshShellSessionConnector connector = (parameters, size, listener) -> {
            listeners.add(listener);
            return new FakeSession() {
                @Override public java.util.Optional<cz.auderis.audatty.ssh.SshConnectionBinding> connectionBinding() {
                    var host = cz.auderis.audatty.ssh.hostkey.HostKeyIdentity.fromPublicKey(parameters.host(), parameters.port(), publicKey);
                    var verified = cz.auderis.audatty.ssh.hostkey.HostKeyVerificationResult.accepted(host,
                            cz.auderis.audatty.ssh.hostkey.HostKeyVerificationStatus.KNOWN_MATCH);
                    return java.util.Optional.of(new cz.auderis.audatty.ssh.SshConnectionBinding(java.util.UUID.randomUUID(),
                            cz.auderis.audatty.ssh.SshConnectionPurpose.SHELL, parameters.host(),
                            parameters.port(), parameters.username(),
                            java.net.InetSocketAddress.createUnresolved(parameters.host(), parameters.port()), verified,
                            List.of(new cz.auderis.audatty.ssh.SshConnectionBinding.Hop(parameters.host(), parameters.port(),
                                    parameters.username(), host.keyDetails().fingerprint())), ""));
                }
            };
        };
        var screen = new TerminalScreen(new TerminalSize(24, 3), 10);
        var panel = new TerminalPanel(screen);
        try (var coordinator = new TerminalSessionCoordinator(panel, connector)) {
            var key = new SshConnectionParameters("host", 22, "user",
                    new SshAuthentication.PublicKeyFile(java.nio.file.Path.of("id_rsa")));
            coordinator.connect(key);
            var old = listeners.poll(5, TimeUnit.SECONDS);
            assertThat(old).isNotNull();
            awaitCondition(coordinator::canDisconnect);
            old.onEvent(SshShellSessionEvent.output("OLD_SENTINEL".getBytes(StandardCharsets.UTF_8)));
            awaitCondition(() -> screen.lineText(0).contains("OLD_SENTINEL"));
            var replaced = coordinator.captureInputTarget();
            var oldCapture = coordinator.captureEvidenceTarget();
            coordinator.disconnect();
            awaitCondition(coordinator::canConnect);
            coordinator.connect(key);
            var next = listeners.poll(5, TimeUnit.SECONDS);
            assertThat(next).isNotNull();
            awaitCondition(coordinator::canDisconnect);
            var receipts = new SessionReceiptFixture();
            var owner = AppMcpAuthorityFixture.client("agent-a");
            var receipt = receipts.issue("during-clear", "session", owner, () -> true, coordinator.captureInputTarget());
            coordinator.setCompletedCommandLookup(receipts::completed);
            assertThat(coordinator.submitMcpCommand("true", "during-clear", () -> true, receipt)).isTrue();
            assertThat(coordinator.awaitInputWritten(Duration.ofSeconds(2))).isTrue();
            next.onEvent(SshShellSessionEvent.output("\u001B]133;C\u0007".getBytes(StandardCharsets.UTF_8)));
            awaitCondition(() -> "during-clear".equals(coordinator.watchedCommandId()));
            SwingUtilities.invokeAndWait(() -> {
                screen.setBracketedPaste(true);
                assertThat(coordinator.startFreshEvidenceCapture(replaced)).isFalse();
                assertThat(screen.lineText(0)).contains("OLD_SENTINEL");
                assertThat(coordinator.startFreshEvidenceCapture(coordinator.captureInputTarget())).isTrue();
                assertThat(screen.lineText(0)).doesNotContain("OLD_SENTINEL");
                assertThat(screen.bracketedPaste()).isTrue();
            });
            assertThat(oldCapture.getAsBoolean()).isFalse();
            assertThat(coordinator.terminalEvidenceAvailable()).isTrue();
            next.onEvent(SshShellSessionEvent.output("\u001B]133;D;7\u0007".getBytes(StandardCharsets.UTF_8)));
            awaitCondition(() -> receipts.completed("during-clear"));
            assertThat(receipts.await("session", "during-clear", owner, 0).exitStatus()).isEqualTo(7);
            assertThat(coordinator.commandRanges()).isEmpty();
        }
    }

    @Test
    void shouldRejectReviewedPasteAndSensitiveSendAfterTheTargetIsReplaced() throws Exception {
        var oldSession = new FakeSession();
        var replacement = new FakeSession();
        var listeners = new LinkedBlockingQueue<SshShellSessionListener>();
        var connects = new AtomicInteger();
        SshShellSessionConnector connector = (parameters, size, listener) -> {
            listeners.add(listener);
            return connects.getAndIncrement() == 0 ? oldSession : replacement;
        };
        var panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        try (var coordinator = new TerminalSessionCoordinator(panel, connector)) {
            var key = new SshConnectionParameters("host", 22, "user", new SshAuthentication.PublicKeyFile(java.nio.file.Path.of("id_rsa")));
            coordinator.connect(key);
            assertThat(listeners.poll(5, TimeUnit.SECONDS)).isNotNull();
            awaitCondition(coordinator::canDisconnect);
            var sensitiveTarget = coordinator.captureInputTarget();
            var evidenceTarget = coordinator.captureEvidenceTarget();
            assertThat(coordinator.terminalEvidenceAvailable()).isTrue();
            var reviewed = new AtomicBoolean();
            AtomicBoolean pasted = new AtomicBoolean();
            var reviewFinished = new CountDownLatch(1);
            SwingUtilities.invokeLater(() -> {
                panel.setEditablePasteReviewer(request -> {
                    reviewed.set(true);
                    var loop = java.awt.Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
                    coordinator.setStatusConsumer(status -> {
                        if (status.connectionState() == SshConnectionState.CONNECTED) {
                            loop.exit();
                        }
                    });
                    coordinator.reconnect();
                    javax.swing.Timer deadline = new javax.swing.Timer(5000, _ -> loop.exit());
                    deadline.setRepeats(false);
                    deadline.start();
                    loop.enter();
                    deadline.stop();
                    return java.util.Optional.of(new cz.auderis.audatty.terminal.swing.TerminalPasteReviewRequest.Draft(PasteInspectionAction.PASTE_AS_IS, request.text()));
                });
                pasted.set(panel.emitPasteText("old\npaste"));
                reviewFinished.countDown();
            });
            assertThat(listeners.poll(5, TimeUnit.SECONDS)).isNotNull();
            assertThat(reviewFinished.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(reviewed.get()).isTrue();
            assertThat(pasted.get()).isFalse();
            assertThat(evidenceTarget.getAsBoolean()).isFalse();
            assertThat(coordinator.terminalEvidenceAvailable()).isFalse();
            assertThat(coordinator.sendSensitiveText("old secret".toCharArray(), sensitiveTarget)).isFalse();
            assertThat(coordinator.sendSensitiveText("current".toCharArray())).isTrue();
            awaitWrites(coordinator);
            assertThat(oldSession.writes).isEmpty();
            assertThat(replacement.writes).containsExactly("current".getBytes(StandardCharsets.UTF_8));
        }
    }

    @Test
    void shouldExposeFailedPartialDisposalAfterConnectCancellation() throws Exception {
        CountDownLatch connecting = new CountDownLatch(1);
        SshShellSessionConnector connector = (parameters, size, listener) -> {
            connecting.countDown();
            try {
                new CountDownLatch(1).await(5, TimeUnit.SECONDS);
                throw new IOException("Pending connect was not interrupted");
            } catch (InterruptedException cancellation) {
                throw new SshConnectCleanupException(cancellation, new IOException("fixture could not release a resource"));
            }
        };
        var panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        var diagnostics = new ArrayList<UserDiagnostic>();
        try (var coordinator = new TerminalSessionCoordinator(panel, connector)) {
            coordinator.setDiagnosticConsumer(diagnostics::add);
            coordinator.connect(parameters());
            assertThat(connecting.await(5, TimeUnit.SECONDS)).isTrue();
            assertThatThrownBy(() -> coordinator.closeAsync().toCompletableFuture().get(5, TimeUnit.SECONDS))
                    .isInstanceOf(ExecutionException.class).hasRootCauseMessage("fixture could not release a resource");
            assertThat(diagnostics).isEmpty();
        }
    }

    @Test
    void shouldInterruptBlockedConnectAndDisposeLateHandleOnClose() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch interrupted = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch disposed = new CountDownLatch(1);
        SshShellSessionConnector connector = (parameters, size, listener) -> {
            started.countDown();
            while (true) {
                try {
                    release.await();
                    break;
                } catch (InterruptedException exception) {
                    interrupted.countDown();
                }
            }
            return new SshShellSession() {
                public SshConnectionState state() { return SshConnectionState.CONNECTED; }
                public void write(byte[] bytes) { }
                public void resize(TerminalSize terminalSize) { }
                public void close() { disposed.countDown(); }
            };
        };
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);
        try {
            coordinator.connect(parameters());
            assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
            var cleanup = coordinator.closeAsync();
            coordinator.close();
            assertThat(interrupted.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(cleanup.toCompletableFuture()).isNotDone();
            release.countDown();
            cleanup.toCompletableFuture().get(5, TimeUnit.SECONDS);
        } finally {
            release.countDown();
        }
        assertThat(disposed.await(5, TimeUnit.SECONDS)).isTrue();
    }

    @ParameterizedTest
    @CsvSource({"false", "true"})
    void shouldDeliverStartupOutputAfterHandlePublicationAndNeverConnectAfterEarlyEof(boolean earlyEof) throws Exception {
        CountDownLatch emitted = new CountDownLatch(1);
        CountDownLatch returnHandle = new CountDownLatch(1);
        CountDownLatch remoteClosed = new CountDownLatch(1);
        FakeSession session = new FakeSession();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(25, 2), 10));
        var states = new java.util.concurrent.CopyOnWriteArrayList<SshConnectionState>();
        var diagnostics = new java.util.concurrent.CopyOnWriteArrayList<UserDiagnostic>();
        SshShellSessionConnector connector = (parameters, size, listener) -> {
            listener.onEvent(SshShellSessionEvent.state(SshConnectionState.CONNECTED));
            listener.onEvent(SshShellSessionEvent.output("startup\u001B[5n".getBytes(StandardCharsets.US_ASCII)));
            if (earlyEof) {
                listener.onEvent(new SshShellSessionEvent(SshShellSessionEventType.CLOSED, null, ""));
            }
            emitted.countDown();
            awaitLatch(returnHandle);
            return session;
        };
        try (TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector)) {
            coordinator.setDiagnosticConsumer(diagnostics::add);
            coordinator.setStatusConsumer(status -> {
                states.add(status.connectionState());
                if (status.connectionState() == SshConnectionState.DISCONNECTED) {
                    remoteClosed.countDown();
                }
            });
            coordinator.connect(parameters());
            assertThat(emitted.await(5, TimeUnit.SECONDS)).isTrue();
            SwingUtilities.invokeAndWait(() -> assertThat(panel.visibleText()).doesNotContain("startup"));
            assertThat(states).containsExactly(SshConnectionState.CONNECTING);
            returnHandle.countDown();
            if (earlyEof) {
                assertThat(remoteClosed.await(5, TimeUnit.SECONDS)).isTrue();
                assertThat(states).containsExactly(SshConnectionState.CONNECTING, SshConnectionState.DISCONNECTED);
            } else {
                awaitCondition(coordinator::canDisconnect);
                SwingUtilities.invokeAndWait(() -> {});
                awaitWrites(coordinator);
                assertThat(session.writes).containsExactly("\u001B[0n".getBytes(StandardCharsets.US_ASCII));
            }
            SwingUtilities.invokeAndWait(() -> assertThat(panel.visibleText()).contains("startup"));
            assertThat(diagnostics).isEmpty();
        } finally {
            returnHandle.countDown();
        }
    }

    @Test
    void shouldIgnoreOldCallbacksAndWriteFailureAfterReconnect() throws Exception {
        CountDownLatch blockedWrite = new CountDownLatch(1);
        CountDownLatch failWrite = new CountDownLatch(1);
        CountDownLatch writeFailed = new CountDownLatch(1);
        CountDownLatch connectedAgain = new CountDownLatch(2);
        CountDownLatch remoteClosed = new CountDownLatch(1);
        FakeSession oldSession = new FakeSession() {
            @Override
            public void write(byte[] bytes) throws IOException {
                blockedWrite.countDown();
                while (true) {
                    try {
                        failWrite.await();
                        break;
                    } catch (InterruptedException ignored) {
                        // Deliver the old failure after the replacement is installed.
                    }
                }
                writeFailed.countDown();
                throw new IOException("stale write");
            }
        };
        FakeSession replacement = new FakeSession();
        var listeners = new java.util.concurrent.LinkedBlockingQueue<SshShellSessionListener>();
        var connectCount = new java.util.concurrent.atomic.AtomicInteger();
        SshShellSessionConnector connector = (parameters, size, listener) -> {
            listeners.add(listener);
            return connectCount.getAndIncrement() == 0 ? oldSession : replacement;
        };
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(45, 2), 10));
        List<UserDiagnostic> diagnostics = new java.util.concurrent.CopyOnWriteArrayList<>();
        var key = new SshConnectionParameters("host", 22, "user", new SshAuthentication.PublicKeyFile(java.nio.file.Path.of("id_rsa")));
        try (TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector)) {
            coordinator.setDiagnosticConsumer(diagnostics::add);
            coordinator.setStatusConsumer(status -> {
                if (status.connectionState() == SshConnectionState.CONNECTED) {
                    connectedAgain.countDown();
                } else if (status.connectionState() == SshConnectionState.DISCONNECTED) {
                    remoteClosed.countDown();
                }
            });
            coordinator.connect(key);
            SshShellSessionListener oldListener = listeners.poll(5, TimeUnit.SECONDS);
            assertThat(oldListener).isNotNull();
            awaitCondition(coordinator::canDisconnect);
            assertThat(coordinator.sendMcpText("old", () -> true)).isTrue();
            assertThat(blockedWrite.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(coordinator.sendMcpText("discard", () -> true)).isTrue();
            oldListener.onEvent(SshShellSessionEvent.output("kept\u001B[".getBytes(StandardCharsets.US_ASCII)));
            oldListener.onEvent(new SshShellSessionEvent(SshShellSessionEventType.CLOSED, null, ""));
            assertThat(remoteClosed.await(5, TimeUnit.SECONDS)).isTrue();

            coordinator.reconnect();
            SshShellSessionListener newListener = listeners.poll(5, TimeUnit.SECONDS);
            assertThat(newListener).isNotNull();
            assertThat(connectedAgain.await(5, TimeUnit.SECONDS)).isTrue();
            oldListener.onEvent(SshShellSessionEvent.output("STALE".getBytes(StandardCharsets.US_ASCII)));
            oldListener.onEvent(SshShellSessionEvent.failure(new IOException("stale read")));
            oldListener.onEvent(SshShellSessionEvent.state(SshConnectionState.DISCONNECTED));
            failWrite.countDown();
            assertThat(writeFailed.await(5, TimeUnit.SECONDS)).isTrue();
            newListener.onEvent(SshShellSessionEvent.output("new".getBytes(StandardCharsets.US_ASCII)));
            assertThat(coordinator.sendMcpText("only new", () -> true)).isTrue();
            awaitWrites(coordinator);
            SwingUtilities.invokeAndWait(() -> assertThat(panel.visibleText()).contains("keptnew").doesNotContain("STALE"));
            assertThat(replacement.writes).containsExactly("only new".getBytes(StandardCharsets.UTF_8));
            assertThat(diagnostics).isEmpty();
            assertThat(coordinator.canDisconnect()).isTrue();
        } finally {
            failWrite.countDown();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void queuedMcpInputLosesAuthorityAtTheTransportWriter(boolean reset) throws Exception {
        CountDownLatch writing = new CountDownLatch(1);
        CountDownLatch resume = new CountDownLatch(1);
        FakeSession transport = new FakeSession() {
            @Override
            public void write(byte[] bytes) throws IOException {
                writing.countDown();
                awaitLatch(resume);
                super.write(bytes);
            }
        };
        var registry = new AppMcpSessionRegistry();
        AppMcpAuthorityFixture.setPreset(registry, McpAccessPreset.CONTROL_AND_PROBES);
        AppMcpAuthorityFixture.register(registry);
        var panel = new TerminalPanel(new TerminalScreen(new TerminalSize(45, 2), 10));
        try (var coordinator = new TerminalSessionCoordinator(panel, (parameters, size, listener) -> transport)) {
            try {
                coordinator.connect(new SshConnectionParameters("prod.example.test", 22, "ops",
                        new SshAuthentication.PublicKeyFile(java.nio.file.Path.of("fixture-key"))));
                awaitCondition(coordinator::canDisconnect);
                registry.updateTerminalInputTarget("session-1", coordinator);
                assertThat(registry.requestControl("session-1", client("agent-a")).granted()).isTrue();
                assertThat(registry.sendText("session-1", client("agent-a"), "accepted").accepted()).isTrue();
                assertThat(writing.await(5, TimeUnit.SECONDS)).isTrue();
                assertThat(registry.sendText("session-1", client("agent-a"), "queued").accepted()).isTrue();

                if (reset) {
                    registry.resetControlGrants();
                } else {
                    AppMcpAuthorityFixture.setPreset(registry, McpAccessPreset.READ_ONLY);
                    AppMcpAuthorityFixture.setPreset(registry, McpAccessPreset.CONTROL_AND_PROBES);
                }
                assertThat(registry.requestControl("session-1", client("agent-a")).granted()).isTrue();
                resume.countDown();
                awaitWrites(coordinator);

                assertThat(transport.writes).containsExactly("accepted".getBytes(StandardCharsets.UTF_8));
            } finally {
                resume.countDown();
            }
        }
    }

    private static void awaitLatch(CountDownLatch latch) throws IOException {
        try {
            if (!latch.await(5, TimeUnit.SECONDS)) {
                throw new IOException("Test gate did not open");
            }
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new IOException("Test gate interrupted", failure);
        }
    }

    @Test
    void shouldReleaseReaderBlockedByStartupOutputBeforeTheConnectorReturns() throws Exception {
        CountDownLatch readerStarted = new CountDownLatch(1);
        CountDownLatch readerFinished = new CountDownLatch(1);
        FakeSession session = new FakeSession();
        SshShellSessionConnector connector = (parameters, size, listener) -> {
            Thread.ofVirtual().start(() -> {
                byte[] chunk = {'x'};
                for (int i = 0; i < 128; i++) {
                    listener.onEvent(SshShellSessionEvent.output(chunk));
                }
                readerStarted.countDown();
                listener.onEvent(SshShellSessionEvent.output(chunk));
                readerFinished.countDown();
            });
            try {
                if (!readerFinished.await(5, TimeUnit.SECONDS)) {
                    throw new IOException("Output producer did not stop");
                }
            } catch (InterruptedException expected) {
                awaitLatch(readerFinished);
            }
            return session;
        };
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        try (TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector)) {
            coordinator.connect(parameters());
            assertThat(readerStarted.await(5, TimeUnit.SECONDS)).isTrue();
            SwingUtilities.invokeAndWait(() -> assertThat(panel.visibleText()).doesNotContain("x"));
            assertThat(readerFinished.getCount()).isOne();
            coordinator.closeAsync().toCompletableFuture().get(5, TimeUnit.SECONDS);
            assertThat(readerFinished.getCount()).isZero();
            assertThat(session.closed).isTrue();
        }
    }

    @ParameterizedTest
    @CsvSource({"1", "16"})
    void shouldOnlyNotifyStatusListenersWhenOutputChangesScreenMode(int chunks) throws Exception {
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(40, 2), 10));
        List<TerminalSessionStatus> statuses = new ArrayList<>();
        CountDownLatch endOfOutput = new CountDownLatch(1);
        panel.addTitleListener(title -> endOfOutput.countDown());
        try (TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector)) {
            coordinator.setStatusConsumer(statuses::add);
            coordinator.connect(parameters());
            awaitConnection(connector, coordinator);
            SwingUtilities.invokeAndWait(() -> {
                statuses.clear();
                connector.listener.onEvent(SshShellSessionEvent.output("\u001B[?1049h".getBytes(StandardCharsets.UTF_8)));
                for (int index = 0; index < chunks; index++) {
                    connector.listener.onEvent(SshShellSessionEvent.output(new byte[] {'x'}));
                }
                connector.listener.onEvent(SshShellSessionEvent.output("\u001B]2;done\u0007".getBytes(StandardCharsets.US_ASCII)));
            });

            assertThat(endOfOutput.await(5, TimeUnit.SECONDS)).isTrue();
            SwingUtilities.invokeAndWait(() -> {
                assertThat(panel.visibleText()).startsWith("x".repeat(chunks));
                assertThat(statuses).singleElement().satisfies(status -> assertThat(status.alternateScreen()).isTrue());
            });
        }
    }

    @Test
    void shouldFinishDeliveringLargeOutputInOrderAcrossEdtTurns() throws Exception {
        FakeConnector connector = new FakeConnector();
        TerminalScreen screen = new TerminalScreen(new TerminalSize(40, 2), 256);
        TerminalPanel panel = new TerminalPanel(screen);
        CountDownLatch endOfOutput = new CountDownLatch(1);
        panel.addTitleListener(title -> {
            if (title.equals("done")) {
                endOfOutput.countDown();
            }
        });
        try (TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector)) {
            coordinator.connect(parameters());
            awaitConnection(connector, coordinator);
            StringBuilder output = new StringBuilder();
            for (int line = 1; line <= 200; line++) {
                output.append(line).append("\r\n");
            }
            for (byte value : output.toString().getBytes(StandardCharsets.US_ASCII)) {
                connector.listener.onEvent(SshShellSessionEvent.output(new byte[] {value}));
            }
            connector.listener.onEvent(SshShellSessionEvent.output("tail\u001B]2;done\u0007".getBytes(StandardCharsets.US_ASCII)));

            assertThat(endOfOutput.await(5, TimeUnit.SECONDS)).isTrue();
            List<String> displayed = new ArrayList<>();
            SwingUtilities.invokeAndWait(() -> {
                for (int line = 0; line <= 200; line++) {
                    displayed.add(screen.absoluteLineText(line, 0, 39).stripTrailing());
                }
            });
            assertThat(displayed).containsExactlyElementsOf(
                    java.util.stream.Stream.concat(
                            java.util.stream.IntStream.rangeClosed(1, 200).mapToObj(Integer::toString),
                            java.util.stream.Stream.of("tail")).toList());
        }
    }

    /**
     * Coordinates the should write terminal input to connected session helper behavior for the surrounding workflow.
     */
    @Test
    void shouldWriteTerminalInputToConnectedSession() throws InterruptedException {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);
        coordinator.connect(parameters());
        awaitConnection(connector, coordinator);

        // When
        KeyEvent event = new KeyEvent(panel, KeyEvent.KEY_TYPED, 0, 0, KeyEvent.VK_UNDEFINED, 'A');
        for (java.awt.event.KeyListener listener : panel.getKeyListeners()) {
            listener.keyTyped(event);
        }

        // Then
        awaitWrites(coordinator);
        assertThat(connector.session.writes).containsExactly(new byte[] { 'A' });
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .connectionHealth()
                              .bytesSent()).isEqualTo(1);
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .connectionHealth()
                              .lastSentAt()).isPresent();
    }

    private static SshConnectionParameters parameters() {
        return new SshConnectionParameters("host", 22, "user", new SshAuthentication.Password(new char[0]));
    }

    private static void awaitConnection(FakeConnector connector, TerminalSessionCoordinator coordinator) throws InterruptedException {
        assertThat(connector.connected.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(connector.session).isNotNull();
        awaitCondition(coordinator::canDisconnect);
    }

    private static void awaitWrites(TerminalSessionCoordinator coordinator) {
        assertThat(coordinator.awaitInputWritten(java.time.Duration.ofSeconds(5))).isTrue();
    }

    /**
     * Coordinates the should mark prompt idle session as command editing when user input is sent helper behavior for the surrounding workflow.
     */
    @Test
    void shouldMarkPromptIdleSessionAsCommandEditingWhenUserInputIsSent() throws InterruptedException {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);
        coordinator.connect(parameters());
        awaitConnection(connector, coordinator);
        connector.listener.onEvent(SshShellSessionEvent.output("\u001B]133;A\u0007\u001B]133;B\u0007".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        awaitCondition(() -> coordinator.semanticStateSource()
                                        .snapshot()
                                        .shellState() == SessionShellState.PROMPT_IDLE);

        // When
        KeyEvent event = new KeyEvent(panel, KeyEvent.KEY_TYPED, 0, 0, KeyEvent.VK_UNDEFINED, 'A');
        for (java.awt.event.KeyListener listener : panel.getKeyListeners()) {
            listener.keyTyped(event);
        }

        // Then
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .shellState()).isEqualTo(SessionShellState.COMMAND_EDITING);
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .shellStateProvenance())
                .hasValueSatisfying(provenance -> assertThat(provenance.source()).isEqualTo("terminal-input"));
    }

    /**
     * Coordinates the await condition helper behavior for the surrounding workflow.
     */
    private static void awaitCondition(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!condition.getAsBoolean() && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
    }

    /**
     * Coordinates the should connect with last reported terminal size helper behavior for the surrounding workflow.
     */
    @Test
    void shouldConnectWithLastReportedTerminalSize() throws InterruptedException {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        panel.setSize(120, 60);
        panel.dispatchEvent(new java.awt.event.ComponentEvent(panel, java.awt.event.ComponentEvent.COMPONENT_RESIZED));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);

        // When
        coordinator.connect(parameters());
        awaitConnection(connector, coordinator);

        // Then
        assertThat(connector.initialSize).isEqualTo(panel.currentTerminalSize());
    }

    /**
     * Coordinates the should refresh terminal size before connecting helper behavior for the surrounding workflow.
     */
    @Test
    void shouldRefreshTerminalSizeBeforeConnecting() throws InterruptedException {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        panel.setSize(240, 120);
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);

        // When
        coordinator.connect(parameters());
        awaitConnection(connector, coordinator);

        // Then
        assertThat(connector.initialSize).isEqualTo(panel.estimateTerminalSize());
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .connectionState()).contains("CONNECTED");
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .connectionStateProvenance())
                .hasValueSatisfying(provenance -> assertThat(provenance.source()).isEqualTo("ssh-session"));
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .terminalSize()).contains(connector.initialSize);
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .terminalSizeProvenance())
                .hasValueSatisfying(provenance -> assertThat(provenance.source()).isEqualTo("terminal-panel"));
    }

    /**
     * Coordinates the should ignore input after remote channel close helper behavior for the surrounding workflow.
     */
    @Test
    void shouldIgnoreInputAfterRemoteChannelClose() throws InterruptedException {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);
        coordinator.connect(parameters());
        awaitConnection(connector, coordinator);
        connector.listener.onEvent(new SshShellSessionEvent(cz.auderis.audatty.ssh.SshShellSessionEventType.CLOSED, new byte[0], ""));

        // When
        KeyEvent event = new KeyEvent(panel, KeyEvent.KEY_TYPED, 0, 0, KeyEvent.VK_UNDEFINED, 'A');
        for (java.awt.event.KeyListener listener : panel.getKeyListeners()) {
            listener.keyTyped(event);
        }

        // Then
        assertThat(connector.session.writes).isEmpty();
    }

    /**
     * Coordinates the should enable reconnect for successful public key connection helper behavior for the surrounding workflow.
     */
    @Test
    void shouldEnableReconnectForSuccessfulPublicKeyConnection() throws InterruptedException {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);

        // When
        coordinator.connect(new SshConnectionParameters(
                "host",
                22,
                "user",
                new SshAuthentication.PublicKeyFile(java.nio.file.Path.of("id_rsa"))));
        awaitConnection(connector, coordinator);

        // Then
        assertThat(coordinator.canReconnect()).isTrue();
    }

    /**
     * Coordinates the should not enable reconnect for password connection helper behavior for the surrounding workflow.
     */
    @Test
    void shouldNotEnableReconnectForPasswordConnection() throws InterruptedException {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);

        // When
        coordinator.connect(parameters());
        awaitConnection(connector, coordinator);

        // Then
        assertThat(coordinator.canReconnect()).isFalse();
    }

    /**
     * Coordinates the should report alternate screen status after output changes screen buffer helper behavior for the surrounding workflow.
     */
    @Test
    void shouldReportAlternateScreenStatusAfterOutputChangesScreenBuffer() throws InterruptedException {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);
        List<TerminalSessionStatus> statuses = new java.util.concurrent.CopyOnWriteArrayList<>();
        coordinator.setStatusConsumer(statuses::add);
        coordinator.connect(parameters());
        awaitConnection(connector, coordinator);

        // When
        connector.listener.onEvent(SshShellSessionEvent.output("\u001B[?1049h".getBytes(java.nio.charset.StandardCharsets.UTF_8)));

        // Then
        awaitCondition(() -> statuses.stream()
                                     .anyMatch(TerminalSessionStatus::alternateScreen));
        assertThat(statuses).anyMatch(TerminalSessionStatus::alternateScreen);
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .alternateScreen()).contains(true);
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .alternateScreenProvenance())
                .hasValueSatisfying(provenance -> assertThat(provenance.source()).isEqualTo("terminal-panel"));
    }

    /**
     * Coordinates the should aggregate terminal semantic events from output helper behavior for the surrounding workflow.
     */
    @Test
    void shouldAggregateTerminalSemanticEventsFromOutput() throws InterruptedException {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);
        coordinator.connect(parameters());
        awaitConnection(connector, coordinator);

        // When
        connector.listener.onEvent(SshShellSessionEvent.output((
                "\u001B]7;file://host/srv/app\u0007"
                        + "\u001B]133;C\u0007").getBytes(java.nio.charset.StandardCharsets.UTF_8)));

        // Then
        awaitCondition(() -> coordinator.semanticStateSource()
                                        .snapshot()
                                        .shellState() == SessionShellState.COMMAND_RUNNING);
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .currentDirectory())
                .hasValueSatisfying(currentDirectory -> assertThat(currentDirectory.path()).isEqualTo("/srv/app"));
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .currentDirectory())
                .hasValueSatisfying(currentDirectory -> {
                    assertThat(currentDirectory.expectedHost()).isEqualTo("host");
                    assertThat(currentDirectory.hostMismatch()).isFalse();
                });
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .shellState()).isEqualTo(SessionShellState.COMMAND_RUNNING);
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .connectionHealth()
                              .bytesReceived()).isGreaterThan(0);
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .connectionHealth()
                              .lastReceivedAt()).isPresent();
    }

    /**
     * Coordinates the should aggregate connection steps into semantic snapshot helper behavior for the surrounding workflow.
     */
    @Test
    void shouldAggregateConnectionStepsIntoSemanticSnapshot() throws Exception {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);
        coordinator.connect(parameters());
        awaitConnection(connector, coordinator);

        // When
        connector.listener.onEvent(SshShellSessionEvent.connectionStep("AUTHENTICATED", "SUCCEEDED", ""));
        SwingUtilities.invokeAndWait(() -> {});

        // Then
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .recentConnectionSteps())
                .singleElement()
                .satisfies(step -> {
                    assertThat(step.step()).isEqualTo("AUTHENTICATED");
                    assertThat(step.status()).isEqualTo("SUCCEEDED");
                    assertThat(step.source()).isEqualTo("ssh-session");
                });
    }

    /**
     * Coordinates the should track reconnect requests in connection health helper behavior for the surrounding workflow.
     */
    @Test
    void shouldTrackReconnectRequestsInConnectionHealth() throws Exception {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);
        coordinator.connect(new SshConnectionParameters(
                "host",
                22,
                "user",
                new SshAuthentication.PublicKeyFile(java.nio.file.Path.of("id_rsa"))));
        awaitConnection(connector, coordinator);

        // When
        coordinator.reconnect();
        SwingUtilities.invokeAndWait(() -> {});

        // Then
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .connectionHealth()
                              .reconnectCount()).isEqualTo(1);
    }

    /**
     * Coordinates the should aggregate paste activity into semantic snapshot helper behavior for the surrounding workflow.
     */
    @Test
    void shouldAggregatePasteActivityIntoSemanticSnapshot() throws Exception {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);
        coordinator.connect(parameters());
        awaitConnection(connector, coordinator);

        // When
        SwingUtilities.invokeAndWait(() -> panel.emitPasteText("line\n"));

        // Then
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .recentLocalActivities())
                .singleElement()
                .satisfies(activity -> {
                    assertThat(activity.type()
                                       .name()).isEqualTo("PASTE");
                    assertThat(activity.attributes())
                            .containsEntry("outcome", "REVIEW");
                    assertThat(activity.attributes()
                                       .get("findings")).contains("paste.trailing-newline");
                });
    }

    /**
     * Coordinates the should aggregate terminal focus into semantic snapshot helper behavior for the surrounding workflow.
     */
    @Test
    void shouldAggregateTerminalFocusIntoSemanticSnapshot() {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);

        // When
        for (java.awt.event.FocusListener listener : panel.getFocusListeners()) {
            listener.focusGained(new java.awt.event.FocusEvent(panel, java.awt.event.FocusEvent.FOCUS_GAINED));
        }

        // Then
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .terminalFocused()).contains(true);
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .terminalFocusProvenance())
                .hasValueSatisfying(provenance -> assertThat(provenance.source()).isEqualTo("terminal-panel"));
    }

    /**
     * Coordinates the should record special key mode into semantic snapshot helper behavior for the surrounding workflow.
     */
    @Test
    void shouldRecordSpecialKeyModeIntoSemanticSnapshot() {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);

        // When
        coordinator.recordSpecialKeyMode(panel.specialKeysSentToServer());

        // Then
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .specialKeysSentToServer())
                .contains(panel.specialKeysSentToServer());
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .specialKeyModeProvenance())
                .hasValueSatisfying(provenance -> assertThat(provenance.source()).isEqualTo("terminal-panel"));
    }

    /**
     * Coordinates the should replay input sequence through paste inspection and record activity helper behavior for the surrounding workflow.
     */
    @Test
    void shouldReplayInputSequenceThroughPasteInspectionAndRecordActivity() throws InterruptedException {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);
        coordinator.connect(parameters());
        awaitConnection(connector, coordinator);

        // When
        boolean replayed = coordinator.replayInputSequence("first\r\nsecond");

        // Then
        assertThat(replayed).isTrue();
        awaitWrites(coordinator);
        assertThat(connector.session.writes).containsExactly("first\r\nsecond".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .recentLocalActivities())
                .extracting(activity -> activity.type()
                                                .name())
                .containsExactly("PASTE", "INPUT_SEQUENCE_REPLAY");
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .recentLocalActivities()
                              .get(1)
                              .attributes())
                .containsEntry("characters", "13")
                .containsEntry("lines", "2")
                .doesNotContainValue("first\r\nsecond");
    }

    /**
     * Coordinates the should send sensitive text through redacted path helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource(textBlock = """
            true,  true
            false, false
            """)
    void shouldSendSensitiveTextThroughRedactedPath(boolean connected, boolean expectedEmitted) throws Exception {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);
        if (connected) {
            coordinator.connect(parameters());
            awaitConnection(connector, coordinator);
            SwingUtilities.invokeAndWait(() -> assertThat(coordinator.beginRawCapture()).isTrue());
            assertThat(coordinator.terminalEvidenceAvailable()).isTrue();
        }

        // When
        boolean emitted = coordinator.sendSensitiveText("secret\n".toCharArray());

        // Then
        assertThat(emitted).isEqualTo(expectedEmitted);
        if (connected) {
            awaitWrites(coordinator);
            assertThat(connector.session.writes).containsExactly("secret\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            connector.listener.onEvent(SshShellSessionEvent.output("secret\n".getBytes(StandardCharsets.UTF_8)));
            SwingUtilities.invokeAndWait(() -> assertThat(coordinator.beginRawCapture()).isFalse());
            assertThat(coordinator.rawCommunicationCapture().snapshot()).isEmpty();
            assertThat(coordinator.terminalEvidenceAvailable()).isFalse();
            assertThat(coordinator.semanticStateSource()
                                  .snapshot()
                                  .recentLocalActivities())
                    .singleElement()
                    .satisfies(activity -> {
                        assertThat(activity.type()
                                           .name()).isEqualTo("SENSITIVE_INPUT");
                        assertThat(activity.source()).isEqualTo("sensitive-input");
                        assertThat(activity.attributes())
                                .containsEntry("characters", "7")
                                .containsEntry("lines", "2")
                                .containsEntry("encodedBytes", "7")
                                .doesNotContainValue("secret\n");
                    });
        } else {
            assertThat(coordinator.semanticStateSource()
                                  .snapshot()
                                  .recentLocalActivities()).isEmpty();
        }
    }

    /**
     * Coordinates the should aggregate port forwarding activity after connection helper behavior for the surrounding workflow.
     */
    @Test
    void shouldAggregatePortForwardingActivityAfterConnection() throws InterruptedException {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);
        SshConnectionParameters parameters = new SshConnectionParameters(
                "host",
                22,
                "user",
                new SshAuthentication.Password(new char[0]),
                null,
                null,
                List.of(
                        new SshPortForwardingRule("web", SshPortForwardingKind.LOCAL, true, "127.0.0.1", 8080, "target", 80),
                        new SshPortForwardingRule("db", SshPortForwardingKind.REMOTE, true, "127.0.0.1", 15432, "target", 5432),
                        new SshPortForwardingRule("disabled", SshPortForwardingKind.DYNAMIC, false, "127.0.0.1", 1080, "", 0)));

        // When
        coordinator.connect(parameters);
        awaitConnection(connector, coordinator);

        // Then
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .recentLocalActivities())
                .singleElement()
                .satisfies(activity -> {
                    assertThat(activity.type()
                                       .name()).isEqualTo("PORT_FORWARDING");
                    assertThat(activity.attributes())
                            .containsEntry("enabledRules", "2")
                            .containsEntry("localRules", "1")
                            .containsEntry("remoteRules", "1")
                            .containsEntry("dynamicRules", "0")
                            .containsEntry("failedRules", "0");
                    assertThat(activity.attributes()).doesNotContainValue("target");
                });
    }

    /**
     * Coordinates the should record redacted sftp transfer activity helper behavior for the surrounding workflow.
     */
    @Test
    void shouldRecordRedactedSftpTransferActivity() {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);

        // When
        coordinator.recordSftpTransferActivity(new SftpTransferActivity("DOWNLOAD", "COMPLETED", true, 1024, 2048));

        // Then
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .recentLocalActivities())
                .singleElement()
                .satisfies(activity -> {
                    assertThat(activity.type()
                                       .name()).isEqualTo("SFTP_TRANSFER");
                    assertThat(activity.source()).isEqualTo("sftp-transfer");
                    assertThat(activity.attributes())
                            .containsEntry("direction", "DOWNLOAD")
                            .containsEntry("status", "COMPLETED")
                            .containsEntry("overwrite", "true")
                            .containsEntry("transferredBytes", "1024")
                            .containsEntry("totalBytes", "2048");
                    assertThat(activity.attributes()).doesNotContainValue("/srv/secret.txt");
                });
    }

    /**
     * Coordinates the should record policy decisions for clipboard and hyperlink events helper behavior for the surrounding workflow.
     */
    @Test
    void shouldAssociateOnlyTheNextPairedMarkersWithTheSubmittedCommand() throws Exception {
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(20, 4), 10));
        try (TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector)) {
            coordinator.connect(parameters());
            awaitConnection(connector, coordinator);
            connector.listener.onEvent(SshShellSessionEvent.output(
                    "\u001B]133;D;2\u0007\u001B]133;A\u0007\u001B]133;B\u0007".getBytes(StandardCharsets.UTF_8)));
            awaitCondition(() -> coordinator.semanticStateSource().snapshot().shellState() == SessionShellState.PROMPT_IDLE);

            var receipts = new SessionReceiptFixture();
            var owner = AppMcpAuthorityFixture.client("agent-a");
            var receipt = receipts.issue("operation-1", "session-1", owner, () -> true, () -> true);
            coordinator.setCompletedCommandLookup(receipts::completed);
            assertThat(coordinator.submitMcpCommand("true", "operation-1", () -> true, receipt)).isTrue();
            assertThat(coordinator.awaitInputWritten(Duration.ofSeconds(2))).isTrue();
            assertThat(receipts.completed("operation-1")).isFalse();
            connector.listener.onEvent(SshShellSessionEvent.output(
                    "\u001B]133;C\u0007done\r\n\u001B]133;D;7\u0007".getBytes(StandardCharsets.UTF_8)));
            awaitCondition(() -> receipts.completed("operation-1"));
            assertThat(receipts.await("session-1", "operation-1", owner, 0).exitStatus()).isEqualTo(7);
            assertThat(receipts.completed("operation-2")).isFalse();
            connector.listener.onEvent(SshShellSessionEvent.output(
                    "\u001B]133;B\u0007human\r\n\u001B]133;C\u0007different\r\n\u001B]133;D;9\u0007"
                            .getBytes(StandardCharsets.UTF_8)));
            awaitCondition(() -> coordinator.commandRanges().size() == 2);
            SwingUtilities.invokeAndWait(() -> assertThat(coordinator.commandOutputAnchor("operation-1"))
                    .containsSame(coordinator.commandRanges().getFirst()));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"allowed", "denied", "lost"})
    void reviewedMcpCommandChecksEditedTextAndAuthority(String scenario) throws Exception {
        var connector = new FakeConnector();
        var panel = new TerminalPanel(new TerminalScreen(new TerminalSize(20, 4), 10));
        try (var coordinator = new TerminalSessionCoordinator(panel, connector)) {
            coordinator.connect(parameters());
            awaitConnection(connector, coordinator);
            var current = new AtomicBoolean(true);
            SwingUtilities.invokeAndWait(() -> {
                panel.acceptOutput("\u001B[?2004h".getBytes(StandardCharsets.UTF_8));
                panel.setPastePolicyEvaluator(_ -> cz.auderis.audatty.terminal.swing.TerminalPastePolicyDecision.review("test", List.of()));
                panel.setEditablePasteReviewer(request -> {
                    if (scenario.equals("lost")) current.set(false);
                    String edited = scenario.equals("denied") ? "bad\ncommand" : "ok";
                    return java.util.Optional.of(new cz.auderis.audatty.terminal.swing.TerminalPasteReviewRequest.Draft(PasteInspectionAction.PASTE_AS_IS, edited));
                });
            });
            var receipts = new SessionReceiptFixture();
            var receipt = receipts.issue("operation-1", "session-1", client("agent-a"), current::get, () -> true);
            coordinator.setCompletedCommandLookup(receipts::completed);
            assertThat(coordinator.submitMcpCommand("original", "operation-1", current::get, receipt))
                    .isEqualTo(scenario.equals("allowed"));
            if (scenario.equals("allowed")) {
                assertThat(coordinator.awaitInputWritten(Duration.ofSeconds(2))).isTrue();
                assertThat(connector.session.writes).containsExactly("\u001B[200~ok\u001B[201~\r".getBytes(StandardCharsets.UTF_8));
            } else {
                assertThat(connector.session.writes).isEmpty();
            }
        }
    }

    @Test
    void shouldRecheckMcpPasteAuthorityAfterReview() throws Exception {
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(20, 4), 10));
        try (TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector)) {
            coordinator.connect(parameters());
            awaitConnection(connector, coordinator);
            var current = new java.util.concurrent.atomic.AtomicBoolean(true);
            var reviewed = new java.util.concurrent.atomic.AtomicBoolean();
            SwingUtilities.invokeAndWait(() -> {
                panel.setPastePolicyEvaluator(_ -> new cz.auderis.audatty.terminal.swing.TerminalPastePolicyDecision(
                        cz.auderis.audatty.terminal.swing.TerminalPastePolicyOutcome.REVIEW, "test", java.util.List.of()));
                panel.setEditablePasteReviewer(request -> {
                    reviewed.set(true);
                    current.set(false);
                    return java.util.Optional.of(new cz.auderis.audatty.terminal.swing.TerminalPasteReviewRequest.Draft(cz.auderis.audatty.terminal.core.paste.PasteInspectionAction.PASTE_AS_IS, request.text()));
                });
            });
            assertThat(coordinator.sendMcpPaste("line 1\nline 2", current::get)).isFalse();
            assertThat(reviewed.get()).isTrue();
            assertThat(connector.session.writes).isEmpty();
        }
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = { false, true })
    void shouldKeepInputBoundUntilExplicitRetarget(boolean editor) throws Exception {
        FakeConnector first = new FakeConnector();
        FakeConnector second = new FakeConnector();
        TerminalPanel firstPanel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalPanel secondPanel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        try (TerminalSessionCoordinator a = new TerminalSessionCoordinator(firstPanel, first);
             TerminalSessionCoordinator b = new TerminalSessionCoordinator(secondPanel, second)) {
            a.connect(parameters());
            b.connect(parameters());
            awaitConnection(first, a);
            awaitConnection(second, b);
            InputTargetFixture.submitAcrossRetarget(firstPanel, a, secondPanel, b,
                    c -> submitDialogInput(c, editor, "before"), c -> submitDialogInput(c, editor, "after"));

            assertThat(a.awaitInputWritten(Duration.ofSeconds(2))).isTrue();
            assertThat(b.awaitInputWritten(Duration.ofSeconds(2))).isTrue();
            assertThat(first.session.writes).containsExactly((editor ? "before\r" : "before").getBytes(StandardCharsets.UTF_8));
            assertThat(second.session.writes).containsExactly((editor ? "after\r" : "after").getBytes(StandardCharsets.UTF_8));
        }
    }

    private static void submitDialogInput(TerminalSessionCoordinator coordinator, boolean editor, String text) {
        if (editor) {
            coordinator.submitEditorText(text, true);
        } else {
            coordinator.replayInputSequence(text);
        }
    }

    @Test
    void shouldLimitClipboardApprovalToOnePendingRequestAndKeepRendering() throws Exception {
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        try (TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector)) {
            AtomicInteger prompts = new AtomicInteger();
            coordinator.setClipboardRequestHandler((request, isCurrent) -> {
                prompts.incrementAndGet();
                return false;
            });
            coordinator.connect(parameters());
            awaitConnection(connector, coordinator);

            String request = "\u001B]52;c;eA==\u0007";
            connector.listener.onEvent(SshShellSessionEvent.output(
                    (request.repeat(30) + "ready").getBytes(java.nio.charset.StandardCharsets.UTF_8)));
            awaitCondition(() -> prompts.get() == 1);
            SwingUtilities.invokeAndWait(() -> assertThat(panel.visibleText()).contains("ready"));
            assertThat(prompts.get()).isEqualTo(1);

            connector.listener.onEvent(SshShellSessionEvent.output(request.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
            awaitCondition(() -> prompts.get() == 2);
        }
    }

    @Test
    void shouldRecordPolicyDecisionsForClipboardAndHyperlinkEvents() throws InterruptedException {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);
        coordinator.recordIdentity(new SessionIdentity(
                "session-1",
                "profile-1",
                "prod",
                "host",
                22,
                "user"));
        coordinator.connect(parameters());
        awaitConnection(connector, coordinator);

        // When
        connector.listener.onEvent(SshShellSessionEvent.output((
                "\u001B]52;c;c2VjcmV0\u0007"
                        + "\u001B]8;id=issue;https://example.test\u001B\\link\u001B]8;;\u001B\\").getBytes(java.nio.charset.StandardCharsets.UTF_8)));

        // Then
        awaitCondition(() -> coordinator.semanticStateSource()
                                        .snapshot()
                                        .recentLocalActivities()
                                        .size() >= 4);
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .recentLocalActivities())
                .extracting(activity -> activity.type()
                                                .name())
                .containsExactly("POLICY_DECISION", "POLICY_DECISION", "POLICY_DECISION", "POLICY_DECISION");
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .recentLocalActivities()
                              .getFirst()
                              .attributes())
                .containsEntry("feature", "clipboard")
                .containsEntry("outcome", "ALLOW")
                .containsEntry("sessionId", "session-1")
                .containsEntry("savedServerId", "profile-1")
                .containsEntry("connectionState", "CONNECTED")
                .containsEntry("shellState", "UNKNOWN")
                .containsEntry("encodedBytes", "8")
                .doesNotContainValue("c2VjcmV0");
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .recentLocalActivities()
                .get(3)
                              .attributes())
                .containsEntry("feature", "clipboard")
                .containsEntry("outcome", "DENY")
                .containsEntry("characters", "6")
                .doesNotContainValue("secret")
                .doesNotContainValue("c2VjcmV0");
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .recentLocalActivities()
                              .get(1)
                              .attributes())
                .containsEntry("feature", "hyperlink")
                .containsEntry("outcome", "IGNORE")
                .containsEntry("active", "true")
                .doesNotContainValue("https://example.test");
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .recentTerminalEvents()
                              .getFirst()
                              .attributes())
                .doesNotContainValue("c2VjcmV0")
                .doesNotContainValue("secret");
    }

    /**
     * Coordinates the should record redacted hyperlink activation activity helper behavior for the surrounding workflow.
     */
    @Test
    void shouldRecordRedactedHyperlinkActivationActivity() {
        // Given
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, new FakeConnector());

        // When
        coordinator.recordHyperlinkActivation(
                "ALLOW",
                "hyperlink.opened",
                new TerminalHyperlinkActivation("https://example.test/secret", "ticket", 2, 1));

        // Then
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .recentLocalActivities())
                .singleElement()
                .satisfies(activity -> {
                    assertThat(activity.type()).isEqualTo(cz.auderis.audatty.app.semantic.SessionLocalActivityType.POLICY_DECISION);
                    assertThat(activity.source()).isEqualTo("hyperlink-activation");
                    assertThat(activity.attributes()).containsEntry("scheme", "https");
                    assertThat(activity.attributes()).containsEntry("outcome", "ALLOW");
                    assertThat(activity.attributes()).doesNotContainValue("https://example.test/secret");
                });
    }

    static java.util.stream.Stream<org.junit.jupiter.params.provider.Arguments> reconnectableParameterCases() {
        SshPortForwardingRule rule = new SshPortForwardingRule("web", SshPortForwardingKind.LOCAL, true, "127.0.0.1", 8080, "target", 80);
        cz.auderis.audatty.ssh.SshAntiIdlePolicy antiIdle = new cz.auderis.audatty.ssh.SshAntiIdlePolicy(
                true,
                java.time.Duration.ofSeconds(60),
                " ");
        cz.auderis.audatty.ssh.SshKeepalivePolicy keepalive = new cz.auderis.audatty.ssh.SshKeepalivePolicy(true, java.time.Duration.ofSeconds(30));
        return java.util.stream.Stream.of(
                org.junit.jupiter.params.provider.Arguments.of(
                        new SshAuthentication.PublicKeyFile(java.nio.file.Path.of("id_rsa")), antiIdle, keepalive, List.of(rule), true),
                org.junit.jupiter.params.provider.Arguments.of(
                        new SshAuthentication.Password(new char[] { 'x' }), antiIdle, keepalive, List.of(rule), false));
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.MethodSource("reconnectableParameterCases")
    void shouldKeepSessionPoliciesInReconnectableParameters(
            SshAuthentication authentication,
            cz.auderis.audatty.ssh.SshAntiIdlePolicy antiIdle,
            cz.auderis.audatty.ssh.SshKeepalivePolicy keepalive,
            List<SshPortForwardingRule> rules,
            boolean expectedReconnectable
    ) {
        // Given
        SshConnectionParameters parameters = new SshConnectionParameters("host", 22, "user", authentication, antiIdle, keepalive, rules);

        // When
        SshConnectionParameters reconnectable = TerminalSessionCoordinator.reconnectableParameters(parameters);

        // Then
        if (expectedReconnectable) {
            assertThat(reconnectable).isEqualTo(parameters);
        } else {
            assertThat(reconnectable).isNull();
        }
    }

    @Test
    void reviewedRouteNeverFallsBackToAnImplicitDirectReconnect() {
        var key = new SshAuthentication.PublicKeyFile(java.nio.file.Path.of("fixture-key"));
        var hop = new cz.auderis.audatty.ssh.SshReviewedRoute.Hop("host", 22, "user", "SHA256:" + "A".repeat(43), key);
        var route = new cz.auderis.audatty.ssh.SshReviewedRoute("fixture", List.of(), hop, () -> true);
        var parameters = new SshConnectionParameters("host", 22, "user", key).withReviewedRoute(route);

        assertThat(TerminalSessionCoordinator.reconnectableParameters(parameters)).isNull();
    }

    @Test
    void shouldSendTerminalRepliesWithoutMarkingCommandEditing() throws InterruptedException {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);
        coordinator.connect(parameters());
        awaitConnection(connector, coordinator);
        panel.acceptOutput("\u001B]133;A\u0007\u001B]133;B\u0007".getBytes(java.nio.charset.StandardCharsets.UTF_8));

        // When
        panel.acceptOutput("\u001B[6n".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        awaitWrites(coordinator);

        // Then
        assertThat(connector.session.writes).containsExactly("\u001B[1;1R".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .shellState()).isEqualTo(SessionShellState.PROMPT_IDLE);
    }

    @Test
    void shouldWriteInputOffTheCallingThreadInOrder() throws InterruptedException {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);
        coordinator.connect(parameters());
        awaitConnection(connector, coordinator);

        // When
        for (char character : "abc".toCharArray()) {
            coordinator.sendMcpText(Character.toString(character), () -> true);
        }
        awaitWrites(coordinator);

        // Then
        assertThat(connector.session.writes).containsExactly(new byte[] { 'a' }, new byte[] { 'b' }, new byte[] { 'c' });
        assertThat(connector.session.writerThreads)
                .allSatisfy(name -> assertThat(name).startsWith("audatty-ssh-writer-"));
    }

    @Test
    void shouldCloseSessionAndRejectFurtherConnectsWhenClosed() throws InterruptedException {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);
        coordinator.connect(parameters());
        awaitConnection(connector, coordinator);
        FakeSession firstSession = connector.session;

        // When
        coordinator.close();
        awaitCondition(() -> firstSession.closed);
        coordinator.connect(parameters());

        // Then
        assertThat(coordinator.isClosed()).isTrue();
        assertThat(firstSession.closed).isTrue();
        assertThat(connector.connectCount).isEqualTo(1);
        assertThat(coordinator.sendMcpText("x", () -> true)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldHonorForwardingWarningPreferenceWithoutFailingConnection(boolean showWarning) throws InterruptedException {
        // Given
        FakeConnector connector = new FakeConnector();
        var failure = SshShellSessionEvent.portForwardingFailed("broken", new java.net.BindException("in use"));
        var failureAttributes = new java.util.HashMap<>(failure.attributes());
        failureAttributes.put("showWarning", Boolean.toString(showWarning));
        connector.forwardingFailure = new SshShellSessionEvent(failure.type(), failure.bytes(), failure.message(), failureAttributes);
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);
        List<UserDiagnostic> diagnostics = java.util.Collections.synchronizedList(new ArrayList<>());
        coordinator.setDiagnosticConsumer(diagnostics::add);
        SshConnectionParameters parameters = new SshConnectionParameters(
                "host",
                22,
                "user",
                new SshAuthentication.Password(new char[0]),
                null,
                null,
                List.of(
                        new SshPortForwardingRule("web", SshPortForwardingKind.LOCAL, true, "127.0.0.1", 8080, "target", 80),
                        new SshPortForwardingRule("broken", SshPortForwardingKind.LOCAL, true, "127.0.0.1", 8081, "target", 81)));

        // When
        coordinator.connect(parameters);
        awaitConnection(connector, coordinator);
        if (showWarning) awaitCondition(() -> !diagnostics.isEmpty());

        // Then
        assertThat(coordinator.canDisconnect()).isTrue();
        assertThat(diagnostics).hasSize(showWarning ? 1 : 0);
        if (showWarning) {
            var diagnostic = diagnostics.getFirst();
            assertThat(diagnostic.title()).isEqualTo("Port Forwarding Failure");
            assertThat(diagnostic.message()).contains("broken", "listen port").doesNotContain("target", "in use");
        }
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .recentLocalActivities())
                .filteredOn(activity -> activity.type()
                                                .name()
                                                .equals("PORT_FORWARDING"))
                .singleElement()
                .satisfies(activity -> assertThat(activity.attributes()).containsEntry("failedRules", "1"));
    }

    /**
     * Provides fake connector behavior for desktop application code.
     */
    private static final class FakeConnector implements SshShellSessionConnector {
        private final CountDownLatch connected = new CountDownLatch(1);
        private FakeSession session;
        private TerminalSize initialSize;
        private SshShellSessionListener listener;
        private SshShellSessionEvent forwardingFailure;
        private volatile int connectCount;

        @Override
        public SshShellSession connect(
                SshConnectionParameters parameters,
                TerminalSize initialSize,
                SshShellSessionListener listener
        ) {
            this.initialSize = initialSize;
            this.listener = listener;
            connectCount++;
            session = new FakeSession();
            if (forwardingFailure != null) {
                listener.onEvent(forwardingFailure);
            }
            listener.onEvent(SshShellSessionEvent.state(SshConnectionState.CONNECTED));
            connected.countDown();
            return session;
        }
    }

    /**
     * Provides fake session behavior for desktop application code.
     */
    private static class FakeSession implements SshShellSession {
        private final List<byte[]> writes = java.util.Collections.synchronizedList(new ArrayList<>());
        private final List<String> writerThreads = java.util.Collections.synchronizedList(new ArrayList<>());
        private volatile boolean closed;

        /**
         * {@inheritDoc}
         */
        @Override
        public SshConnectionState state() {
            return SshConnectionState.CONNECTED;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public void write(byte[] bytes) throws IOException {
            writes.add(bytes.clone());
            writerThreads.add(Thread.currentThread()
                                    .getName());
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public void resize(TerminalSize size) {
        }

        @Override
        public void close() {
            closed = true;
        }
    }
}
