package cz.auderis.audatty.app;

import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JLabel;
import javax.swing.tree.DefaultMutableTreeNode;
import java.awt.KeyboardFocusManager;
import java.awt.event.KeyEvent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class SessionFocusAcceptanceTest {
    @TempDir Path home;

    @Test
    void shouldKeepTreeFocusUntilLocalActivation() throws Exception {
        var writes = new ConcurrentLinkedQueue<String>();
        var count = new AtomicInteger();
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> session(count.incrementAndGet(), writes))) {
            app.open("gateway");
            await(() -> ready(app).size() == 1);
            app.open("gateway");
            await(() -> ready(app).size() == 2);
            var pair = edt(() -> ready(app));
            var first = pair.get(0);
            var second = pair.get(1);
            edt(() -> {
                app.frame.toFront();
                app.factory.activateSession(first, true);
                second.terminalPanel.setSpecialKeysSentToServer(true);
                app.factory.connectionTree.requestFocusInWindow();
            });
            await(() -> focusOwner() == app.factory.connectionTree);
            press(KeyEvent.VK_DOWN, 0);
            await(() -> ((DefaultMutableTreeNode) app.factory.connectionTree.getLastSelectedPathComponent()).getUserObject() == second);
            assertThat(edt(SessionFocusAcceptanceTest::focusOwner)).isSameAs(app.factory.connectionTree);
            assertThat(edt(() -> ((DefaultMutableTreeNode) app.factory.connectionTree.getLastSelectedPathComponent()).getUserObject()))
                    .isSameAs(second);
            assertThat(edt(() -> first.view().isShowing())).isTrue();
            assertThat(edt(() -> cue(first, "Keyboard input elsewhere"))).isTrue();
            assertThat(writes).isEmpty();
            press(KeyEvent.VK_ENTER, 0);
            await(() -> focusOwner() == second.terminalPanel && cue(second, "Keyboard input"));
            edt(() -> sendKey(KeyEvent.KEY_TYPED, KeyEvent.VK_UNDEFINED, 0, 'x'));
            await(() -> writes.contains("2:x"));
            press(KeyEvent.VK_L, KeyEvent.CTRL_DOWN_MASK | KeyEvent.SHIFT_DOWN_MASK);
            await(() -> focusOwner() == app.factory.connectionTree);
            assertThat(writes).containsExactly("2:x");
        }
    }

    @Test
    void shouldLeaveFocusInTheTreeWhenABackgroundConnectionCompletes() throws Exception {
        var release = new CountDownLatch(1);
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> {
            if ("staging.example.test".equals(parameters.host())) {
                try {
                    release.await();
                } catch (InterruptedException failure) {
                    Thread.currentThread().interrupt();
                    throw new java.io.IOException(failure);
                }
            }
            return session(1, new ConcurrentLinkedQueue<>());
        })) {
            app.open("gateway");
            await(() -> ready(app).size() == 1);
            var first = edt(() -> ready(app).getFirst());
            edt(() -> {
                app.frame.toFront();
                app.factory.connectionTree.requestFocusInWindow();
                var lifecycle = new SwingSessionLifecycleDelegate(app.factory, app.frame);
                lifecycle.run(AppMcpSessionLifecycleService.Action.OPEN, "staging", "", () -> true);
            });
            await(() -> focusOwner() == app.factory.connectionTree);
            release.countDown();
            await(() -> ready(app).size() == 2);
            var second = edt(() -> ready(app).getLast());
            assertThat(edt(() -> first.view().isShowing())).isTrue();
            assertThat(edt(SessionFocusAcceptanceTest::focusOwner)).isSameAs(app.factory.connectionTree);
            edt(() -> new SwingSessionLifecycleDelegate(app.factory, app.frame)
                    .run(AppMcpSessionLifecycleService.Action.SELECT, "", second.id, () -> true));
            assertThat(edt(() -> second.view().isShowing())).isTrue();
            assertThat(edt(SessionFocusAcceptanceTest::focusOwner)).isSameAs(app.factory.connectionTree);
        } finally {
            release.countDown();
        }
    }

    @Test
    void shouldParkKeyboardOnALocalControlDuringAuthorizedSelectionInCompactMode() throws Exception {
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> session(1, new ConcurrentLinkedQueue<>()))) {
            app.open("gateway");
            await(() -> ready(app).size() == 1);
            var first = edt(() -> ready(app).getFirst());
            edt(() -> new SwingSessionLifecycleDelegate(app.factory, app.frame)
                    .run(AppMcpSessionLifecycleService.Action.OPEN, "staging", "", () -> true));
            await(() -> ready(app).size() == 2);
            var second = edt(() -> ready(app).getLast());
            edt(() -> {
                menuItem(app.frame, "Compact Mode").doClick(0);
                app.factory.activateSession(first, true);
            });
            await(() -> !app.factory.connectionTree.isShowing() && focusOwner() == first.terminalPanel);
            edt(() -> new SwingSessionLifecycleDelegate(app.factory, app.frame)
                    .run(AppMcpSessionLifecycleService.Action.SELECT, "", second.id, () -> true));
            await(() -> second.view().isShowing()
                    && focusOwner() instanceof cz.auderis.audatty.app.gui.shell.WorkspacePanel);
            assertThat(edt(() -> cue(second, "Keyboard input elsewhere"))).isTrue();
        }
    }

    private static boolean cue(ActiveSessionNode session, String text) {
        return children(session.view()).filter(javax.swing.JButton.class::isInstance)
                .anyMatch(button -> "Session input mode".equals(button.getAccessibleContext().getAccessibleName())
                        && button.getAccessibleContext().getAccessibleDescription().endsWith(" · " + text));
    }

    private static List<ActiveSessionNode> ready(GuiWorkspaceFixture app) {
        return app.sessions().filter(session -> session.status.connectionState() == SshConnectionState.CONNECTED)
                .sorted(Comparator.comparingLong(ActiveSessionNode::ordinal)).toList();
    }

    private static java.awt.Component focusOwner() {
        return KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
    }

    private static void press(int key, int modifiers) {
        edt(() -> sendKey(KeyEvent.KEY_PRESSED, key, modifiers, KeyEvent.CHAR_UNDEFINED));
    }

    private static void sendKey(int id, int key, int modifiers, char character) {
        var manager = KeyboardFocusManager.getCurrentKeyboardFocusManager();
        var owner = manager.getFocusOwner();
        manager.redispatchEvent(owner, new KeyEvent(owner, id, System.currentTimeMillis(), modifiers, key, character));
    }

    private static SshShellSession session(int ordinal, ConcurrentLinkedQueue<String> writes) {
        return new SshShellSession() {
            @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
            @Override public void write(byte[] bytes) { writes.add(ordinal + ":" + new String(bytes, StandardCharsets.UTF_8)); }
            @Override public void resize(TerminalSize newSize) { }
            @Override public void close() { }
        };
    }
}
