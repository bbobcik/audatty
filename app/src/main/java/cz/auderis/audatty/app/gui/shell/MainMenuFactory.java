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
import java.util.HashSet;
import java.awt.event.KeyEvent;

/**
 * Builds the main application menu from shared actions.
 */
public final class MainMenuFactory {

    public record WorkspaceActions(Action overview, Action connections, Action statusBar,
                                   Action compact, Action fitColumns, Action manageProfiles, Action saveAs, Action sessionToolbar,
                                   Action terminalFullScreen, Action resetPositions) { }
    public record SessionActions(Action notifyMe, Action settings, Action tunnelOverview) { }

    @Inject
    public MainMenuFactory() {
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
            WorkspaceActions workspace,
            SessionActions sessionActions
    ) {
        var menuBar = new JMenuBar();
        var audatty = menu("Audatty", omniCommandAction, preferencesAction);
        audatty.setMnemonic(KeyEvent.VK_A);
        audatty.addSeparator();
        addItems(audatty, restoreWorkspaceAction, saveWorkspaceAction, workspace.saveAs(), workspace.manageProfiles());
        audatty.addSeparator();
        addItems(audatty, exitAction);

        var connections = menu("Connections", actions.connect(), actions.openProfile(), findProfilesAction);
        connections.setMnemonic(KeyEvent.VK_C);
        connections.addSeparator();
        addItems(connections, actions.addServer(), actions.addGroup());
        connections.addSeparator();
        addItems(connections, actions.editProfile(), environmentAction, actions.duplicateNode());
        connections.add(menu("Organize", renameGroupAction, moveGroupAction, actions.moveUp(), actions.moveDown()));
        addItems(connections, actions.removeProfile(), removeGroupAction);
        connections.addSeparator();
        connections.add(menu("Tags", editTagsAction, manageTagsAction, tagRelationshipsAction, tagTimeoutAction));
        addItems(connections, fileInventoryAction);

        var session = menu("Session", actions.reconnect(), actions.disconnect(), actions.detachSession(), actions.closeSession());
        session.setMnemonic(KeyEvent.VK_S);
        session.addSeparator();
        addItems(session, actions.copy(), actions.paste());
        session.add(terminalSelectionMenu);
        session.addSeparator();
        addItems(session, findAction, commandHistoryAction, captureAction, searchSessionsAction);
        session.addSeparator();
        addItems(session, actions.commandEditor(), actions.inputSequences(), actions.sftp());
        var shell = menu("Shell", holdShell);
        shell.add(new JCheckBoxMenuItem(actions.specialKeyMode()));
        addItems(shell, serverSnippets);
        session.add(shell);
        session.addSeparator();
        addItems(session, actions.sessionDiagnostics());
        session.add(new JCheckBoxMenuItem(sessionActions.notifyMe()));
        addItems(session, sessionActions.settings());

        var view = menu("View", workspace.overview(), focusConnectionTreeAction);
        view.setMnemonic(KeyEvent.VK_V);
        view.addSeparator();
        if (workspace.terminalFullScreen() != null) addItems(view, workspace.terminalFullScreen());
        view.add(new JCheckBoxMenuItem(actions.presentationMode()));
        var keystrokes = new JMenu("Presentation Keystrokes");
        var choices = new ButtonGroup();
        for (Action mode : presentationModes) {
            var item = new JRadioButtonMenuItem(mode);
            choices.add(item);
            keystrokes.add(item);
        }
        view.add(keystrokes);
        view.add(new JCheckBoxMenuItem(workspace.compact()));
        addItems(view, workspace.fitColumns());
        view.addSeparator();
        for (Action action : List.of(workspace.connections(), workspace.statusBar(), workspace.sessionToolbar())) {
            view.add(new JCheckBoxMenuItem(action));
        }
        if (workspace.resetPositions() != null) {
            view.addSeparator();
            addItems(view, workspace.resetPositions());
        }

        var tools = menu("Tools", tunnelAction, sessionActions.tunnelOverview());
        tools.setMnemonic(KeyEvent.VK_T);
        tools.addSeparator();
        addItems(tools, probesAction, canaryProbesAction);
        tools.addSeparator();
        addItems(tools, hostPinsAction, credentialMigrationAction);
        tools.addSeparator();
        addItems(tools, mcpStatusAction, resetMcpAccessAction);
        tools.addSeparator();
        addItems(tools, liveCommunicationAction, incidentEvidenceAction);

        var help = menu("Help", shortcutHelpAction, diagnosticsAction);
        help.setMnemonic(KeyEvent.VK_H);
        help.addSeparator();
        addItems(help, aboutAction);
        for (JMenu group : new JMenu[]{audatty, connections, session, view, tools, help}) {
            assignMnemonics(group);
            menuBar.add(group);
        }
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

    static void assignMnemonics(JMenu menu) {
        var items = java.util.Arrays.stream(menu.getMenuComponents()).filter(JMenuItem.class::isInstance)
                .map(JMenuItem.class::cast).toList();
        var used = new HashSet<Integer>();
        for (var item : items) {
            String text = item.getText();
            if (text == null || text.isBlank()) continue;
            int initial = Character.toUpperCase(text.charAt(0));
            if (initial >= 'A' && initial <= 'Z' && used.add(initial)) item.setMnemonic(initial);
        }
        for (var item : items) {
            String text = item.getText();
            if (item.getMnemonic() == 0 && text != null) {
                text.chars().map(Character::toUpperCase).filter(key -> key >= 'A' && key <= 'Z')
                        .filter(used::add).findFirst().ifPresent(item::setMnemonic);
            }
            if (item instanceof JMenu submenu) assignMnemonics(submenu);
        }
    }
}
