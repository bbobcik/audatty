package cz.auderis.audatty.app;

import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class SessionNavigationAcceptanceTest {
    @TempDir Path home;

    @Test
    void shouldReportCoverageAndRevealOnlyTheSubmittedLocation() throws Exception {
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> new SshShellSession() {
            @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
            @Override public void write(byte[] bytes) { }
            @Override public void resize(TerminalSize size) { }
            @Override public void close() { }
        })) {
            app.open("gateway");
            app.open("staging");
            await(() -> app.sessions().count() == 2 && app.sessions().allMatch(n -> n.status().connectionState() == SshConnectionState.CONNECTED));
            var gateway = edt(() -> app.sessions().filter(n -> n.title().equals("Gateway")).findFirst().orElseThrow());
            edt(() -> gateway.terminalPanel().acceptOutput("search-fixture-hit".getBytes(StandardCharsets.UTF_8)));
            SwingUtilities.invokeLater(() -> menuItem(app.frame, "Find Across Sessions…").doClick(0));
            var search = app.dialog("Find Across Sessions");
            var query = edt(() -> children(search).filter(JTextField.class::isInstance).map(JTextField.class::cast)
                    .findFirst().orElseThrow());
            edt(() -> {
                query.setText("search-fixture-hit");
                button(search, "Find").doClick(0);
                assertThat(button(search, "Show Location").isEnabled()).isTrue();
                assertThat(children(search).filter(JLabel.class::isInstance).map(JLabel.class::cast)
                        .map(JLabel::getText)).anyMatch(label -> label.contains("2/2 sessions") && label.contains("retained lines"));
                query.setText("changed query");
                assertThat(button(search, "Show Location").isEnabled()).isFalse();
                query.setText("search-fixture-hit");
                button(search, "Find").doClick(0);
            });
            app.answer(search, "Show Location");
            await(() -> gateway.view().isShowing() && !search.isShowing());
            assertThat(edt(gateway.terminalPanel()::selectedText)).isEqualTo("search-fixture-hit");
        }
    }

    private static javax.swing.AbstractButton button(JDialog dialog, String title) {
        return buttons(dialog).filter(button -> title.equals(button.getText())).findFirst().orElseThrow();
    }
}
