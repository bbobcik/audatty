package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.editor.SnippetEditor;

import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.terminal.core.TerminalSize;
import cz.auderis.audatty.terminal.swing.TerminalPastePolicyDecision;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.SwingUtilities;
import javax.swing.text.DefaultEditorKit;
import java.awt.Window;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class PasteReviewAcceptanceTest {
    @TempDir Path home;

    private enum Outcome { SEND, STRIP, LINE_BY_LINE, CANCEL, CANCEL_FULLSCREEN, DENY, RECONNECT, OPEN_EDITOR }

    @ParameterizedTest
    @EnumSource(Outcome.class)
    void usesTheEditedTextAndRechecksTheBoundAttempt(Outcome outcome) throws Exception {
        var writes = new ConcurrentLinkedQueue<String>();
        var attempts = new AtomicInteger();
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> {
            attempts.incrementAndGet();
            return new SshShellSession() {
                @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
                @Override public void write(byte[] bytes) { writes.add(new String(bytes, StandardCharsets.UTF_8)); }
                @Override public void resize(TerminalSize size) {}
                @Override public void close() {}
            };
        })) {
            app.useFixturePublicKey("gateway");
            app.open("gateway");
            await(() -> app.sessions().anyMatch(session -> session.coordinator().captureInputTarget().getAsBoolean()));
            var session = edt(() -> app.sessions().findFirst().orElseThrow());
            edt(() -> session.terminalPanel().screen().setBracketedPaste(true));
            if (outcome == Outcome.CANCEL_FULLSCREEN) {
                edt(() -> menuItem(app.frame, "Terminal Full Screen").doClick(0));
                await(() -> app.factory.windowFor(session) instanceof JDialog);
            }
            var owner = edt(() -> app.factory.windowFor(session));
            var completed = new java.util.concurrent.atomic.AtomicBoolean();
            SwingUtilities.invokeLater(() -> {
                session.coordinator().replayInputSequence("original\r\nsecond", true, () -> true);
                completed.set(true);
            });
            var review = dialog("Review Paste");
            assertThat(edt(review::getOwner)).isSameAs(owner);
            var editor = edt(() -> children(review).filter(SnippetEditor.class::isInstance)
                    .map(SnippetEditor.class::cast).findFirst().orElseThrow());
            assertThat(edt(editor::text)).isEqualTo("original\r\nsecond");
            edt(() -> {
                if (outcome == Outcome.SEND) {
                    var tools = buttons(editor).filter(button -> "Text tools".equals(
                            button.getAccessibleContext().getAccessibleName())).findFirst().orElseThrow();
                    assertThat(Arrays.stream(tools.getComponentPopupMenu().getComponents())
                            .filter(JMenuItem.class::isInstance).map(JMenuItem.class::cast).map(JMenuItem::getText))
                            .doesNotContain("Open Text File…", "Save Text File As…");
                    var area = editor.textArea();
                    area.getActionMap().get(DefaultEditorKit.insertBreakAction).actionPerformed(
                            new java.awt.event.ActionEvent(area, java.awt.event.ActionEvent.ACTION_PERFORMED, ""));
                    assertThat(editor.text()).isEqualTo("\r\noriginal\r\nsecond");
                }
                editor.load("reviewed\r\nlast\n");
                assertThat(writes).isEmpty();
            });
            if (outcome == Outcome.STRIP) choose(review, "Strip Final Newline");
            if (outcome == Outcome.LINE_BY_LINE) choose(review, "Paste Line by Line");
            if (outcome == Outcome.DENY) {
                await(() -> button(review, "Paste").isEnabled());
                edt(() -> session.terminalPanel().setPastePolicyEvaluator(context ->
                        TerminalPastePolicyDecision.deny("fixture.policy.deny", List.of())));
            }
            if (outcome == Outcome.RECONNECT) {
                edt(() -> app.factory.reconnectSession(session, () -> true));
                await(() -> attempts.get() == 2 && session.status().connectionState() == SshConnectionState.CONNECTED);
            }
            if (outcome == Outcome.OPEN_EDITOR) {
                choose(review, "Open in Command Editor");
                var command = dialog("Command Editor");
                assertThat(edt(() -> children(command).filter(SnippetEditor.class::isInstance)
                        .map(SnippetEditor.class::cast).findFirst().orElseThrow().text())).isEqualTo("reviewed\r\nlast\n");
            } else if (outcome == Outcome.CANCEL || outcome == Outcome.CANCEL_FULLSCREEN) {
                click(review, "Cancel");
            } else if (outcome == Outcome.RECONNECT) {
                if (edt(review::isShowing)) {
                    if (edt(() -> button(review, "Paste").isEnabled())) click(review, "Paste");
                    await(() -> children(review).filter(JLabel.class::isInstance).map(JLabel.class::cast)
                            .anyMatch(label -> label.getText().contains("The session changed.")));
                    click(review, "Cancel");
                }
            } else {
                await(() -> button(review, "Paste").isEnabled());
                click(review, "Paste");
                if (outcome == Outcome.DENY) {
                    await(() -> children(review).filter(JLabel.class::isInstance).map(JLabel.class::cast)
                            .anyMatch(label -> "The current paste policy blocks this text.".equals(label.getText())));
                    assertThat(writes).isEmpty();
                    click(review, "Cancel");
                }
            }
            await(completed::get);
            String expected = switch (outcome) {
                case SEND -> "\u001b[200~reviewed\r\nlast\n\u001b[201~\r";
                case STRIP -> "\u001b[200~reviewed\r\nlast\u001b[201~\r";
                case LINE_BY_LINE -> "\u001b[200~reviewed\rlast\r\u001b[201~\r";
                default -> null;
            };
            if (expected == null) {
                assertThat(writes).isEmpty();
            } else {
                await(() -> !writes.isEmpty());
                assertThat(writes).containsExactly(expected);
            }
        }
    }

    private static JDialog dialog(String title) throws InterruptedException {
        await(() -> findDialog(title) != null);
        return edt(() -> findDialog(title));
    }

    private static JDialog findDialog(String title) {
        return Arrays.stream(Window.getWindows()).filter(JDialog.class::isInstance).map(JDialog.class::cast)
                .filter(dialog -> dialog.isShowing() && title.equals(dialog.getTitle())).findFirst().orElse(null);
    }

    private static JButton button(JDialog dialog, String title) {
        return buttons(dialog).filter(JButton.class::isInstance).map(JButton.class::cast)
                .filter(button -> title.equals(button.getText())).findFirst().orElseThrow();
    }

    private static void click(JDialog dialog, String title) {
        SwingUtilities.invokeLater(() -> button(dialog, title).doClick(0));
    }

    private static void choose(JDialog dialog, String label) {
        SwingUtilities.invokeLater(() -> Arrays.stream(button(dialog, "Paste Options").getComponentPopupMenu().getComponents())
                .filter(JMenuItem.class::isInstance).map(JMenuItem.class::cast).filter(item -> label.equals(item.getText()))
                .findFirst().orElseThrow().doClick(0));
    }
}
