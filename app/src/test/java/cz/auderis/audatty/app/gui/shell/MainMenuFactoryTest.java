package cz.auderis.audatty.app.gui.shell;


import javax.swing.AbstractAction;
import javax.swing.Action;
import javax.swing.JMenu;
import javax.swing.JMenuBar;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides main menu factory test behavior for shell GUI code.
 */
class MainMenuFactoryTest {

    @org.junit.jupiter.api.Test
    void shouldExposeTasksUnderStableMenus() {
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
                action("Detect Platform"),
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
                action("Application Log"),
                action("Live Communication"),
                action("Export Incident Evidence"),
                action("AI Access Status"),
                action("Reset AI Access"),
                action("Credential Migration"),
                action("SSH Host Pins"),
                action("About Audatty"),
                action("Exit"),
                action("Audatty Help"),
                action("Keyboard Shortcuts"),
                java.util.List.of(),
                action("Target Server Snippets"),
                action("Hold Shell"),
                new MainMenuFactory.WorkspaceActions(action("Session Overview"), action("Connections panel"),
                        action("Status bar"), action("Compact Mode"), action("Fit 80 Columns"),
                        action("Manage Workspaces"), action("Save Workspace As"), action("Session Toolbar"), null,
                        action("Reset Window Positions")),
                new MainMenuFactory.SessionActions(action("Notify Me"), action("Session Settings"), action("Tunnel Overview"),
                        action("Lockout Safety Net")));

        // Then
        assertThat(java.util.stream.IntStream.range(0, menuBar.getMenuCount())
                .mapToObj(index -> menuBar.getMenu(index).getText()))
                .containsExactly("Audatty", "Connections", "Session", "View", "Tools", "Help");
        assertThat(java.util.stream.IntStream.range(0, menuBar.getMenuCount())
                .mapToObj(index -> menuBar.getMenu(index).getMnemonic()))
                .containsExactly((int) 'A', (int) 'C', (int) 'S', (int) 'V', (int) 'T', (int) 'H');
        assertThat(java.util.stream.IntStream.range(0, menuBar.getMenuCount())
                .mapToObj(index -> outline(menuBar.getMenu(index))).collect(java.util.stream.Collectors.joining("\n")))
                .isEqualTo("""
                        Omni-command, Application Preferences | Open Workspace, Save Workspace, Save Workspace As, Manage Workspaces | Exit
                        New Connection, Open Session, Find Saved Connections | Add Profile, Add Group \
                        | Edit Profile, Set Profile Environment, Duplicate, Organize[Rename Group, Move to Group, Move Up, Move Down], \
                        Remove Profile, Remove Group | Tags[Edit Selected Tags, Manage Connection Tags, Tag Relationships, \
                        Copy Shell Timeout to Tagged Profiles, Detect Platform], File Inventory
                        Reconnect, Disconnect, Separate Window, Close Session | Copy, Paste, Selection[] \
                        | Find in Terminal, Command History, Capture Terminal, Find Across Sessions \
                        | Command Editor, Input Sequences, Open SFTP, Lockout Safety Net, Shell[Hold Shell, Special Keys, Target Server Snippets] \
                        | Session Inspector, Notify Me, Session Settings
                        Session Overview, Focus Connection Tree | Presentation Mode, Presentation Keystrokes[], Compact Mode, Fit 80 Columns \
                        | Connections panel, Status bar, Session Toolbar | Reset Window Positions
                        Named Tunnels, Tunnel Overview | Connection Probes, Canary Probes | SSH Host Pins, Credential Migration \
                        | AI Access Status, Reset AI Access | Live Communication, Export Incident Evidence
                        Audatty Help, Keyboard Shortcuts, Application Log | About Audatty""");
        for (int index = 0; index < menuBar.getMenuCount(); index++) assertMnemonics(menuBar.getMenu(index));
    }

    /** Writes the items of a menu, with separators as bars and submenus in brackets. */
    private static String outline(JMenu menu) {
        return java.util.Arrays.stream(menu.getMenuComponents())
                .map(component -> component instanceof JMenu submenu ? submenu.getText() + "[" + outline(submenu) + "]"
                        : component instanceof javax.swing.JMenuItem item ? item.getText() : "|")
                .collect(java.util.stream.Collectors.joining(", ")).replace(", |, ", " | ");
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
        return new MainWindowActionSet(
                action("New Connection"), action("Disconnect"), action("Reconnect"), action("Close Session"),
                action("Copy"), action("Paste"), action("Command Editor"), action("Input Sequences"), action("Session Inspector"),
                action("Special Keys"), action("Presentation Mode"), action("Add Group"), action("Add Profile"),
                action("Duplicate"), action("Move Up"), action("Move Down"), action("Delete"),
                action("Open Session"), action("Edit Profile"), action("Open SFTP"), action("Remove Profile"),
                action("Separate Window"));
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
