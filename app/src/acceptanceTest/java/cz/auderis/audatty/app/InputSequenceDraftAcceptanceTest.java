package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.session.InputTargetControl;

import cz.auderis.audatty.app.diagnostics.PlatformNotice;
import cz.auderis.audatty.app.gui.editor.ServerSnippets;
import cz.auderis.audatty.app.gui.editor.SnippetEditor;

import cz.auderis.audatty.settings.PlatformChoice;
import cz.auderis.audatty.settings.ScopedInputSequences;
import cz.auderis.audatty.settings.ShellTimeoutSettings;
import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import javax.swing.JDialog;
import javax.swing.JList;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class InputSequenceDraftAcceptanceTest {
    @TempDir Path home;
    private Map<String, String> platformValues = Map.of();
    private final InputSequenceDialog.VariableSource variables = session -> new ServerSnippets.Context(
            ShellTimeoutSettings.defaults(), Map.of(), dotenv -> platformValues,
            new PlatformNotice(PlatformChoice.Status.RESOLVED, "Platform: Debian 12 · tag web", null, null));

    @ParameterizedTest
    @ValueSource(strings = {"Cancel", "Send", "Send + Enter"})
    void shouldReviewDraftWithoutSaving(String decision) throws Exception {
        var writes = new ConcurrentLinkedQueue<String>();
        try (var app = fixture(writes)) {
            app.open("gateway");
            await(() -> app.sessions().anyMatch(node -> node.status().connectionState() == SshConnectionState.CONNECTED));
            var originalSettings = Files.readAllBytes(app.settingsFile);
            var dialog = edt(() -> open(app, InputSequenceDraftAcceptanceTest::defaultCatalog));
            assertThat(edt(() -> children(dialog).anyMatch(SnippetEditor.class::isInstance))).isTrue();
            boolean enter = decision.equals("Send + Enter");
            edt(() -> {
                text(dialog).setText("draft fixture");
                if (enter) app.sessions().findFirst().orElseThrow().terminalPanel().screen().setBracketedPaste(true);
                button(dialog, enter ? "Send + Enter" : "Send");
            });
            SwingUtilities.invokeLater(() -> button(dialog, enter ? "Send + Enter" : "Send").doClick(0));
            await(() -> review(dialog) != null);
            var review = edt(() -> review(dialog));
            assertThat(edt(() -> text(review).getText())).contains("draft fixture", "gateway.example.test");
            app.answer(review, decision);
            await(() -> review(dialog) == null);
            assertThat(Files.readAllBytes(app.settingsFile)).isEqualTo(originalSettings);
            if (decision.equals("Cancel")) {
                assertThat(writes).isEmpty();
            } else {
                String sent = enter ? "\u001b[200~draft fixture\u001b[201~\r" : "draft fixture";
                await(() -> !writes.isEmpty());
                assertThat(writes).containsExactly(sent);
            }
        }
    }

    @Test
    void shouldPreserveEditsWhenSwitchingRows() throws Exception {
        try (var app = fixture(new ConcurrentLinkedQueue<>())) {
            app.open("gateway");
            await(() -> app.sessions().anyMatch(node -> node.status().connectionState() == SshConnectionState.CONNECTED));
            var dialog = edt(() -> open(app, InputSequenceDraftAcceptanceTest::defaultCatalog));
            edt(() -> {
                var rows = children(dialog).filter(JList.class::isInstance).map(JList.class::cast).findFirst().orElseThrow();
                text(dialog).setText("draft fixture");
                rows.setSelectedIndex(1);
                assertThat(text(dialog).getText()).isEqualTo("second fixture");
                rows.setSelectedIndex(0);
                assertThat(text(dialog).getText()).isEqualTo("draft fixture");
            });
        }
    }

    private enum ReplayInterruption { PARAMETER_CANCEL, EXPANDED_CANCEL, RECONNECTED, REPLACED_SEQUENCE }

    @ParameterizedTest
    @EnumSource(ReplayInterruption.class)
    void shouldKeepTheDraftAndSkipWritesWhenReplayCannotProceed(ReplayInterruption interruption) throws Exception {
        var writes = new ConcurrentLinkedQueue<String>();
        var attempts = new AtomicInteger();
        try (var app = fixture(writes, attempts)) {
            app.useFixturePublicKey("gateway");
            app.open("gateway");
            await(() -> app.sessions().anyMatch(node -> node.status().connectionState() == SshConnectionState.CONNECTED));
            var session = edt(() -> app.sessions().findFirst().orElseThrow());
            var originalSettings = Files.readAllBytes(app.settingsFile);
            var catalog = new java.util.concurrent.atomic.AtomicReference<>(defaultCatalog());
            var dialog = edt(() -> open(app, catalog::get));
            String draft = "printf %s ${word:subject}";
            edt(() -> text(dialog).setText(draft));
            SwingUtilities.invokeLater(() -> button(dialog, "Send + Enter").doClick(0));
            await(() -> showingDialog(dialog, "Procedure Parameter") != null);
            var parameter = edt(() -> showingDialog(dialog, "Procedure Parameter"));
            if (interruption == ReplayInterruption.PARAMETER_CANCEL) {
                app.answer(parameter, "Cancel");
            } else {
                edt(() -> children(parameter).filter(JTextField.class::isInstance).map(JTextField.class::cast)
                        .findFirst().orElseThrow().setText("fixture"));
                app.answer(parameter, "OK");
                await(() -> review(dialog) != null);
                var review = edt(() -> review(dialog));
                assertThat(edt(() -> text(review).getText())).contains("printf %s fixture", "gateway.example.test");
                if (interruption == ReplayInterruption.RECONNECTED) {
                    edt(() -> app.factory.reconnectSession(session, () -> true));
                    await(() -> attempts.get() == 2 && session.status().connectionState() == SshConnectionState.CONNECTED);
                }
                if (interruption == ReplayInterruption.REPLACED_SEQUENCE) {
                    catalog.set(List.of(choice("new", "First", "another winning definition")));
                }
                app.answer(review, interruption == ReplayInterruption.EXPANDED_CANCEL ? "Cancel" : "Send + Enter");
                await(() -> !review.isShowing());
            }
            await(() -> !parameter.isShowing());
            assertThat(edt(() -> text(dialog).getText())).isEqualTo(
                    interruption == ReplayInterruption.REPLACED_SEQUENCE ? "another winning definition" : draft);
            assertThat(Files.readAllBytes(app.settingsFile)).isEqualTo(originalSettings);
            assertThat(writes).isEmpty();
        }
    }

    @Test
    void shouldExpandVariablesBeforeReview() throws Exception {
        platformValues = Map.of("platform_ssh_unit", "ssh");
        var writes = new ConcurrentLinkedQueue<String>();
        try (var app = fixture(writes)) {
            app.open("gateway");
            await(() -> app.sessions().anyMatch(node -> node.status().connectionState() == SshConnectionState.CONNECTED));
            var dialog = edt(() -> open(app, InputSequenceDraftAcceptanceTest::defaultCatalog));
            edt(() -> text(dialog).setText("systemctl status @@{platform_ssh_unit}@@ ${word:option}"));
            SwingUtilities.invokeLater(() -> button(dialog, "Send").doClick(0));
            await(() -> showingDialog(dialog, "Procedure Parameter") != null);
            var parameter = edt(() -> showingDialog(dialog, "Procedure Parameter"));
            edt(() -> children(parameter).filter(JTextField.class::isInstance).map(JTextField.class::cast)
                    .findFirst().orElseThrow().setText("fixture"));
            app.answer(parameter, "OK");
            await(() -> review(dialog) != null);
            var review = edt(() -> review(dialog));
            assertThat(edt(() -> text(review).getText()))
                    .contains("Platform: Debian 12 · tag web", "systemctl status 'ssh' fixture");
            app.answer(review, "Send");
            await(() -> !writes.isEmpty());
            assertThat(writes).containsExactly("systemctl status 'ssh' fixture");
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', textBlock = """
            @@{platform_ssh_unit}@@; SEQUENCE_VARIABLE_UNSET; Set platform_ssh_unit on the connection, group or tag, give a tag of the connection a platform, or give the sequence a default with @@{platform_ssh_unit:-text}@@.
            @@{audatty_host@R}@@;    RAW_BUILT_IN_VARIABLE;   Remove @R from the built-in variable audatty_host and review again.
            """)
    void shouldStopBeforeAskingAndLogTheShownRecovery(String expression, String reason, String recovery) throws Exception {
        platformValues = Map.of("service_name", "private-value");
        var writes = new ConcurrentLinkedQueue<String>();
        try (var log = new CapturedLog(); var app = fixture(writes)) {
            app.open("gateway");
            await(() -> app.sessions().anyMatch(node -> node.status().connectionState() == SshConnectionState.CONNECTED));
            var dialog = edt(() -> open(app, InputSequenceDraftAcceptanceTest::defaultCatalog));
            edt(() -> text(dialog).setText("systemctl status @@{service_name}@@ " + expression + " ${word:option}"));
            SwingUtilities.invokeLater(() -> button(dialog, "Send").doClick(0));
            await(() -> showingDialog(dialog, "Send Input Sequence") != null);
            var warning = edt(() -> showingDialog(dialog, "Send Input Sequence"));

            assertThat(edt(() -> showingDialog(dialog, "Procedure Parameter"))).isNull();
            assertThat(edt(() -> labelText(warning))).contains(recovery);
            // The whole entry is compared, so it holds neither the command nor a variable value.
            assertThat(log.failures("Send input sequence"))
                    .containsExactly("Send input sequence failed reason=" + reason + ". " + recovery);
            app.answer(warning, "OK");
            assertThat(writes).isEmpty();
        }
    }

    private GuiWorkspaceFixture fixture(ConcurrentLinkedQueue<String> writes) throws java.io.IOException {
        return fixture(writes, new AtomicInteger());
    }

    private GuiWorkspaceFixture fixture(ConcurrentLinkedQueue<String> writes, AtomicInteger attempts) throws java.io.IOException {
        return new GuiWorkspaceFixture(home, (parameters, size, listener) -> {
            attempts.incrementAndGet();
            return new SshShellSession() {
                @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
                @Override public void write(byte[] bytes) { writes.add(new String(bytes, StandardCharsets.UTF_8)); }
                @Override public void resize(TerminalSize newSize) { }
                @Override public void close() { }
            };
        });
    }

    private static List<InputSequenceDialog.Choice> defaultCatalog() {
        return List.of(choice("first", "First", "saved fixture text"), choice("second", "Second", "second fixture"));
    }

    private static InputSequenceDialog.Choice choice(String id, String name, String text) {
        return new InputSequenceDialog.Choice(new ScopedInputSequences.Effective(ScopedInputSequences.Scope.application(),
                ScopedInputSequences.Entry.normal(id, name, text)), "Application");
    }

    private InputSequenceDialog open(GuiWorkspaceFixture app, java.util.function.Supplier<List<InputSequenceDialog.Choice>> catalog) {
        var dialog = new InputSequenceDialog(app.frame,
                new InputTargetControl(() -> app.sessions().filter(node -> node.title().equals("Gateway")).findFirst()),
                ignored -> catalog.get(), new SensitiveTextVault(home.resolve("fixture-vault")), (session, entry, current) -> {},
                variables);
        dialog.showDialog();
        return dialog;
    }

    private static JDialog review(InputSequenceDialog owner) {
        return showingDialog(owner, "Review Procedure");
    }

    private static JDialog showingDialog(InputSequenceDialog owner, String title) {
        return Arrays.stream(owner.getOwnedWindows()).filter(JDialog.class::isInstance).map(JDialog.class::cast)
                .filter(dialog -> dialog.isShowing() && title.equals(dialog.getTitle())).findFirst().orElse(null);
    }

    private static JTextArea text(JDialog dialog) {
        return children(dialog).filter(JTextArea.class::isInstance).map(JTextArea.class::cast).findFirst().orElseThrow();
    }

    private static javax.swing.AbstractButton button(JDialog dialog, String label) {
        return buttons(dialog).filter(button -> label.equals(button.getText())).findFirst().orElseThrow();
    }
}
