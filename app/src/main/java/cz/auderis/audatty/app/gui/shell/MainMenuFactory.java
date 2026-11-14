package cz.auderis.audatty.app.gui.shell;

import com.google.inject.Inject;

import javax.swing.Action;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;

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
            Action exitAction
    ) {
        JMenuBar menuBar = new JMenuBar();

        JMenu connection = new JMenu("Connection");
        connection.add(new JMenuItem(findProfilesAction));
        connection.add(new JMenuItem(actions.connect()));
        connection.add(new JMenuItem(actions.disconnect()));
        connection.add(new JMenuItem(actions.reconnect()));
        connection.add(new JMenuItem(actions.closeSession()));
        connection.add(new JMenuItem(environmentAction));
        connection.add(new JMenuItem(probesAction));
        connection.add(new JMenuItem(canaryProbesAction));
        connection.add(new JMenuItem(tunnelAction));
        connection.addSeparator();
        connection.add(new JMenuItem(actions.addGroup()));
        connection.add(new JMenuItem(renameGroupAction));
        connection.add(new JMenuItem(moveGroupAction));
        connection.add(new JMenuItem(removeGroupAction));
        connection.add(new JMenuItem(fileInventoryAction));
        connection.add(new JMenuItem(editTagsAction));
        connection.add(new JMenuItem(actions.addServer()));
        connection.add(new JMenuItem(actions.duplicateNode()));
        connection.add(new JMenuItem(actions.moveUp()));
        connection.add(new JMenuItem(actions.moveDown()));
        connection.addSeparator();
        connection.add(new JMenuItem(exitAction));

        JMenu terminal = new JMenu("Terminal");
        terminal.add(new JMenuItem(actions.copy()));
        terminal.add(new JMenuItem(captureAction));
        terminal.add(new JMenuItem(commandHistoryAction));
        terminal.add(new JMenuItem(actions.paste()));
        terminal.add(new JMenuItem(findAction));
        terminal.add(new JMenuItem(searchSessionsAction));
        terminal.add(new JMenuItem(actions.commandEditor()));
        terminal.add(new JMenuItem(actions.inputSequences()));
        terminal.add(new JMenuItem(actions.sensitiveInput()));
        terminal.add(new JMenuItem(actions.sessionDiagnostics()));
        terminal.addSeparator();
        terminal.add(new JCheckBoxMenuItem(actions.specialKeyMode()));

        JMenu view = new JMenu("View");
        view.add(new JMenuItem(preferencesAction));
        view.add(new JMenuItem(manageTagsAction));
        view.add(new JMenuItem(tagRelationshipsAction));
        view.add(new JMenuItem(focusConnectionTreeAction));
        view.add(new JMenuItem(saveWorkspaceAction));
        view.add(new JMenuItem(restoreWorkspaceAction));
        view.add(new JCheckBoxMenuItem(actions.presentationMode()));

        JMenu diagnostics = new JMenu("Diagnostics");
        diagnostics.add(new JMenuItem(diagnosticsAction));
        diagnostics.add(new JMenuItem(liveCommunicationAction));
        diagnostics.add(new JMenuItem(incidentEvidenceAction));

        JMenu help = new JMenu("Help");
        help.add(diagnostics);
        help.add(new JMenuItem(mcpStatusAction));
        help.add(new JMenuItem(resetMcpAccessAction));
        help.add(new JMenuItem(credentialMigrationAction));
        help.add(new JMenuItem(hostPinsAction));
        help.add(new JMenuItem(aboutAction));

        menuBar.add(connection);
        menuBar.add(terminal);
        menuBar.add(view);
        menuBar.add(help);
        return menuBar;
    }
}
