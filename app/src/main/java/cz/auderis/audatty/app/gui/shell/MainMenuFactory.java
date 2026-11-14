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

/**
 * Builds the main application menu from shared actions.
 */
public final class MainMenuFactory {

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
            Action renameGroupAction,
            Action moveGroupAction,
            Action removeGroupAction,
            Action fileInventoryAction,
            Action findAction,
            Action captureAction,
            Action commandHistoryAction,
            Action environmentAction,
            Action probesAction,
            Action canaryProbesAction,
            Action tunnelAction,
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
            Action... viewActions
    ) {
        var menuBar = new JMenuBar();
        var audatty = menu("Audatty", preferencesAction, exitAction);
        var connections = menu("Connections", findProfilesAction, actions.connect(), actions.openProfile(), actions.editProfile(),
                fileInventoryAction, actions.addGroup(), renameGroupAction, moveGroupAction, removeGroupAction,
                actions.addServer(), actions.removeProfile(), actions.duplicateNode(), actions.moveUp(), actions.moveDown(),
                environmentAction, manageTagsAction, editTagsAction, tagRelationshipsAction);
        connections.addSeparator();
        connections.add(new JMenuItem(saveWorkspaceAction));
        connections.add(new JMenuItem(restoreWorkspaceAction));

        var session = menu("Session", actions.disconnect(), actions.reconnect(), actions.closeSession(), actions.detachSession(), actions.sftp(),
                actions.sessionDiagnostics(), actions.commandEditor(), actions.inputSequences(), actions.sensitiveInput());
        session.addSeparator();
        addItems(session, actions.copy(), actions.paste(), captureAction, commandHistoryAction);
        session.add(new JCheckBoxMenuItem(actions.specialKeyMode()));

        var view = menu("View", focusConnectionTreeAction, findAction, searchSessionsAction);
        view.add(new JCheckBoxMenuItem(actions.presentationMode()));
        var keystrokes = new JMenu("Presentation Keystrokes");
        var choices = new ButtonGroup();
        for (Action mode : presentationModes) {
            var item = new JRadioButtonMenuItem(mode);
            choices.add(item);
            keystrokes.add(item);
        }
        view.add(keystrokes);
        for (Action action : viewActions) {
            view.add(action.getValue(Action.SELECTED_KEY) == null ? new JMenuItem(action) : new JCheckBoxMenuItem(action));
        }
        var tools = menu("Tools", probesAction, canaryProbesAction, tunnelAction, diagnosticsAction, liveCommunicationAction,
                incidentEvidenceAction, hostPinsAction, credentialMigrationAction, mcpStatusAction, resetMcpAccessAction);
        var help = menu("Help", aboutAction, shortcutHelpAction);
        for (JMenu group : new JMenu[]{audatty, connections, session, view, tools, help}) menuBar.add(group);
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
