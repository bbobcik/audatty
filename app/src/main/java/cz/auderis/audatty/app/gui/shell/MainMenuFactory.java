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
        addItems(audatty, exitAction);
        var connections = menu("Connections", actions.openProfile(), actions.connect(), findProfilesAction);
        connections.setMnemonic(KeyEvent.VK_C);
        connections.addSeparator();
        addItems(connections, actions.editProfile());
        var organization = menu("Profiles and Groups", actions.addServer(), actions.addGroup(), actions.duplicateNode());
        organization.addSeparator();
        addItems(organization, renameGroupAction, moveGroupAction, actions.moveUp(), actions.moveDown());
        organization.addSeparator();
        addItems(organization, removeGroupAction, actions.removeProfile());
        connections.add(organization);
        connections.add(menu("Tags", editTagsAction, manageTagsAction, tagRelationshipsAction, tagTimeoutAction));
        connections.addSeparator();
        addItems(connections, environmentAction, fileInventoryAction);

        var session = menu("Session", actions.reconnect(), actions.disconnect(), actions.closeSession(), actions.detachSession());
        session.setMnemonic(KeyEvent.VK_S);
        session.addSeparator();
        addItems(session, actions.copy(), actions.paste());
        session.add(terminalSelectionMenu);
        session.add(menu("Find and Capture", findAction, commandHistoryAction, captureAction, searchSessionsAction));
        var input = menu("Shell and Input", actions.commandEditor(), actions.inputSequences(), holdShell, serverSnippets);
        input.add(new JCheckBoxMenuItem(actions.specialKeyMode()));
        session.add(input);
        session.addSeparator();
        addItems(session, actions.sftp());
        session.add(new JCheckBoxMenuItem(sessionActions.notifyMe()));
        addItems(session, sessionActions.settings());

        var view = new JMenu("View");
        view.setMnemonic(KeyEvent.VK_V);
        addItems(view, workspace.overview());
        if (workspace.terminalFullScreen() != null) view.add(new JMenuItem(workspace.terminalFullScreen()));
        view.add(new JCheckBoxMenuItem(workspace.compact()));
        view.add(new JMenuItem(workspace.fitColumns()));
        var panels = menu("Panels", focusConnectionTreeAction);
        for (Action action : List.of(workspace.connections(), workspace.statusBar(), workspace.sessionToolbar())) {
            panels.add(new JCheckBoxMenuItem(action));
        }
        view.add(panels);
        view.add(menu("Workspaces", restoreWorkspaceAction, saveWorkspaceAction, workspace.saveAs(), workspace.manageProfiles()));
        if (workspace.resetPositions() != null) view.add(new JMenuItem(workspace.resetPositions()));
        view.addSeparator();

        var presentation = new JMenu("Presentation");
        presentation.add(new JCheckBoxMenuItem(actions.presentationMode()));
        var keystrokes = new JMenu("Keystrokes");
        var choices = new ButtonGroup();
        for (Action mode : presentationModes) {
            var item = new JRadioButtonMenuItem(mode);
            choices.add(item);
            keystrokes.add(item);
        }
        presentation.add(keystrokes);
        view.add(presentation);
        var tools = menu("Tools", tunnelAction);
        tools.setMnemonic(KeyEvent.VK_T);
        tools.add(menu("Probes", probesAction, canaryProbesAction));
        var diagnostics = menu("Diagnostics", actions.sessionDiagnostics(), diagnosticsAction, liveCommunicationAction,
                sessionActions.tunnelOverview());
        diagnostics.addSeparator();
        addItems(diagnostics, incidentEvidenceAction);
        tools.add(diagnostics);
        tools.add(menu("SSH Trust and Credentials", hostPinsAction, credentialMigrationAction));
        tools.add(menu("AI Access", mcpStatusAction, resetMcpAccessAction));
        var help = menu("Help", shortcutHelpAction, aboutAction);
        help.setMnemonic(KeyEvent.VK_H);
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
