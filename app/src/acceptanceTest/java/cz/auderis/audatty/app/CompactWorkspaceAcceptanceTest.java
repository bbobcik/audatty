package cz.auderis.audatty.app;

import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import java.nio.file.Path;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class CompactWorkspaceAcceptanceTest {
    @TempDir Path home;

    @Test
    void shouldReclaimTerminalAreaAndRestoreThePreviousChrome() throws Exception {
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> new SshShellSession() {
            @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
            @Override public void write(byte[] bytes) {}
            @Override public void resize(TerminalSize size) {}
            @Override public void close() {}
        })) {
            LocalEnvironmentSettings.write("server:internal:gateway", ExecutionContext.Environment.PRODUCTION);
            edt(() -> app.frame.setSize(920, 560));
            app.open("gateway");
            await(() -> app.sessions().anyMatch(node -> node.status.connectionState() == SshConnectionState.CONNECTED));
            var session = edt(() -> app.sessions().findFirst().orElseThrow());
            assertThat(edt(() -> session.terminalPanel.getVisibleRect().width)).isGreaterThanOrEqualTo(600);
            assertThat(edt(() -> menuItem(app.frame, "Connection Editing Toolbar").isSelected())).isFalse();

            edt(() -> menuItem(app.frame, "Compact Mode").doClick(0));
            await(() -> !app.factory.connectionTree.isShowing()
                    && session.terminalPanel.getVisibleRect().width >= app.frame.getContentPane().getWidth() * 9 / 10);
            edt(() -> app.frame.setSize(640, 420));
            await(() -> app.frame.getWidth() == 640);
            edt(() -> {
                var labels = children(session.view()).filter(JLabel.class::isInstance).map(JLabel.class::cast).toList();
                assertThat(labels).anyMatch(label -> "PROD".equals(label.getText()));
                assertThat(labels.stream().filter(label -> label.getText().startsWith("Keyboard"))).allMatch(label ->
                        session.view().getVisibleRect().contains(SwingUtilities.convertRectangle(label.getParent(), label.getBounds(), session.view())));
            });
            edt(() -> menuItem(app.frame, "Compact Mode").doClick(0));
            await(() -> app.factory.connectionTree.isShowing());
            assertThat(edt(() -> menuItem(app.frame, "Connection Editing Toolbar").isSelected())).isFalse();
            assertThat(edt(() -> menuItem(app.frame, "Detailed Status").isSelected())).isTrue();
        }
    }
}
