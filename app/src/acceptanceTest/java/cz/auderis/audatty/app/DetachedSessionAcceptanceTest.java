package cz.auderis.audatty.app;

import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import java.awt.KeyboardFocusManager;
import java.awt.Window;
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
            await(() -> app.sessions().anyMatch(n -> n.status.connectionState() == SshConnectionState.CONNECTED));
            var original = edt(() -> app.sessions().findFirst().orElseThrow());
            var terminal = original.terminalPanel;
            edt(() -> terminal.acceptOutput("\u001B[?1049hDetached fixture".getBytes(StandardCharsets.UTF_8)));
            await(terminal::alternateScreen);
            edt(() -> menuItem(app.frame, "Move Session to Separate Window").doClick(0));
            var detached = edt(() -> app.factory.windowFor(original));
            assertThat(detached).isNotSameAs(app.frame);
            assertThat(edt(() -> SwingUtilities.getWindowAncestor(terminal))).isSameAs(detached);
            assertThat(edt(terminal::alternateScreen)).isTrue();
            assertThat(opens.get()).isEqualTo(1);

            app.open("staging");
            await(() -> app.sessions().count() == 2 && app.sessions().allMatch(n -> n.status.connectionState() == SshConnectionState.CONNECTED));
            var staging = edt(() -> app.sessions().filter(n -> n.title.equals("Staging")).findFirst().orElseThrow());
            await(() -> currentFocus() == staging.terminalPanel);
            edt(() -> type('a'));
            await(() -> writes.contains("staging.example.test:a"));
            edt(() -> app.factory.activateSession(original, true));
            await(() -> currentFocus() == terminal);
            edt(() -> type('b'));
            await(() -> writes.contains("gateway.example.test:b"));
            assertThat(writes).containsExactly("staging.example.test:a", "gateway.example.test:b");

            edt(() -> detached.dispatchEvent(new WindowEvent(detached, WindowEvent.WINDOW_CLOSING)));
            await(() -> !detached.isDisplayable() && SwingUtilities.getWindowAncestor(terminal) == app.frame);
            assertThat(edt(() -> app.factory.findSessionById(original.id).orElseThrow())).isSameAs(original);
            assertThat(closes.get()).isZero();
            assertThat(opens.get()).isEqualTo(2);
            assertThat(edt(terminal::alternateScreen)).isTrue();

            edt(() -> menuItem(app.frame, "Move Session to Separate Window").doClick(0));
            var detachedAgain = edt(() -> app.factory.windowFor(original));
            var cancellation = closePrompt(detachedAgain);
            app.answer(cancellation, "No");
            await(() -> !cancellation.isShowing());
            assertThat(closes.get()).isZero();
            assertThat(edt(detachedAgain::isShowing)).isTrue();
            app.answer(closePrompt(detachedAgain), "Yes");
            await(() -> closes.get() == 1 && !detachedAgain.isDisplayable() && app.factory.findNode(original) == null);
        }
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
}
