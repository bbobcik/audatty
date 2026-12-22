package cz.auderis.audatty.app;

import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import javax.swing.SwingUtilities;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class DisconnectConfirmationAcceptanceTest {
    @TempDir Path home;

    @ParameterizedTest
    @CsvSource({"menu, Cancel, 0", "menu, Disconnect, 1", "toolbar, Cancel, 0", "toolbar, Disconnect, 1"})
    void disconnectsOnlyAfterConfirmation(String route, String answer, int expectedCloses) throws Exception {
        var closes = new AtomicInteger();
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> new SshShellSession() {
            @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
            @Override public void write(byte[] bytes) {}
            @Override public void resize(TerminalSize terminalSize) {}
            @Override public void close() { closes.incrementAndGet(); }
        })) {
            app.open("gateway");
            await(() -> app.sessions().anyMatch(node -> node.status().connectionState() == SshConnectionState.CONNECTED));
            var session = edt(() -> app.sessions().findFirst().orElseThrow());

            SwingUtilities.invokeLater(() -> {
                if ("menu".equals(route)) menuItem(app.frame, "Disconnect Gateway #1").doClick(0);
                else buttons(session.view()).filter(button -> "Disconnect".equals(button.getAccessibleContext().getAccessibleName()))
                        .findFirst().orElseThrow().doClick(0);
            });
            var prompt = app.dialog("Disconnect Session");
            assertThat(edt(() -> prompt.getRootPane().getDefaultButton().getText())).isEqualTo("Cancel");
            app.answer(prompt, answer);
            await(() -> !prompt.isShowing());

            await(() -> closes.get() == expectedCloses);
            assertThat(edt(() -> session.coordinator().canDisconnect())).isEqualTo(expectedCloses == 0);
        }
    }
}
