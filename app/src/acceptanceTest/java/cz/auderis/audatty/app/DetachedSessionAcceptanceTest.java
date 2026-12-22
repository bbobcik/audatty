package cz.auderis.audatty.app;

import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import java.awt.KeyboardFocusManager;
import java.awt.Window;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowEvent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class DetachedSessionAcceptanceTest {
    @TempDir Path home;

    @Test
    void shouldMoveAnExistingTerminalAndKeepCommandsWithTheirOwnWindows() throws Exception {
        var opens = new AtomicInteger();
        var closes = new AtomicInteger();
        var writes = new ConcurrentLinkedQueue<String>();
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> {
            opens.incrementAndGet();
            return new SshShellSession() {
                @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
                @Override public void write(byte[] bytes) {
                    writes.add(parameters.host() + ":" + new String(bytes, StandardCharsets.UTF_8));
                }
                @Override public void resize(TerminalSize size) { }
                @Override public void close() { closes.incrementAndGet(); }
            };
        })) {
            app.open("gateway");
            await(() -> app.sessions().anyMatch(n -> n.status().connectionState() == SshConnectionState.CONNECTED));
            var original = edt(() -> app.sessions().findFirst().orElseThrow());
            var terminal = original.terminalPanel();
            edt(() -> terminal.acceptOutput("\u001B[?1049hDetached fixture".getBytes(StandardCharsets.UTF_8)));
            await(terminal::alternateScreen);
            edt(() -> menuItem(app.frame, "Move Session to Separate Window").doClick(0));
            var detached = edt(() -> app.factory.windowFor(original));
            assertThat(detached).isNotSameAs(app.frame);
            assertThat(edt(() -> SwingUtilities.getWindowAncestor(terminal))).isSameAs(detached);
            assertThat(edt(terminal::alternateScreen)).isTrue();
            assertThat(opens.get()).isEqualTo(1);

            app.open("staging");
            await(() -> app.sessions().count() == 2 && app.sessions().allMatch(n -> n.status().connectionState() == SshConnectionState.CONNECTED));
            var staging = edt(() -> app.sessions().filter(n -> n.title().equals("Staging")).findFirst().orElseThrow());
            await(() -> currentFocus() == staging.terminalPanel());
            edt(() -> type('a'));
            await(() -> writes.contains("staging.example.test:a"));
            edt(() -> app.factory.activateSession(original, true));
            await(() -> currentFocus() == terminal);
            edt(() -> type('b'));
            await(() -> writes.contains("gateway.example.test:b"));
            assertThat(writes).containsExactly("staging.example.test:a", "gateway.example.test:b");

            edt(() -> workspaceKey(KeyEvent.VK_O));
            var detachedOverview = app.dialog("Session Overview");
            app.answer(detachedOverview, "Cancel");
            await(() -> !detachedOverview.isShowing() && currentFocus() == terminal);
            edt(() -> workspaceKey(KeyEvent.VK_L));
            await(() -> currentFocus() == app.factory.connectionTree);
            assertThat(writes).containsExactly("staging.example.test:a", "gateway.example.test:b");

            edt(() -> {
                app.frame.toFront();
                staging.terminalPanel().dispatchEvent(new java.awt.event.MouseEvent(staging.terminalPanel(),
                        java.awt.event.MouseEvent.MOUSE_PRESSED, System.currentTimeMillis(), 0, 8, 8, 1, false,
                        java.awt.event.MouseEvent.BUTTON1));
            });
            await(() -> currentFocus() == staging.terminalPanel());
            edt(() -> type('c'));
            await(() -> writes.contains("staging.example.test:c"));
            assertThat(writes).containsExactly("staging.example.test:a", "gateway.example.test:b", "staging.example.test:c");
            edt(() -> menuItem(app.frame, "Session Overview…").doClick(0));
            var overview = app.dialog("Session Overview");
            var committed = edt(() -> children(overview).filter(javax.swing.JList.class::isInstance)
                    .map(javax.swing.JList.class::cast).findFirst().orElseThrow().getSelectedValue());
            assertThat(committed).isInstanceOfSatisfying(cz.auderis.audatty.app.gui.presentation.SessionOverviewWindow.Entry.class,
                    entry -> assertThat(entry.id()).isEqualTo(staging.id()));
            app.answer(overview, "Cancel");
            await(() -> !overview.isShowing());

            edt(() -> detached.dispatchEvent(new WindowEvent(detached, WindowEvent.WINDOW_CLOSING)));
            await(() -> !detached.isDisplayable() && SwingUtilities.getWindowAncestor(terminal) == app.frame);
            assertThat(edt(() -> app.factory.findSessionById(original.id()).orElseThrow())).isSameAs(original);
            assertThat(closes.get()).isZero();
            assertThat(opens.get()).isEqualTo(2);
            assertThat(edt(terminal::alternateScreen)).isTrue();

            edt(() -> menuItem(app.frame, "Move Session to Separate Window").doClick(0));
            var detachedAgain = edt(() -> (JFrame) app.factory.windowFor(original));
            edt(() -> assertThat(java.util.stream.IntStream.range(0, detachedAgain.getJMenuBar().getMenu(0).getItemCount())
                    .mapToObj(detachedAgain.getJMenuBar().getMenu(0)::getItem).filter(java.util.Objects::nonNull)
                    .map(javax.swing.JMenuItem::getText).toList())
                    .containsSubsequence("Reconnect Session", "Disconnect Session", "Close Session…", "Copy", "Paste",
                            "Find in Terminal", "Command History…", "Capture Terminal…", "Command Editor", "Input Sequences",
                            "Open or switch SFTP…", "Shell", "Session Inspector", "Notify Me", "Session Settings…"));
            assertThat(edt(() -> menuItem(detachedAgain, "Hold Shell"))).isNotNull();
            var cancellation = closePrompt(detachedAgain);
            app.answer(cancellation, "Cancel");
            await(() -> !cancellation.isShowing());
            assertThat(closes.get()).isZero();
            assertThat(edt(detachedAgain::isShowing)).isTrue();
            app.answer(closePrompt(detachedAgain), "Close Session");
            await(() -> closes.get() == 1 && !detachedAgain.isDisplayable() && app.factory.findNode(original) == null);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldKeepTheEditorDraftWhenHiddenAndWhenTheSessionReturns(boolean useWindowClose) throws Exception {
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> new SshShellSession() {
            @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
            @Override public void write(byte[] bytes) { throw new AssertionError("A draft must not send input"); }
            @Override public void resize(TerminalSize size) { }
            @Override public void close() { }
        })) {
            app.open("gateway");
            await(() -> app.sessions().anyMatch(n -> n.status().connectionState() == SshConnectionState.CONNECTED));
            var session = edt(() -> app.sessions().findFirst().orElseThrow());
            edt(() -> menuItem(app.frame, "Move Session to Separate Window").doClick(0));
            var detached = edt(() -> (JFrame) app.factory.windowFor(session));
            edt(() -> menuItem(detached, "Command Editor").doClick(0));
            var editor = edt(() -> showingEditor(app.frame, detached));
            edt(() -> {
                editorText(editor).setText("unsent fixture text");
                editor.dispatchEvent(new WindowEvent(editor, WindowEvent.WINDOW_CLOSING));
            });
            await(() -> !editor.isShowing());
            edt(() -> menuItem(detached, "Command Editor").doClick(0));
            assertThat(edt(() -> editorText(showingEditor(app.frame, detached)).getText()))
                    .isEqualTo("unsent fixture text");

            edt(() -> {
                if (useWindowClose) detached.dispatchEvent(new WindowEvent(detached, WindowEvent.WINDOW_CLOSING));
                else menuItem(detached, "Return Session to Main Window").doClick(0);
            });
            await(() -> !detached.isDisplayable() && app.factory.windowFor(session) == app.frame);
            edt(() -> menuItem(app.frame, "Command Editor").doClick(0));
            var returnedEditor = app.dialog("Command Editor");
            assertThat(edt(() -> editorText(returnedEditor).getText())).isEqualTo("unsent fixture text");
            assertThat(edt(() -> children(returnedEditor).filter(javax.swing.JLabel.class::isInstance)
                    .map(javax.swing.JLabel.class::cast).map(javax.swing.JLabel::getText)
                    .anyMatch(text -> text.startsWith("Target: " + session.displayLabel())))).isTrue();
        }
    }

    private static JDialog showingEditor(JFrame... owners) {
        return Arrays.stream(owners).flatMap(frame -> Arrays.stream(frame.getOwnedWindows()))
                .filter(Window::isShowing).filter(JDialog.class::isInstance).map(JDialog.class::cast)
                .filter(dialog -> "Command Editor".equals(dialog.getTitle())).findFirst().orElseThrow();
    }

    private static JTextArea editorText(JDialog editor) {
        return children(editor).filter(JTextArea.class::isInstance).map(JTextArea.class::cast).findFirst().orElseThrow();
    }

    private static JDialog closePrompt(JFrame owner) throws Exception {
        SwingUtilities.invokeLater(() -> menuItem(owner, "Close Session…").doClick(0));
        await(() -> prompt(owner) != null);
        return edt(() -> prompt(owner));
    }

    private static JDialog prompt(JFrame owner) {
        return Arrays.stream(owner.getOwnedWindows()).filter(Window::isShowing).filter(JDialog.class::isInstance)
                .map(JDialog.class::cast).filter(dialog -> "Close Session".equals(dialog.getTitle())).findFirst().orElse(null);
    }

    private static java.awt.Component currentFocus() {
        return KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
    }

    private static void type(char character) {
        var owner = currentFocus();
        KeyboardFocusManager.getCurrentKeyboardFocusManager().redispatchEvent(owner,
                new KeyEvent(owner, KeyEvent.KEY_TYPED, System.currentTimeMillis(), 0, KeyEvent.VK_UNDEFINED, character));
    }

    private static void workspaceKey(int key) {
        var owner = currentFocus();
        KeyboardFocusManager.getCurrentKeyboardFocusManager().redispatchEvent(owner,
                new KeyEvent(owner, KeyEvent.KEY_PRESSED, System.currentTimeMillis(),
                        InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK, key, KeyEvent.CHAR_UNDEFINED));
    }
}
