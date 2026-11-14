package cz.auderis.audatty.app;

import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JTextArea;
import java.awt.KeyboardFocusManager;
import java.net.UnknownHostException;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class SessionDiagnosticsAcceptanceTest {
    @TempDir Path home;

    @Test
    void shouldAttributeBackgroundFailureWithoutMovingKeyboardFocus() throws Exception {
        var calls = new AtomicInteger();
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> {
            if (calls.incrementAndGet() > 1) throw new UnknownHostException("private fixture detail");
            return new SshShellSession() {
                @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
                @Override public void write(byte[] bytes) { }
                @Override public void resize(TerminalSize size) { }
                @Override public void close() { }
            };
        })) {
            app.open("gateway");
            await(() -> app.sessions().anyMatch(n -> n.status.connectionState() == SshConnectionState.CONNECTED));
            var first = edt(() -> app.sessions().findFirst().orElseThrow());
            edt(() -> {
                app.frame.toFront();
                first.terminalPanel.requestFocusInWindow();
            });
            await(() -> KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner() == first.terminalPanel);
            edt(() -> new SwingSessionLifecycleDelegate(app.factory, app.frame)
                    .run(AppMcpSessionLifecycleService.Action.OPEN, "gateway", "", () -> true));
            var notification = app.dialog("Gateway #2 · Network Failure");
            assertThat(edt(() -> children(notification).filter(JTextArea.class::isInstance).map(JTextArea.class::cast)
                    .findFirst().orElseThrow().getText())).contains("Gateway #2", "Check the profile's host name, DNS")
                    .doesNotContain("private fixture detail");
            assertThat(edt(() -> KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner()))
                    .isSameAs(first.terminalPanel);
        }
    }
}
