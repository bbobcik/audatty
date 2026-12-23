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
    public record SessionActions(Action notifyMe, Action settings, Action tunnelOverview, Action safetyNet) { }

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
            Action detectPlatformAction,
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
            Action helpAction,
            Action shortcutHelpAction,
            List<Action> presentationModes,
            Action serverSnippets,
            Action holdShell,
            WorkspaceActions workspace,
            SessionActions sessionActions
    ) {
        identify(findProfilesAction, "connection.find");
        identify(manageTagsAction, "tags.manage");
        identify(editTagsAction, "tags.edit");
        identify(tagRelationshipsAction, "tags.relationships");
        identify(tagTimeoutAction, "tags.copy-timeout");
        identify(detectPlatformAction, "tags.detect-platform");
        identify(renameGroupAction, "connection.rename-group");
        identify(moveGroupAction, "connection.move-group");
        identify(removeGroupAction, "connection.remove-group");
        identify(fileInventoryAction, "connection.file-inventory");
        identify(findAction, "terminal.find");
        identify(captureAction, "terminal.capture");
        identify(commandHistoryAction, "terminal.history");
        identify(environmentAction, "connection.environment");
        identify(probesAction, "probes.connection");
        identify(canaryProbesAction, "probes.canary");
        identify(tunnelAction, "tunnels.named");
        identify(omniCommandAction, "app.omni");
        identify(searchSessionsAction, "session.search");
        identify(saveWorkspaceAction, "workspace.save");
        identify(restoreWorkspaceAction, "workspace.open");
        identify(preferencesAction, "application.preferences");
        identify(focusConnectionTreeAction, "connection.focus-tree");
        identify(diagnosticsAction, "help.log");
        identify(liveCommunicationAction, "diagnostics.live");
        identify(incidentEvidenceAction, "diagnostics.evidence");
        identify(mcpStatusAction, "ai.status");
        identify(resetMcpAccessAction, "ai.reset");
        identify(credentialMigrationAction, "trust.credential-migration");
        identify(hostPinsAction, "trust.host-pins");
        identify(aboutAction, "help.about");
        identify(exitAction, "application.exit");
        identify(helpAction, "help.contents");
        identify(shortcutHelpAction, "help.shortcuts");
        identify(serverSnippets, "shell.snippets");
        identify(holdShell, "shell.hold");
        identify(actions.connect(), "connection.new");
        identify(actions.openProfile(), "connection.open");
        identify(actions.addServer(), "connection.add-profile");
        identify(actions.addGroup(), "connection.add-group");
        identify(actions.editProfile(), "connection.edit-profile");
        identify(actions.duplicateNode(), "connection.duplicate");
        identify(actions.moveUp(), "connection.move-up");
        identify(actions.moveDown(), "connection.move-down");
        identify(actions.removeProfile(), "connection.remove-profile");
        identify(actions.reconnect(), "connection.reconnect");
        identify(actions.disconnect(), "connection.disconnect");
        identify(actions.detachSession(), "session.window");
        identify(actions.closeSession(), "session.close");
        identify(actions.copy(), "terminal.copy");
        identify(actions.paste(), "terminal.paste");
        identify(actions.commandEditor(), "session.editor");
        identify(actions.inputSequences(), "session.inputSequences");
        identify(actions.sftp(), "session.sftp");
        identify(actions.specialKeyMode(), "terminal.special-keys");
        identify(actions.sessionDiagnostics(), "session.inspector");
        identify(sessionActions.notifyMe(), "session.notify");
        identify(sessionActions.settings(), "session.settings");
        identify(sessionActions.tunnelOverview(), "tunnels.overview");
        identify(sessionActions.safetyNet(), "session.safety-net");
        identify(workspace.overview(), "session.overview");
        identify(workspace.terminalFullScreen(), "view.full-screen");
        identify(actions.presentationMode(), "view.presentation");
        identify(workspace.compact(), "workspace.compact");
        identify(workspace.fitColumns(), "view.fit-columns");
        identify(workspace.connections(), "view.connections");
        identify(workspace.statusBar(), "view.status-bar");
        identify(workspace.sessionToolbar(), "view.session-toolbar");
        identify(workspace.resetPositions(), "view.reset-positions");
        identify(workspace.saveAs(), "workspace.save-as");
        identify(workspace.manageProfiles(), "workspace.manage");
        for (Action mode : presentationModes) identify(mode, "view.keystrokes." + presentationModes.indexOf(mode));
        MenuCommands.identify(terminalSelectionMenu, "terminal.selection");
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
        var organize = menu("Organize", renameGroupAction, moveGroupAction, actions.moveUp(), actions.moveDown());
        MenuCommands.identify(organize, "connection.organize");
        connections.add(organize);
        addItems(connections, actions.removeProfile(), removeGroupAction);
        connections.addSeparator();
        var tags = menu("Tags", editTagsAction, manageTagsAction, tagRelationshipsAction, tagTimeoutAction,
                detectPlatformAction);
        MenuCommands.identify(tags, "tags.menu");
        connections.add(tags);
        addItems(connections, fileInventoryAction);

        var session = menu("Session", actions.reconnect(), actions.disconnect(), actions.detachSession(), actions.closeSession());
        session.setMnemonic(KeyEvent.VK_S);
        session.addSeparator();
        addItems(session, actions.copy(), actions.paste());
        session.add(terminalSelectionMenu);
        session.addSeparator();
        addItems(session, findAction, commandHistoryAction, captureAction, searchSessionsAction);
        session.addSeparator();
        addItems(session, actions.commandEditor(), actions.inputSequences(), actions.sftp(), sessionActions.safetyNet());
        var shell = menu("Shell", holdShell);
        MenuCommands.identify(shell, "shell.menu");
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
        MenuCommands.identify(keystrokes, "view.keystrokes");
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

        var help = menu("Help", helpAction, shortcutHelpAction, diagnosticsAction);
        help.setMnemonic(KeyEvent.VK_H);
        help.addSeparator();
        addItems(help, aboutAction);
        for (JMenu group : new JMenu[]{audatty, connections, session, view, tools, help}) {
            assignMnemonics(group);
            menuBar.add(group);
        }
        return menuBar;
    }

    private static void identify(Action action, String id) {
        if (action != null) MenuCommands.identify(action, id);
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
