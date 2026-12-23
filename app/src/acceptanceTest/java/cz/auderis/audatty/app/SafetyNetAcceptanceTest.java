package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.guard.SafetyNetWatch;
import cz.auderis.audatty.ssh.SshConnectionBinding;
import cz.auderis.audatty.ssh.SshConnectionPurpose;
import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.ssh.guard.GuardState;
import cz.auderis.audatty.ssh.hostkey.HostKeyVerificationResult;
import cz.auderis.audatty.ssh.hostkey.HostKeyVerificationStatus;
import cz.auderis.audatty.ssh.hostkey.HostKeyIdentity;
import cz.auderis.audatty.terminal.core.TerminalSize;
import java.awt.Component;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.KeyPairGenerator;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class SafetyNetAcceptanceTest {
    private static final GuardState ARMED = new GuardState.Armed(Duration.ofMinutes(10));
    private static final String OPERATION = "Lockout safety net";

    @TempDir Path home;

    /** Each run states the server answers, the buttons and the reason whose recovery the window and the log share. */
    private enum Run {
        KEPT(null, "The change stays. Set port 2222 in the profile.", "Keep Change", ARMED, new GuardState.Kept()),
        LOGIN_FAILED("GUARD_LOGIN_FAILED", "The new login did not succeed.", null, (GuardState) null),
        NOT_FOUND("GUARD_NOT_FOUND", "This server has no such safety net.", null, new GuardState.NotFound()),
        ALREADY_ACTIVE("GUARD_ALREADY_ACTIVE", "Another safety net runs on this server.", null,
                new GuardState.Refused(GuardState.Reason.GUARD_ALREADY_ACTIVE)),
        UNSUPPORTED("GUARD_UNSUPPORTED", "This server cannot run the safety net.", null,
                new GuardState.Refused(GuardState.Reason.GUARD_UNSUPPORTED)),
        BASELINE_INVALID("GUARD_BASELINE_INVALID", "The current configuration already fails its check", null,
                new GuardState.Refused(GuardState.Reason.GUARD_BASELINE_INVALID)),
        TOO_LATE("GUARD_TOO_LATE", "The restore began before the confirmation.", "Keep Change", ARMED,
                new GuardState.Restored()),
        RESTORE_FAILED("GUARD_RESTORE_FAILED", "The server could not load the saved state.", "Restore Now", ARMED,
                new GuardState.Failed()),
        INTERRUPTED("GUARD_INTERRUPTED", "The server restarted", "Test Login", ARMED, new GuardState.Interrupted());

        private final String reason;
        private final String shown;
        private final String button;
        private final List<GuardState> answers;

        Run(String reason, String shown, String button, GuardState... answers) {
            this.reason = reason;
            this.shown = shown;
            this.button = button;
            this.answers = Arrays.asList(answers);
        }
    }

    @ParameterizedTest
    @EnumSource(Run.class)
    void shouldShowAndLogTheSameRecovery(Run run) throws Exception {
        var answers = new ArrayDeque<Optional<GuardState>>();
        run.answers.forEach(answer -> answers.add(Optional.ofNullable(answer)));
        var owner = edt(() -> new JFrame("Owner"));
        try (var log = new CapturedLog()) {
            var watch = edt(() -> new SafetyNetWatch(LoggerFactory.getLogger(SafetyNetWatch.class), System::nanoTime,
                    subject(), owner, check -> Optional.<Callable<GuardState>>of(() -> {
                        var answer = answers.removeFirst();
                        if (answer.isEmpty()) throw new IOException("refused");
                        return answer.orElseThrow();
                    }), () -> {}));
            edt(() -> watch.start(Duration.ZERO));
            var window = window(owner);
            if (run.button != null) {
                await(() -> buttons(window).anyMatch(b -> run.button.equals(b.getText()) && b.isEnabled()));
                click(window, run.button);
            }

            await(() -> detail(window).startsWith(run.shown));
            assertThat(log.failures(OPERATION)).isEqualTo(run.reason == null ? List.of()
                    : List.of(OPERATION + " failed reason=" + run.reason + ". " + edt(() -> detail(window))));
            assertThat(answers).isEmpty();
            edt(watch::dispose);
        } finally {
            edt(owner::dispose);
        }
    }

    @Test
    void shouldStopALoginWithoutReportingAFailure() throws Exception {
        var started = new CountDownLatch(1);
        var interrupted = new CountDownLatch(1);
        var owner = edt(() -> new JFrame("Owner"));
        try (var log = new CapturedLog()) {
            var watch = edt(() -> new SafetyNetWatch(LoggerFactory.getLogger(SafetyNetWatch.class), System::nanoTime,
                    subject(), owner, check -> Optional.<Callable<GuardState>>of(() -> {
                        started.countDown();
                        try {
                            new CountDownLatch(1).await();
                        } catch (InterruptedException cancelled) {
                            interrupted.countDown();
                        }
                        throw new InterruptedIOException();
                    }), () -> {}));
            edt(() -> watch.start(Duration.ZERO));
            var window = window(owner);
            assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();

            click(window, "Cancel Login");

            assertThat(interrupted.await(5, TimeUnit.SECONDS)).isTrue();
            await(() -> detail(window).startsWith("Change nothing yet."));
            assertThat(log.failures(OPERATION)).isEmpty();
            assertThat(edt(watch::badge)).isEqualTo("Safety net: not confirmed");
            edt(watch::dispose);
        } finally {
            edt(owner::dispose);
        }
    }

    @ParameterizedTest(name = "over a route: {0}")
    @ValueSource(booleans = {false, true})
    void shouldSendTheReviewedCommandAndWarnBeforeTheSessionCloses(boolean routed) throws Exception {
        var bastionKey = "SHA256:" + "b".repeat(43);
        var sent = new ByteArrayOutputStream();
        var publicKey = KeyPairGenerator.getInstance("Ed25519").generateKeyPair().getPublic();
        try (var log = new CapturedLog(); var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> {
            var host = parameters.host();
            var binding = new SshConnectionBinding(UUID.randomUUID(), SshConnectionPurpose.SHELL, host, parameters.port(),
                    parameters.username(), InetSocketAddress.createUnresolved(host, parameters.port()),
                    HostKeyVerificationResult.accepted(HostKeyIdentity.fromPublicKey(host, parameters.port(), publicKey),
                            HostKeyVerificationStatus.KNOWN_MATCH));
            if (routed) {
                binding = new SshConnectionBinding(binding.attemptId(), binding.purpose(), host, parameters.port(),
                        parameters.username(), binding.directPeer(), binding.hostKey(),
                        List.of(new SshConnectionBinding.Hop("bastion.example.test", 2022, "jump", bastionKey),
                                binding.verifiedPath().getFirst()), "lab");
            }
            var verified = binding;
            return new SshShellSession() {
                @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
                @Override public Optional<SshConnectionBinding> connectionBinding() { return Optional.of(verified); }
                @Override public void write(byte[] bytes) { sent.writeBytes(bytes); }
                @Override public void resize(TerminalSize size) {}
                @Override public void close() {}
            };
        })) {
            app.useFixturePublicKey("gateway");
            app.open("gateway");
            await(() -> menuItem(app.frame, "Lockout Safety Net…").isEnabled());
            SwingUtilities.invokeLater(() -> menuItem(app.frame, "Lockout Safety Net…").doClick(0));

            var setup = app.dialog("Lockout Safety Net");
            assertThat(edt(() -> labelText(setup)))
                    .contains("Server: operator@gateway.example.test:22" + (routed ? " over lab" : ""));
            app.answer(setup, "Review…");
            await(() -> offering(app, "Send to Terminal") != null);
            var review = edt(() -> offering(app, "Send to Terminal"));
            var command = edt(() -> children(review).filter(JTextArea.class::isInstance).map(JTextArea.class::cast)
                    .findFirst().orElseThrow().getText());
            assertThat(command).startsWith("sudo sh -c '").endsWith(" ssh 600 'operator'");
            assertThat(edt(() -> labelText(review))).contains("write down: sudo sh /var/lib/audatty-guard/");
            app.answer(review, "Send to Terminal");

            // The production paste policy may ask before it sends the text.
            await(() -> sent.size() > 0 || confirmation(app) != null);
            var confirmation = edt(() -> confirmation(app));
            if (confirmation != null) app.answer(confirmation, confirmationButton(confirmation));
            await(() -> sent.size() > 0);
            assertThat(edt(() -> sent.toString(StandardCharsets.UTF_8).replace("\r", "\n")))
                    .contains(command.lines().findFirst().orElseThrow()).contains(" ssh 600 'operator'");

            await(() -> offering(app, "Keep Change") != null);
            var monitor = edt(() -> offering(app, "Keep Change"));
            var session = edt(() -> app.sessions().findFirst().orElseThrow());
            if (routed) {
                // A route review takes the keyboard, so no login starts before the operator asks for it.
                assertThat(edt(() -> detail(monitor))).startsWith("Select Test Login once the command has run");
                assertThat(log.failures(OPERATION)).isEmpty();
                click(monitor, "Test Login");
                var route = app.dialog("SSH route");
                assertThat(edt(() -> children(route).filter(JTextField.class::isInstance)
                        .map(part -> ((JTextField) part).getText()).toList()))
                        .contains("lab", "bastion.example.test", "2022", "jump", bastionKey);
                app.answer(route, "Cancel");
                await(() -> !route.isShowing());
                assertThat(log.failures(OPERATION)).isEmpty();
            } else {
                // The first login runs by itself, and no server answers to this host name.
                await(() -> detail(monitor).startsWith("The new login did not succeed."));
                assertThat(log.failures(OPERATION)).hasSize(1).first().asString()
                        .isEqualTo(OPERATION + " failed reason=GUARD_LOGIN_FAILED. " + edt(() -> detail(monitor)));
            }
            assertThat(edt(() -> children(session.view()).anyMatch(part -> part instanceof javax.swing.JLabel label
                    && "Safety net: not confirmed".equals(label.getText())))).isTrue();

            SwingUtilities.invokeLater(() -> menuItem(app.frame, "Close " + session.displayLabel()).doClick(0));
            var close = app.dialog("Close Session");
            assertThat(edt(() -> labelText(close))).contains("lockout safety net is still counting down");
            app.answer(close, "Close Session");
            await(() -> app.sessions().findAny().isEmpty());
        }
    }

    private static SafetyNetWatch.Subject subject() {
        return new SafetyNetWatch.Subject("0".repeat(32), "ssh", "ops@server.example.test:22",
                "sudo sh /var/lib/audatty-guard/" + "0".repeat(32) + "/restore.sh", OptionalInt.of(2222), true);
    }

    private static JDialog window(JFrame owner) throws InterruptedException {
        await(() -> owner.getOwnedWindows().length > 0);
        return edt(() -> (JDialog) owner.getOwnedWindows()[0]);
    }

    private static String detail(Component window) {
        return children(window).filter(JTextArea.class::isInstance).map(JTextArea.class::cast)
                .filter(area -> "Safety net message".equals(area.getAccessibleContext().getAccessibleName()))
                .findFirst().orElseThrow().getText();
    }

    private static void click(JDialog dialog, String button) {
        SwingUtilities.invokeLater(() -> buttons(dialog).filter(b -> button.equals(b.getText()))
                .findFirst().orElseThrow().doClick(0));
    }

    private static JDialog offering(GuiWorkspaceFixture app, String button) {
        return Arrays.stream(app.frame.getOwnedWindows()).filter(JDialog.class::isInstance).map(JDialog.class::cast)
                .filter(dialog -> dialog.isShowing() && buttons(dialog).anyMatch(item -> button.equals(item.getText())))
                .findFirst().orElse(null);
    }

    private static JDialog confirmation(GuiWorkspaceFixture app) {
        return Arrays.stream(app.frame.getOwnedWindows()).filter(JDialog.class::isInstance).map(JDialog.class::cast)
                .filter(dialog -> dialog.isShowing() && dialog.getTitle() != null && dialog.getTitle().contains("Paste"))
                .findFirst().orElse(null);
    }

    private static String confirmationButton(JDialog dialog) {
        var names = buttons(dialog).map(button -> button.getText()).toList();
        return names.stream().filter(name -> name != null && (name.startsWith("Paste") || name.startsWith("Send")))
                .findFirst().orElseThrow(() -> new AssertionError("Unexpected paste buttons " + names));
    }
}
