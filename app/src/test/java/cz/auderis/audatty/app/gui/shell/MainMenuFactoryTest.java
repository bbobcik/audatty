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
            0, Session Inspector
            1, Application log
            2, Live communication
            3, Tunnel Overview
            5, Export Incident Evidence
            """)
    void shouldExposeTasksUnderStableMenus(int menuIndex, String expectedText) {
        // Given
        MainMenuFactory factory = new MainMenuFactory();

        // When
        JMenuBar menuBar = factory.create(
                actions(),
                action("Find Saved Connections"),
                action("Manage Connection Tags"),
                action("Edit Selected Tags"),
                action("Tag Relationships"),
                action("Copy Shell Timeout to Tagged Profiles"),
                action("Rename Group"),
                action("Move to Group"),
                action("Remove Group"),
                action("File Inventory"),
                action("Find in Terminal"),
                action("Capture Terminal"),
                new JMenu("Selection"),
                action("Command History"),
                action("Set Profile Environment"),
                action("Connection Probes"),
                action("Canary Probes"),
                action("Named Tunnels"),
                action("Omni-command"),
                action("Find Across Sessions"),
                action("Save Workspace"),
                action("Open Workspace"),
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
                action("Exit"),
                action("Keyboard Shortcuts"),
                java.util.List.of(),
                action("Target Server Snippets"),
                action("Hold Shell"),
                new MainMenuFactory.WorkspaceActions(action("Session Overview"), action("Connections panel"),
                        action("Status bar"), action("Compact Mode"), action("Fit 80 Columns"),
                        action("Manage Workspace Profiles"), action("Save Workspace As"), action("Session Toolbar"), null,
                        action("Reset Window Positions")),
                new MainMenuFactory.SessionActions(action("Notify me"), action("Session Settings"), action("Tunnel Overview")));

        // Then
        assertThat(java.util.stream.IntStream.range(0, menuBar.getMenuCount())
                .mapToObj(index -> menuBar.getMenu(index).getText()))
                .containsExactly("Audatty", "Connections", "Session", "View", "Tools", "Help");
        assertThat(java.util.stream.IntStream.range(0, menuBar.getMenuCount())
                .mapToObj(index -> menuBar.getMenu(index).getMnemonic()))
                .containsExactly((int) 'A', (int) 'C', (int) 'S', (int) 'V', (int) 'T', (int) 'H');
        assertThat(menuBar.getMenu(0).getItem(0).getText()).isEqualTo("Omni-command");
        var terminal = menuBar.getMenu(2);
        assertThat(java.util.Arrays.stream(terminal.getMenuComponents()).filter(javax.swing.JMenuItem.class::isInstance)
                .map(javax.swing.JMenuItem.class::cast).map(javax.swing.JMenuItem::getText))
                .contains("Reconnect", "Copy", "Selection", "Find and Capture", "Shell and Input", "Notify me", "Session Settings")
                .doesNotContain("Session Inspector")
                .noneMatch(text -> text.contains("Sudo") || text.contains("Notification Settings"));
        var connections = menuBar.getMenu(1);
        assertThat(connections.getItem(0).getText()).isEqualTo("Open Session");
        assertThat(connections.getItem(1).getText()).isEqualTo("New Connection");
        assertThat(connections.getItem(2).getText()).isEqualTo("Find Saved Connections");
        assertThat(connections.getItem(5)).isInstanceOf(JMenu.class);
        assertThat(menuBar.getMenu(3).getItem(0).getText()).isEqualTo("Session Overview");
        assertThat(menuBar.getMenu(3).getItem(1).getText()).isEqualTo("Compact Mode");
        var tools = menuBar.getMenu(4);
        assertThat(tools.getItemCount()).isEqualTo(5);
        assertThat(((JMenu) tools.getItem(1)).getItem(1).getText()).isEqualTo("Canary Probes");
        assertThat(((JMenu) tools.getItem(2)).getItem(menuIndex).getText()).isEqualTo(expectedText);
        assertThat(((JMenu) tools.getItem(3)).getItem(0).getText()).isEqualTo("SSH Host Pins");
        assertMnemonics(terminal);
        assertMnemonics(tools);
    }

    private static void assertMnemonics(JMenu menu) {
        var entries = java.util.Arrays.stream(menu.getMenuComponents()).filter(javax.swing.JMenuItem.class::isInstance)
                .map(javax.swing.JMenuItem.class::cast).toList();
        assertThat(entries).extracting(javax.swing.JMenuItem::getMnemonic).filteredOn(key -> key != 0).doesNotHaveDuplicates();
        for (var entry : entries) {
            if (entry instanceof JMenu submenu) assertMnemonics(submenu);
        }
    }

    private static MainWindowActionSet actions() {
        Action action = action("x");
        return new MainWindowActionSet(
                action("New Connection"),
                action,
                action("Reconnect"),
                action,
                action("Copy"),
                action,
                action,
                action,
                action("Session Inspector"),
                action,
                action,
                action,
                action,
                action,
                action,
                action,
                action,
                action("Open Session"),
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
