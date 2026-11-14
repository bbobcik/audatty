package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.shell.WorkspacePanel;
import cz.auderis.audatty.terminal.core.TerminalScreen;
import cz.auderis.audatty.terminal.core.TerminalSize;
import cz.auderis.audatty.terminal.swing.TerminalPanel;
import org.junit.jupiter.api.Test;

import javax.swing.JLabel;
import javax.swing.SwingUtilities;

import static org.assertj.core.api.Assertions.assertThat;

class SessionWorkspaceTest {
    @Test
    void onlyExposesTheMountedTerminalAndKeepsItsOrdinalWhenAnotherSessionCloses() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var panel = new WorkspacePanel();
            var workspace = new SessionWorkspace(panel);
            var first = session(1);
            var third = session(3);
            first.remoteTitle = "sh";
            third.remoteTitle = "sh";
            workspace.showSession(first);
            assertThat(workspace.selectedSession()).containsSame(first);
            assertThat(panel.getComponent(0)).isSameAs(first.view());
            workspace.showConfiguration(new JLabel("Profile"));
            assertThat(workspace.selectedSession()).isEmpty();
            workspace.showSession(third);
            assertThat(workspace.selectedSession()).containsSame(third);
            assertThat(first.displayLabel()).isEqualTo("gateway #1");
            assertThat(third.displayLabel()).isEqualTo("gateway #3");
            workspace.clear();
            assertThat(workspace.selectedSession()).isEmpty();
        });
    }

    private static ActiveSessionNode session(int ordinal) {
        var terminal = new TerminalPanel(new TerminalScreen(new TerminalSize(80, 24), 8));
        var coordinator = new TerminalSessionCoordinator(terminal,
                (parameters, size, listener) -> { throw new AssertionError("Unexpected connection"); }, null);
        return new ActiveSessionNode("session-" + ordinal, ordinal, "gateway", "", terminal, coordinator);
    }
}
