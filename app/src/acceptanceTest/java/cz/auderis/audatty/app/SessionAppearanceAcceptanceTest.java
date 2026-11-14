package cz.auderis.audatty.app;

import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import java.nio.file.Path;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class SessionAppearanceAcceptanceTest {
    @TempDir Path home;

    @Test
    void shouldShowAndUpdateTheClassificationBesideTheTerminal() throws Exception {
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> new SshShellSession() {
            @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
            @Override public void write(byte[] bytes) { }
            @Override public void resize(TerminalSize size) { }
            @Override public void close() { }
        })) {
            LocalEnvironmentSettings.write("server:internal:gateway", ExecutionContext.Environment.PRODUCTION);
            edt(() -> app.frame.setSize(920, 560));
            app.open("gateway");
            await(() -> app.sessions().anyMatch(n -> n.status.connectionState() == SshConnectionState.CONNECTED));
            var session = edt(() -> app.sessions().findFirst().orElseThrow());
            var badge = edt(() -> label(session.view(), "PROD"));
            assertThat(edt(() -> badge.getAccessibleContext().getAccessibleName())).isEqualTo("Production");
            assertThat(edt(() -> app.frame.getRootPane().getVisibleRect().contains(SwingUtilities.convertRectangle(
                    badge.getParent(), badge.getBounds(), app.frame.getRootPane())))).isTrue();
            var initialGrid = edt(session.terminalPanel::currentTerminalSize);
            SwingUtilities.invokeLater(() -> menuItem(app.frame, "Set Profile Environment…").doClick(0));
            var review = app.dialog("Profile Environment");
            edt(() -> children(review).filter(JComboBox.class::isInstance).map(JComboBox.class::cast)
                    .findFirst().orElseThrow().setSelectedItem(ExecutionContext.Environment.TEST));
            app.answer(review, "OK");
            await(() -> "TEST".equals(badge.getText()));
            assertThat(edt(session.terminalPanel::currentTerminalSize)).isEqualTo(initialGrid);
            assertThat(edt(session::toString)).contains("Gateway #1", "TEST");
        }
    }

    private static JLabel label(java.awt.Component view, String text) {
        return children(view).filter(JLabel.class::isInstance).map(JLabel.class::cast)
                .filter(label -> text.equals(label.getText())).findFirst().orElseThrow();
    }
}
