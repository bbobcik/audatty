package cz.auderis.audatty.app.gui.shell;

import com.google.inject.Inject;

import javax.swing.Action;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JRadioButtonMenuItem;
import javax.swing.ButtonGroup;
import java.util.List;
import java.awt.event.KeyEvent;

/**
 * Builds the main application menu from shared actions.
 */
public final class MainMenuFactory {

    public record WorkspaceActions(Action overview, Action connections, Action statusBar,
                                   Action compact, Action manageProfiles, Action saveAs, Action sessionToolbar,
                                   Action terminalFullScreen, Action resetPositions) { }

    @Inject
    public MainMenuFactory() {
    }

    public void installNotificationActions(JMenuBar menuBar, Action watch, Action sessionSettings, Action defaults) {
        JMenu terminal = findMenu(menuBar, "Terminal");
        terminal.add(new JCheckBoxMenuItem(watch));
        terminal.add(new JMenuItem(sessionSettings));
        findMenu(menuBar, "Audatty").insert(new JMenuItem(defaults), 2);
    }

    public void installDesktopSudoActions(JMenuBar menuBar, Action setup, Action review, Action stop) {
        var terminal = findMenu(menuBar, "Terminal");
        terminal.add(new JMenuItem(setup));
        terminal.add(new JMenuItem(review));
        terminal.add(new JMenuItem(stop));
    }

    public void installTunnelOverview(JMenuBar menuBar, Action overview) {
        JMenu tools = findMenu(menuBar, "Tools");
        for (int index = 0; index < tools.getItemCount(); index++) {
            if (tools.getItem(index) instanceof JMenu item && "Diagnostics".equals(item.getText())) {
                item.add(new JMenuItem(overview));
                return;
            }
        }
        throw new IllegalStateException("Missing Diagnostics menu");
    }

    private static JMenu findMenu(JMenuBar menuBar, String name) {
        for (int index = 0; index < menuBar.getMenuCount(); index++) {
            JMenu menu = menuBar.getMenu(index);
            if (menu != null && menu.getText().equals(name)) return menu;
        }
        throw new IllegalStateException("Missing application menu " + name);
    }

    /**
     * Creates the main menu bar.
     */
    public JMenuBar create(
            MainWindowActionSet actions,
            Action findProfilesAction,
            Action manageTagsAction,
            Action editTagsAction,
            Action tagRelationshipsAction,
            Action tagTimeoutAction,
            Action renameGroupAction,
            Action moveGroupAction,
            Action removeGroupAction,
            Action fileInventoryAction,
            Action findAction,
            Action captureAction,
            JMenu terminalSelectionMenu,
            Action commandHistoryAction,
            Action environmentAction,
            Action probesAction,
            Action canaryProbesAction,
            Action tunnelAction,
            Action omniCommandAction,
            Action searchSessionsAction,
            Action saveWorkspaceAction,
            Action restoreWorkspaceAction,
            Action preferencesAction,
            Action focusConnectionTreeAction,
            Action diagnosticsAction,
            Action liveCommunicationAction,
            Action incidentEvidenceAction,
            Action mcpStatusAction,
            Action resetMcpAccessAction,
            Action credentialMigrationAction,
            Action hostPinsAction,
            Action aboutAction,
            Action exitAction,
            Action shortcutHelpAction,
            List<Action> presentationModes,
            Action serverSnippets,
            Action holdShell,
            WorkspaceActions workspace
    ) {
        var menuBar = new JMenuBar();
        var audatty = menu("Audatty", omniCommandAction, preferencesAction, exitAction);
        audatty.setMnemonic(KeyEvent.VK_A);
        var connections = menu("Connections", actions.openProfile(), actions.connect(), findProfilesAction, actions.editProfile());
        connections.setMnemonic(KeyEvent.VK_C);
        connections.addSeparator();
        connections.add(menu("Profiles and Groups", actions.addServer(), actions.addGroup(), actions.duplicateNode(),
                renameGroupAction, moveGroupAction, actions.moveUp(), actions.moveDown(), removeGroupAction, actions.removeProfile()));
        connections.add(menu("Tags", editTagsAction, manageTagsAction, tagRelationshipsAction, tagTimeoutAction));
        addItems(connections, environmentAction, fileInventoryAction);

        var terminal = menu("Terminal", actions.reconnect(), actions.disconnect(), actions.closeSession(),
                actions.sftp(), actions.detachSession());
        terminal.setMnemonic(KeyEvent.VK_T);
        terminal.addSeparator();
        addItems(terminal, actions.copy(), actions.paste());
        terminal.add(terminalSelectionMenu);
        addItems(terminal, findAction, searchSessionsAction, commandHistoryAction, captureAction);
        terminal.addSeparator();
        addItems(terminal, actions.commandEditor(), actions.inputSequences(),
                holdShell, serverSnippets, actions.sessionDiagnostics());
        terminal.add(new JCheckBoxMenuItem(actions.specialKeyMode()));

        var view = new JMenu("View");
        view.setMnemonic(KeyEvent.VK_V);
        addItems(view, workspace.overview());
        if (workspace.terminalFullScreen() != null) view.add(new JMenuItem(workspace.terminalFullScreen()));
        view.add(new JCheckBoxMenuItem(workspace.compact()));
        var panels = menu("Panels", focusConnectionTreeAction);
        for (Action action : List.of(workspace.connections(), workspace.statusBar(), workspace.sessionToolbar())) {
            panels.add(new JCheckBoxMenuItem(action));
        }
        view.add(panels);
        view.add(menu("Workspaces", restoreWorkspaceAction, saveWorkspaceAction, workspace.saveAs(), workspace.manageProfiles()));
        if (workspace.resetPositions() != null) view.add(new JMenuItem(workspace.resetPositions()));
        view.addSeparator();

        view.add(new JCheckBoxMenuItem(actions.presentationMode()));
        var keystrokes = new JMenu("Presentation Keystrokes");
        var choices = new ButtonGroup();
        for (Action mode : presentationModes) {
            var item = new JRadioButtonMenuItem(mode);
            choices.add(item);
            keystrokes.add(item);
        }
        view.add(keystrokes);
        var tools = menu("Tools", tunnelAction);
        tools.setMnemonic(KeyEvent.VK_O);
        tools.add(menu("Probes", probesAction, canaryProbesAction));
        tools.add(menu("Diagnostics", diagnosticsAction, liveCommunicationAction, incidentEvidenceAction));
        tools.add(menu("SSH Trust and Credentials", hostPinsAction, credentialMigrationAction));
        tools.add(menu("AI Access", mcpStatusAction, resetMcpAccessAction));
        var help = menu("Help", shortcutHelpAction, aboutAction);
        help.setMnemonic(KeyEvent.VK_H);
        for (JMenu group : new JMenu[]{audatty, connections, terminal, view, tools, help}) menuBar.add(group);
        return menuBar;
    }

    private static JMenu menu(String title, Action... actions) {
        var menu = new JMenu(title);
        addItems(menu, actions);
        return menu;
    }

    private static void addItems(JMenu menu, Action... actions) {
        for (Action action : actions) menu.add(new JMenuItem(action));
    }
}
