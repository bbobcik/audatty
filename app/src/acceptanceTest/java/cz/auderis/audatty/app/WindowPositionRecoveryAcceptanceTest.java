package cz.auderis.audatty.app;

import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.SwingUtilities;
import java.awt.KeyboardFocusManager;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class WindowPositionRecoveryAcceptanceTest {
    @TempDir Path home;

    @Test
    void viewCommandRecoversTheFrameAndAnOpenOverview() throws Exception {
        try (var app = new GuiWorkspaceFixture(home, (_, _, _) -> {
            throw new AssertionError("Window recovery must not open connections");
        })) {
            edt(() -> menuItem(app.frame, "Session Overview…").doClick(0));
            var overview = app.dialog("Session Overview");
            var offscreen = new Rectangle(25000, 25000, 700, 490);
            edt(() -> {
                app.frame.setBounds(25000, 25000, 1000, 680);
                overview.setBounds(offscreen);
                menuItem(app.frame, "Reset Window Positions").doClick(0);
            });
            await(() -> app.frame.getX() < 25000 && overview.getX() < 25000);
            assertThat(edt(() -> { return overview.getSize(); })).isEqualTo(offscreen.getSize());
            assertThat(edt(overview::isShowing)).isTrue();
        }
    }

    @Test
    void captureRemembersAdjustedBoundsAfterClosing() throws Exception {
        var closes = new AtomicInteger();
        try (var app = new GuiWorkspaceFixture(home, (_, _, _) -> new SshShellSession() {
            @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
            @Override public void write(byte[] bytes) { }
            @Override public void resize(TerminalSize size) { }
            @Override public void close() { closes.incrementAndGet(); }
        })) {
            app.open("gateway");
            await(() -> app.sessions().anyMatch(session -> session.status().connectionState() == SshConnectionState.CONNECTED));
            var original = edt(() -> app.sessions().findFirst().orElseThrow());
            SwingUtilities.invokeLater(() -> menuItem(app.frame, "Capture Terminal…").doClick(0));
            var first = app.dialog("Capture Terminal");
            var wanted = edt(() -> {
                var screen = first.getGraphicsConfiguration().getBounds();
                return new Rectangle(screen.x + 80, screen.y + 80, 810, 510);
            });
            edt(() -> first.setBounds(wanted));
            app.answer(first, "Cancel");
            await(() -> !first.isShowing());

            SwingUtilities.invokeLater(() -> menuItem(app.frame, "Capture Terminal…").doClick(0));
            var restored = app.dialog("Capture Terminal");
            try {
                assertThat(edt(() -> { return restored.getBounds(); })).isEqualTo(wanted);
                var focus = KeyboardFocusManager.getCurrentKeyboardFocusManager();
                edt(() -> { restored.requestFocus(); });
                await(() -> focus.getFocusedWindow() == restored && focus.getFocusOwner() != null);
                edt(() -> {
                    restored.setLocation(25000, 25000);
                    Toolkit.getDefaultToolkit().getSystemEventQueue().postEvent(new KeyEvent(focus.getFocusOwner(),
                            KeyEvent.KEY_PRESSED, System.currentTimeMillis(), InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK,
                            KeyEvent.VK_F12, KeyEvent.CHAR_UNDEFINED));
                });
                await(() -> restored.getX() < 25000 && restored.getY() < 25000);
                assertThat(edt(() -> app.sessions().findFirst().orElseThrow())).isSameAs(original);
                assertThat(original.status().connectionState()).isEqualTo(SshConnectionState.CONNECTED);
                assertThat(closes).hasValue(0);
            } finally {
                app.answer(restored, "Cancel");
            }
        }
    }
}
