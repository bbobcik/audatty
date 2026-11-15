package cz.auderis.audatty.app.gui.shell;

import cz.auderis.audatty.app.gui.presentation.PresentationPalettePanel;
import cz.auderis.audatty.settings.UiLayoutSettings;
import net.miginfocom.swing.MigLayout;
import org.junit.jupiter.api.Test;

import javax.swing.AbstractAction;
import javax.swing.Action;
import javax.swing.JTree;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies high-level main window shell composition.
 */
class MainWindowShellPanelTest {

    @Test
    void shouldComposeMainShellFromLogicalComponents() {
        // Given
        WorkspacePanel workspacePanel = new WorkspacePanel();
        StatusBarPanel statusBarPanel = new StatusBarPanel();
        ConnectionManagerPanel connectionManagerPanel = new ConnectionManagerPanel(
                new JTree(),
                new ConnectionManagerToolbarPanel(actions()),
                new PresentationPalettePanel(java.util.Arrays.stream(cz.auderis.audatty.terminal.swing.PresentationKeystrokeMode.values())
                        .collect(java.util.stream.Collectors.toMap(mode -> mode, mode -> actions().presentationMode()))),
                actions().connect(), actions().connect());

        // When
        MainWindowShellPanel shellPanel = new MainWindowShellPanel(
                connectionManagerPanel,
                workspacePanel,
                statusBarPanel,
                new UiLayoutSettings(1200, 800, 320, false, null, null),
                actions().connect(), actions().connect(), actions().connect());

        // Then
        assertThat(shellPanel.getLayout()).isInstanceOf(MigLayout.class);
        assertThat(shellPanel.dividerLocation()).isEqualTo(320);
        assertThat(shellPanel.getComponentCount()).isEqualTo(3);
    }

    private MainWindowActionSet actions() {
        Action action = new AbstractAction("x") {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent event) {
            }
        };
        return new MainWindowActionSet(
                action,
                action,
                action,
                action,
                action,
                action,
                action,
                action,
                action,
                action,
                action,
                action,
                action,
                action,
                action,
                action,
                action,
                action,
                action,
                action,
                action,
                action,
                action);
    }
}
