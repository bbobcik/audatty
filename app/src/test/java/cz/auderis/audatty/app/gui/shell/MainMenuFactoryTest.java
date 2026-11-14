package cz.auderis.audatty.app.gui.shell;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import javax.swing.AbstractAction;
import javax.swing.Action;
import javax.swing.JMenu;
import javax.swing.JMenuBar;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides main menu factory test behavior for shell GUI code.
 */
class MainMenuFactoryTest {

    /**
     * Coordinates the should place diagnostic actions under diagnostics submenu helper behavior.
     */
    @ParameterizedTest
    @CsvSource(textBlock = """
            0, Application log
            1, Live communication
            2, Export Incident Evidence
            """)
    void shouldPlaceDiagnosticActionsUnderDiagnosticsSubmenu(int menuIndex, String expectedText) {
        // Given
        MainMenuFactory factory = new MainMenuFactory();

        // When
        JMenuBar menuBar = factory.create(
                actions(),
                action("Find Saved Connections"),
                action("Manage Connection Tags"),
                action("Edit Selected Tags"),
                action("Tag Relationships"),
                action("Rename Group"),
                action("Move to Group"),
                action("Remove Group"),
                action("File Inventory"),
                action("Find in Terminal"),
                action("Capture Terminal"),
                action("Command History"),
                action("Set Profile Environment"),
                action("Connection Probes"),
                action("Canary Probes"),
                action("Named Tunnels"),
                action("Find Across Sessions"),
                action("Save Workspace Profiles"),
                action("Restore Workspace Profiles"),
                action("Application Preferences"),
                action("Focus Connection Tree"),
                action("Application log"),
                action("Live communication"),
                action("Export Incident Evidence"),
                action("MCP Status"),
                action("Reset AI access"),
                action("Credential Migration"),
                action("SSH Host Pins"),
                action("About Audatty"),
                action("Exit"));

        // Then
        JMenu helpMenu = menuBar.getMenu(3);
        assertThat(menuBar.getMenu(0).getItem(7).getText()).isEqualTo("Canary Probes");
        assertThat(helpMenu.getText()).isEqualTo("Help");
        assertThat(helpMenu.getItem(0).getText()).isEqualTo("Diagnostics");
        assertThat(helpMenu.getItem(3).getText()).isEqualTo("Credential Migration");
        assertThat(helpMenu.getItem(4).getText()).isEqualTo("SSH Host Pins");
        JMenu diagnosticsMenu = (JMenu) helpMenu.getItem(0);
        assertThat(diagnosticsMenu.getItem(menuIndex).getText()).isEqualTo(expectedText);
    }

    private static MainWindowActionSet actions() {
        Action action = action("x");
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
                action);
    }

    private static Action action(String name) {
        return new AbstractAction(name) {

            /**
             * {@inheritDoc}
             */
            @Override
            public void actionPerformed(java.awt.event.ActionEvent event) {
            }
        };
    }
}
