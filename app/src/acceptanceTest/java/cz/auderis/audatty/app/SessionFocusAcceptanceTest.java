package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.connection.NodeIcon;
import cz.auderis.audatty.app.gui.session.ActiveSessionNode;

import cz.auderis.audatty.app.mcp.AppMcpSessionLifecycleService;
import cz.auderis.audatty.settings.ShellTimeoutSettings;
import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import javax.swing.JLabel;
import javax.swing.tree.TreeCellRenderer;
import javax.swing.tree.DefaultMutableTreeNode;
import java.awt.KeyboardFocusManager;
import java.awt.Component;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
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

    private enum ReturnToTerminal { FOCUS_RESTORED, EXPLICIT_ACTIVATION, MOUSE_ACTIVITY, KEYBOARD_ACTIVITY }

    @ParameterizedTest
    @EnumSource(ReturnToTerminal.class)
    void onlyTerminalKeyboardInputAcknowledgesTheTimeoutWarning(ReturnToTerminal returned) throws Exception {
        var writes = new ConcurrentLinkedQueue<String>();
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> session(1, writes))) {
            app.open("gateway");
            await(() -> ready(app).size() == 1);
            var session = edt(() -> ready(app).getFirst());
            edt(() -> {
                app.frame.toFront();
                app.factory.connectionTree.requestFocusInWindow();
                session.coordinator().setShellTimeoutSettings(new ShellTimeoutSettings(
                        ShellTimeoutSettings.Source.FROM_SHELL, 0, 14,
                        ShellTimeoutSettings.Hold.WHEN_UNATTENDED, 900, "default", false, false));
            });
            await(() -> focusOwner() == app.factory.connectionTree);
            edt(() -> reportShellTimeout(session, "prompt;-;-;bash;1;15;900;default"));
            await(() -> session.timeoutWarning() != null);
            edt(() -> assertTimeoutIndicator(app, session, cz.auderis.audatty.app.gui.WorkspaceIcon.ALARM_ARMED,
                    "Automatic hold pending"));
            if (returned == ReturnToTerminal.EXPLICIT_ACTIVATION) {
                edt(() -> app.factory.activateSession(session, true));
            } else {
                edt(() -> { session.terminalPanel().requestFocusInWindow(); });
            }
            await(() -> focusOwner() == session.terminalPanel());
            if (returned == ReturnToTerminal.MOUSE_ACTIVITY) {
                edt(() -> {
                    var terminal = session.terminalPanel();
                    terminal.dispatchEvent(new MouseEvent(terminal, MouseEvent.MOUSE_MOVED,
                            System.currentTimeMillis(), 0, 15, 15, 0, false));
                    clickWithMouse(terminal);
                });
            }
            if (returned == ReturnToTerminal.KEYBOARD_ACTIVITY) {
                edt(() -> sendKey(KeyEvent.KEY_TYPED, KeyEvent.VK_UNDEFINED, 0, 'x'));
                await(() -> writes.contains("1:x"));
                await(() -> timeoutLabel(session).getIcon() == cz.auderis.audatty.app.gui.WorkspaceIcon.ALARM_ACKNOWLEDGED);
                edt(() -> assertTimeoutIndicator(app, session, cz.auderis.audatty.app.gui.WorkspaceIcon.ALARM_ACKNOWLEDGED,
                        "Warning acknowledged by keyboard input"));
                await(() -> session.timeoutWarning() != null && "00:10".equals(session.timeoutWarning().text()));
                assertThat(edt(session.coordinator()::canHoldShell)).isTrue();
                assertThat(writes).doesNotContain("1:\u001b[983~");
            } else {
                await(() -> writes.contains("1:\u001b[983~"));
            }
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void holdToolbarReturnsFocusToTheTerminalForEnter(boolean activateByKeyboard) throws Exception {
        var writes = new ConcurrentLinkedQueue<String>();
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> session(1, writes))) {
            app.open("gateway");
            await(() -> ready(app).size() == 1);
            var session = edt(() -> ready(app).getFirst());
            var hold = edt(() -> {
                app.frame.setSize(1200, 700);
                app.frame.toFront();
                app.factory.activateSession(session, true);
                reportShellTimeout(session, "prompt;-;-;bash;1;60;900;default");
                return buttons(session.view()).filter(button -> "Hold Shell".equals(
                        button.getAccessibleContext().getAccessibleName())).findFirst().orElseThrow();
            });
            await(() -> hold.isShowing() && hold.isEnabled() && session.terminalPanel().isFocusOwner());
            if (activateByKeyboard) {
                edt(() -> hold.requestFocusInWindow());
                await(hold::isFocusOwner);
                edt(() -> {
                    sendKey(KeyEvent.KEY_PRESSED, KeyEvent.VK_SPACE, 0, ' ');
                    sendKey(KeyEvent.KEY_RELEASED, KeyEvent.VK_SPACE, 0, ' ');
                });
            } else {
                edt(() -> clickWithMouse(hold));
            }
            await(() -> writes.contains("1:\u001b[983~"));
            edt(() -> reportShellTimeout(session, "ready;-;-;bash;1"));
            await(() -> writes.contains("1:\u001b[984~"));
            edt(() -> {
                reportShellTimeout(session, "leave;-;-;bash;1");
                reportShellTimeout(session, "started;-;-;bash;1");
            });
            await(() -> !hold.isEnabled() && focusOwner() == session.terminalPanel());
            await(() -> sessionRow(app, session).getAccessibleContext().getAccessibleName().contains("Shell held"));
            assertThat(edt(() -> sessionRow(app, session).getIcon())).isInstanceOfSatisfying(NodeIcon.class,
                    icon -> assertThat(icon.kind().name()).isEqualTo("SESSION_HELD"));
            press(KeyEvent.VK_ENTER, 0);
            await(() -> writes.contains("1:\r"));
            edt(() -> reportShellTimeout(session, "prompt;-;-;bash;2;0;900;default"));
            await(() -> !sessionRow(app, session).getAccessibleContext().getAccessibleName().contains("Shell held"));
            assertThat(edt(() -> javax.swing.SwingUtilities.getWindowAncestor(session.view()))).isSameAs(app.frame);
        }
    }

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
                second.terminalPanel().setSpecialKeysSentToServer(true);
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
            await(() -> focusOwner() == second.terminalPanel() && cue(second, "Keyboard input"));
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
                var lifecycle = app.factory.sessionLifecycleDelegate(app.frame);
                lifecycle.run(AppMcpSessionLifecycleService.Action.OPEN, "staging", "", () -> true);
            });
            await(() -> focusOwner() == app.factory.connectionTree);
            release.countDown();
            await(() -> ready(app).size() == 2);
            var second = edt(() -> ready(app).getLast());
            assertThat(edt(() -> first.view().isShowing())).isTrue();
            assertThat(edt(SessionFocusAcceptanceTest::focusOwner)).isSameAs(app.factory.connectionTree);
            edt(() -> app.factory.sessionLifecycleDelegate(app.frame)
                    .run(AppMcpSessionLifecycleService.Action.SELECT, "", second.id(), () -> true));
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
            edt(() -> app.factory.sessionLifecycleDelegate(app.frame)
                    .run(AppMcpSessionLifecycleService.Action.OPEN, "staging", "", () -> true));
            await(() -> ready(app).size() == 2);
            var second = edt(() -> ready(app).getLast());
            edt(() -> {
                menuItem(app.frame, "Compact Mode").doClick(0);
                app.factory.activateSession(first, true);
            });
            await(() -> !app.factory.connectionTree.isShowing() && focusOwner() == first.terminalPanel());
            edt(() -> app.factory.sessionLifecycleDelegate(app.frame)
                    .run(AppMcpSessionLifecycleService.Action.SELECT, "", second.id(), () -> true));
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

    private static JLabel sessionRow(GuiWorkspaceFixture app, ActiveSessionNode session) {
        var tree = app.factory.connectionTree;
        TreeCellRenderer renderer = tree.getCellRenderer();
        return (JLabel) renderer.getTreeCellRendererComponent(tree, app.factory.findNode(session), false, false, true, 0, false);
    }

    private static JLabel timeoutLabel(ActiveSessionNode session) {
        return children(session.view()).filter(JLabel.class::isInstance).map(JLabel.class::cast)
                .filter(label -> label.getText() != null && label.getText().matches("[0-9]{2,}:[0-9]{2}"))
                .findFirst().orElseThrow();
    }

    private static void assertTimeoutIndicator(GuiWorkspaceFixture app, ActiveSessionNode session,
                                               cz.auderis.audatty.app.gui.WorkspaceIcon icon, String description) {
        assertThat(timeoutLabel(session).getIcon()).isSameAs(icon);
        assertThat(timeoutLabel(session).getToolTipText()).contains(description);
        var row = sessionRow(app, session);
        assertThat(row.getAccessibleContext().getAccessibleName()).contains(description);
        var rowIcon = row.getIcon();
        int offset = rowIcon.getIconWidth() - icon.getIconWidth();
        int top = (rowIcon.getIconHeight() - icon.getIconHeight()) / 2;
        var full = new java.awt.image.BufferedImage(rowIcon.getIconWidth(), rowIcon.getIconHeight(),
                java.awt.image.BufferedImage.TYPE_INT_ARGB);
        var swatch = new java.awt.image.BufferedImage(icon.getIconWidth(), icon.getIconHeight(),
                java.awt.image.BufferedImage.TYPE_INT_ARGB);
        var fullGraphics = full.createGraphics();
        var swatchGraphics = swatch.createGraphics();
        try {
            rowIcon.paintIcon(row, fullGraphics, 0, 0);
            icon.paintIcon(row, swatchGraphics, 0, 0);
        } finally {
            fullGraphics.dispose();
            swatchGraphics.dispose();
        }
        int width = icon.getIconWidth();
        int height = icon.getIconHeight();
        assertThat(full.getRGB(offset, top, width, height, null, 0, width))
                .containsExactly(swatch.getRGB(0, 0, width, height, null, 0, width));
    }

    private static List<ActiveSessionNode> ready(GuiWorkspaceFixture app) {
        return app.sessions().filter(session -> session.status().connectionState() == SshConnectionState.CONNECTED)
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

    private static void clickWithMouse(Component button) {
        int x = button.getWidth() / 2;
        int y = button.getHeight() / 2;
        long now = System.currentTimeMillis();
        button.dispatchEvent(new MouseEvent(button, MouseEvent.MOUSE_PRESSED, now, InputEvent.BUTTON1_DOWN_MASK,
                x, y, 1, false, MouseEvent.BUTTON1));
        button.dispatchEvent(new MouseEvent(button, MouseEvent.MOUSE_RELEASED, now, 0,
                x, y, 1, false, MouseEvent.BUTTON1));
    }

    private static void reportShellTimeout(ActiveSessionNode session, String payload) {
        session.terminalPanel().acceptOutput(("\u001b]8247;audatty-timeout;1;" + payload + "\u0007")
                .getBytes(StandardCharsets.US_ASCII));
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
