package cz.auderis.audatty.app;

import cz.auderis.audatty.app.diagnostics.UserDiagnostic;
import cz.auderis.audatty.app.gui.WorkspaceIcon;
import cz.auderis.audatty.app.gui.connection.ConnectionNodeKey;
import cz.auderis.audatty.app.gui.connection.GroupNode;
import cz.auderis.audatty.app.gui.connection.ServerNode;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.app.gui.editor.ServerSnippets;
import cz.auderis.audatty.app.gui.mcp.McpDesktopControls;
import cz.auderis.audatty.app.gui.presentation.PresentationWindow;
import cz.auderis.audatty.app.gui.session.ActiveSessionNode;
import cz.auderis.audatty.app.gui.session.DesktopChrome;
import cz.auderis.audatty.app.gui.session.SavedConnectionDesktopFlow;
import cz.auderis.audatty.app.gui.session.SessionSearchDialog;
import cz.auderis.audatty.app.gui.session.SessionWorkspace;
import cz.auderis.audatty.app.gui.shell.DetachedSessionWindow;
import cz.auderis.audatty.app.gui.shell.MainMenuFactory;
import cz.auderis.audatty.app.gui.shell.MainWindowActionSet;
import cz.auderis.audatty.app.gui.shell.MainWindowKeyBindings;
import cz.auderis.audatty.app.gui.shell.MainWindowShellPanel;
import cz.auderis.audatty.app.gui.workspace.DesktopWorkspaceLayouts;
import cz.auderis.audatty.app.launch.ConnectionOpenIntent;
import cz.auderis.audatty.app.mcp.AppMcpSessionRegistry;
import cz.auderis.audatty.app.gui.sftp.DesktopTransfers;
import cz.auderis.audatty.app.gui.help.HelpDesktop;
import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.settings.ApplicationSettingsStore;
import cz.auderis.audatty.settings.UiLayoutSettings;
import cz.auderis.audatty.settings.WindowPlacement;
import cz.auderis.audatty.ssh.hostkey.KnownHostsStore;
import cz.auderis.audatty.terminal.swing.PresentationKeystrokeMode;
import java.awt.Component;
import java.awt.Font;
import java.awt.KeyboardFocusManager;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import javax.swing.AbstractAction;
import javax.swing.Action;
import javax.swing.JFrame;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import javax.swing.tree.DefaultMutableTreeNode;

/** Owns desktop action instances, keyboard reservation, menu installation, and action availability. */
final class DesktopMenuActions {
    interface Desktop {
        DesktopSafetyNets safetyNets();
        void showPreferencesDialog(JFrame frame);
        void focusConnectionTree(JFrame frame);
        ConnectionOrganizationDesktop organizationDesktop();
        void editSelectedConnectionTags(JFrame frame);
        void copyTimeoutToTag(JFrame frame);
        void renameConnectionGroup(JFrame frame);
        void moveConnectionItem(JFrame frame);
        void removeConnectionGroup(JFrame frame);
        void showFileInventory(JFrame frame);
        void chooseEnvironment(JFrame frame);
        void showConnectionProbes(JFrame frame);
        void showCanaryProbes(JFrame frame);
        void detectPlatform(JFrame frame);
        void showNamedTunnels(JFrame frame);
        boolean activateSession(ActiveSessionNode session, boolean focus);
        void showDiagnostics(JFrame frame);
        void showLiveCommunication(JFrame frame);
        McpDesktopControls mcpDesktopControls();
        void resetMcpAccess(JFrame frame);
        void requestExit();
        void toggleSessionAttention(ActiveSessionNode session);
        void showSessionSettings(ActiveSessionNode session);
        void showTunnelOverview(JFrame frame);
        HelpDesktop help();
        void showConnectFlow(JFrame frame);
        Optional<Object> selectedUserObject();
        ConnectionNodeKey connectionNodeKey(Object value);
        SavedConnectionDesktopFlow savedConnections();
        void editSavedConnection(JFrame frame, ConnectionNodeKey key);
        Optional<DefaultMutableTreeNode> selectedTreeNode();
        void removeProfile(JFrame frame, DefaultMutableTreeNode row, ServerNode server);
        Optional<ActiveSessionNode> selectedSession();
        DesktopTransfers transfers();
        boolean detachSession(ActiveSessionNode session, WindowPlacement placement, boolean focus);
        void disconnectSelectedSession();
        void requestDisconnectSession(Window owner, ActiveSessionNode session);
        void reconnectSelectedSession();
        void closeSelectedSession(JFrame frame);
        void showTerminalCapture(ActiveSessionNode session);
        Font fixedWidthFont();
        InputSequenceDesktop inputSequences();
        void showServerSnippet(JFrame frame, ActiveSessionNode session, ServerSnippets.Task task);
        void showSessionDiagnostics(JFrame frame);
        void showIncidentEvidence(JFrame frame);
        void togglePresentationMode();
        void setPresentationKeystrokeMode(PresentationKeystrokeMode mode);
        void addGroup(JFrame frame);
        void addServer(JFrame frame);
        void duplicateSelectedNode(JFrame frame);
        void moveSelectedNode(JFrame frame, int direction);
        void deleteSelectedNode(JFrame frame);
        void updateStatus(ActiveSessionNode session);
        Optional<ServerNode> profileFor(Object value);
        Optional<UserDiagnostic> sessionSftpBlocker(ActiveSessionNode session);
        Optional<DefaultMutableTreeNode> selectedGroupTreeNode();
        boolean canCopyVirtualProfile(ServerNode server);
        boolean isProtectedRootNode(DefaultMutableTreeNode node);
        boolean canArmAttention(ActiveSessionNode session);
        DesktopChrome chrome();
        MainWindowShellPanel shellPanel();
        DesktopSessionInteraction interaction();
        DesktopWorkspaceLayouts workspace();
        SessionWorkspace sessions();
        JFrame mainFrame();
        void reconnectOrRetry(ActiveSessionNode session);
        void showSessionDiagnostics(Window owner, ActiveSessionNode session);
        boolean acceptsSessions();
        ApplicationSettings settings();
        boolean removalPending(ServerNode server);
        void problem(Component owner, String operation, String reason, String recovery);
    }

    private final MainMenuFactory mainMenuFactory;
    private final ApplicationSettingsStore settingsStore;
    private final KnownHostsStore knownHosts;
    private final AppMcpSessionRegistry mcpSessionRegistry;
    private final Desktop desktop;
    private Action connectAction;
    private Action openProfileAction;
    private Action editProfileAction;
    private Action removeProfileAction;
    private Action sftpAction;
    private Action detachSessionAction;
    private Action disconnectAction;
    private Action reconnectAction;
    private Action closeSessionAction;
    private Action sessionAttentionAction;
    private Action sessionSettingsAction;
    private Action copyAction;
    private Action captureAction;
    private Action commandHistoryAction;
    private Action pasteAction;
    private Action findAction;
    private Action commandEditorAction;
    private Action inputSequencesAction;
    private Action sessionDiagnosticsAction;
    private Action incidentEvidenceAction;
    private Action specialKeyModeAction;
    private Action presentationModeAction;
    private Action addGroupAction;
    private Action addServerAction;
    private Action duplicateNodeAction;
    private Action moveUpAction;
    private Action moveDownAction;
    private Action deleteNodeAction;
    private Action liveCommunicationAction;
    private Action renameGroupAction;
    private Action moveGroupAction;
    private Action removeGroupAction;
    private Action environmentAction;
    private Action probesAction;
    private Action detectPlatformAction;
    private MainWindowActionSet actionSet;
    private Action managerVisibilityAction;
    private Action detailedStatusVisibilityAction;
    private Action sessionToolbarVisibilityAction;
    private Action serverSnippetsAction;
    private Action holdShellAction;
    private Action safetyNetAction;
    private Action fitColumnsAction;
    private Action compactModeAction;
    private Action terminalFullScreenAction;
    private Action settingsAction;
    private Action overviewAction;
    private Action findProfilesAction;
    private final Map<PresentationKeystrokeMode, Action> presentationModeActions =
            new java.util.EnumMap<>(PresentationKeystrokeMode.class);

    DesktopMenuActions(MainMenuFactory mainMenuFactory, ApplicationSettingsStore settingsStore,
                       KnownHostsStore knownHosts, AppMcpSessionRegistry mcpSessionRegistry, Desktop desktop) {
        this.mainMenuFactory = mainMenuFactory;
        this.settingsStore = settingsStore;
        this.knownHosts = knownHosts;
        this.mcpSessionRegistry = mcpSessionRegistry;
        this.desktop = desktop;
    }

    Action connectAction() { return connectAction; }
    Action specialKeyModeAction() { return specialKeyModeAction; }
    Action presentationModeAction() { return presentationModeAction; }
    MainWindowActionSet actionSet() { return actionSet; }
    Action managerVisibilityAction() { return managerVisibilityAction; }
    Action detailedStatusVisibilityAction() { return detailedStatusVisibilityAction; }
    Action sessionToolbarVisibilityAction() { return sessionToolbarVisibilityAction; }
    Action holdShellAction() { return holdShellAction; }
    Action compactModeAction() { return compactModeAction; }
    Action settingsAction() { return settingsAction; }
    Action overviewAction() { return overviewAction; }
    Action findProfilesAction() { return findProfilesAction; }
    Map<PresentationKeystrokeMode, Action> presentationModeActions() { return presentationModeActions; }

    JMenuBar menuBar(JFrame frame) {
        ensureActions(frame);
        settingsAction = action("Settings…", () -> desktop.showPreferencesDialog(frame));
        final Action focusTreeAction = workspaceAction("Focus Connection Tree", () -> desktop.focusConnectionTree(frame));
        overviewAction = workspaceAction("Session Overview…", () -> desktop.interaction().showSessionOverview(frame));
        managerVisibilityAction = workspaceToggle("Connections", () -> desktop.chrome().change(prior ->
                new UiLayoutSettings.ChromeVisibility(!desktop.shellPanel().chromeVisibility().manager(), prior.detailedStatus(), prior.sessionToolbar())));
        detailedStatusVisibilityAction = workspaceToggle("Status Bar", () -> desktop.chrome().change(prior ->
                new UiLayoutSettings.ChromeVisibility(prior.manager(), !desktop.shellPanel().chromeVisibility().detailedStatus(), prior.sessionToolbar())));
        sessionToolbarVisibilityAction = workspaceToggle("Session Toolbar", () -> desktop.chrome().change(prior ->
                new UiLayoutSettings.ChromeVisibility(prior.manager(), prior.detailedStatus(), !desktop.shellPanel().chromeVisibility().sessionToolbar())));
        fitColumnsAction = workspaceAction("Fit 80 Columns", () -> desktop.sessions().committedSession().ifPresent(session -> {
            var terminal = session.terminalPanel();
            if (!terminal.isShowing() || javax.swing.SwingUtilities.getWindowAncestor(terminal) != frame) return;
            desktop.shellPanel().fitTerminal(terminal.widthForColumns(80) - terminal.getWidth());
            frame.validate();
            int available = terminal.estimateTerminalSize().columns();
            if (available < 80) {
                cz.auderis.audatty.app.gui.dialog.ResizableOptionPane.showMessageDialog(frame,
                        "The terminal fits " + available + " columns at this font size. Widen the window or use Terminal Full Screen.",
                        "Fit 80 Columns", javax.swing.JOptionPane.INFORMATION_MESSAGE);
            }
        }));
        compactModeAction = workspaceToggle("Compact Mode", () -> desktop.chrome().toggleCompact());
        terminalFullScreenAction = workspaceAction("Terminal Full Screen",
                () -> desktop.interaction().toggleTerminalFullScreen(frame, desktop.selectedSession().orElse(null)));
        findProfilesAction = action("Find Saved Connections…", () -> desktop.organizationDesktop().showConnectionInventory(frame));
        settingsAction.putValue(Action.SMALL_ICON, cz.auderis.audatty.app.gui.WorkspaceIcon.SETTINGS);
        overviewAction.putValue(Action.SMALL_ICON, cz.auderis.audatty.app.gui.WorkspaceIcon.OVERVIEW);
        managerVisibilityAction.putValue(Action.SMALL_ICON, cz.auderis.audatty.app.gui.WorkspaceIcon.CONNECTIONS);
        compactModeAction.putValue(Action.SMALL_ICON, cz.auderis.audatty.app.gui.WorkspaceIcon.FOCUS);
        findProfilesAction.putValue(Action.SMALL_ICON, cz.auderis.audatty.app.gui.WorkspaceIcon.FIND);
        final Action manageTagsAction = action("Manage Connection Tags…", () -> desktop.organizationDesktop().manageConnectionTags(frame, frame));
        final Action editTagsAction = action("Edit Selected Tags…", () -> desktop.editSelectedConnectionTags(frame));
        final Action tagRelationshipsAction = action("Tag Relationships…", () -> desktop.organizationDesktop().manageTagRelationships(frame));
        final Action tagTimeoutAction = action("Copy Shell Timeout to Tagged Profiles…", () -> desktop.copyTimeoutToTag(frame));
        renameGroupAction = action("Rename Group…", () -> desktop.renameConnectionGroup(frame));
        moveGroupAction = action("Move to Group…", () -> desktop.moveConnectionItem(frame));
        removeGroupAction = action("Remove Group…", () -> desktop.removeConnectionGroup(frame));
        final Action fileInventoryAction = action("File Inventory…", () -> desktop.showFileInventory(frame));
        findProfilesAction.putValue(Action.ACCELERATOR_KEY,
                javax.swing.KeyStroke.getKeyStroke(KeyEvent.VK_P, InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK));
        environmentAction = action("Set Profile Environment…", () -> desktop.chooseEnvironment(frame));
        probesAction = action("Connection Probes…", () -> desktop.showConnectionProbes(frame));
        final Action canaryProbesAction = action("Canary Probes…", () -> desktop.showCanaryProbes(frame));
        detectPlatformAction = action("Detect Platform…", () -> desktop.detectPlatform(frame));
        final Action tunnelAction = action("Named Tunnels…", () -> desktop.showNamedTunnels(frame));
        final Action searchSessionsAction = action("Find Across Sessions…", () -> SessionSearchDialog.show(
                frame, () -> desktop.sessions().sessions(), session -> desktop.activateSession(session, true)));
        final Action saveWorkspaceAction = action("Save Workspace…", () -> desktop.workspace().saveWorkspace(frame));
        final Action restoreWorkspaceAction = action("Open Workspace…", () -> desktop.workspace().choose(frame, false));
        final Action manageWorkspaceAction = action("Manage Workspaces…", () -> desktop.workspace().choose(frame, true));
        final Action saveWorkspaceAsAction = action("Save Workspace As…", () -> desktop.workspace().saveWorkspaceAs(frame));
        final Action resetPositions = action("Reset Window Positions", desktop.workspace()::resetWindowPositions);
        resetPositions.putValue(Action.ACCELERATOR_KEY, javax.swing.KeyStroke.getKeyStroke(KeyEvent.VK_F12,
                InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK));
        final Action diagnosticsAction = action("Application Log…", () -> desktop.showDiagnostics(frame));
        liveCommunicationAction = action("Live Communication…", () -> desktop.showLiveCommunication(frame));
        final Action mcpStatusAction = action("AI Access Status…", () -> desktop.mcpDesktopControls().showMcpStatus(frame));
        final Action resetAccessAction = action("Reset AI Access", () -> desktop.resetMcpAccess(frame));
        final Action aboutAction = action("About Audatty", () -> ResizableOptionPane.showMessageDialog(
                frame, AboutPanel.create(() -> desktop.help().open("ref.licenses")), "About", JOptionPane.PLAIN_MESSAGE));
        final Action exitAction = action("Exit", desktop::requestExit);
        MainWindowKeyBindings.installDefaults(frame, actionSet, settingsAction, focusTreeAction, exitAction);
        MainWindowKeyBindings.bindWorkspaceCommand(frame, "session.overview", KeyEvent.VK_O, overviewAction);
        MainWindowKeyBindings.bindWorkspaceCommand(frame, "workspace.compact", KeyEvent.VK_M, compactModeAction);
        sessionAttentionAction = action("Notify Me", () -> desktop.selectedSession().ifPresent(desktop::toggleSessionAttention));
        sessionSettingsAction = action("Session Settings…",
                () -> desktop.selectedSession().ifPresent(desktop::showSessionSettings));
        var menuBar = mainMenuFactory.create(
                actionSet,
                findProfilesAction,
                manageTagsAction,
                editTagsAction,
                tagRelationshipsAction,
                tagTimeoutAction,
                detectPlatformAction,
                renameGroupAction,
                moveGroupAction,
                removeGroupAction,
                fileInventoryAction,
                findAction,
                captureAction,
                terminalSelectionMenu(frame),
                commandHistoryAction,
                environmentAction,
                probesAction,
                canaryProbesAction,
                tunnelAction,
                workspaceAction("Omni-command…", () -> desktop.interaction().showOmniCommand(frame, desktop.selectedSession().orElse(null))),
                searchSessionsAction,
                saveWorkspaceAction,
                restoreWorkspaceAction,
                settingsAction,
                focusTreeAction,
                diagnosticsAction,
                liveCommunicationAction,
                incidentEvidenceAction,
                mcpStatusAction,
                resetAccessAction,
                action("Credential Migration", () -> CredentialMigrationDialog.show(frame, settingsStore, desktop::acceptsSessions)),
                action("SSH Host Pins…", () -> HostPinsDialog.show(frame, knownHosts)),
                aboutAction,
                exitAction,
                helpAction(),
                workspaceAction("Keyboard Shortcuts…", () -> cz.auderis.audatty.app.gui.shell.KeyboardShortcuts.show(frame)),
                List.copyOf(presentationModeActions.values()),
                serverSnippetsAction,
                holdShellAction,
                new MainMenuFactory.WorkspaceActions(overviewAction, managerVisibilityAction,
                        detailedStatusVisibilityAction, compactModeAction, fitColumnsAction, manageWorkspaceAction,
                        saveWorkspaceAsAction, sessionToolbarVisibilityAction, terminalFullScreenAction, resetPositions),
                new MainMenuFactory.SessionActions(sessionAttentionAction, sessionSettingsAction,
                        action("Tunnel Overview…", () -> desktop.showTunnelOverview(frame)), safetyNetAction));
        refreshAttentionActions();
        return menuBar;
    }

    private Action helpAction() {
        Action action = workspaceAction("Audatty Help", () -> desktop.help().showContents());
        action.putValue(Action.ACCELERATOR_KEY,
                javax.swing.KeyStroke.getKeyStroke(KeyEvent.VK_H, InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK));
        return action;
    }

    private void ensureActions(JFrame frame) {
        if (connectAction != null) {
            return;
        }
        connectAction = action("New Connection…", () -> desktop.showConnectFlow(frame));
        openProfileAction = action("Open Session", () -> desktop.selectedUserObject().filter(ServerNode.class::isInstance)
                .map(desktop::connectionNodeKey).ifPresent(key -> desktop.savedConnections().open(frame, new ConnectionOpenIntent(key))));
        editProfileAction = action("Edit Profile…", () -> desktop.selectedUserObject().filter(ServerNode.class::isInstance)
                .map(desktop::connectionNodeKey).ifPresent(key -> desktop.editSavedConnection(frame, key)));
        removeProfileAction = action("Remove Profile…", () -> desktop.selectedTreeNode().ifPresent(row -> {
            if (row.getUserObject() instanceof ServerNode server && server.persisted()) desktop.removeProfile(frame, row, server);
        }));
        sftpAction = action("Open SFTP…", () -> desktop.selectedSession()
                .ifPresent(session -> desktop.transfers().toggleSessionSftp(frame, session)));
        connectAction.putValue(Action.SMALL_ICON, cz.auderis.audatty.app.gui.WorkspaceIcon.NEW_CONNECTION);
        openProfileAction.putValue(Action.SMALL_ICON, cz.auderis.audatty.app.gui.WorkspaceIcon.CONNECT);
        sftpAction.putValue(Action.SMALL_ICON, cz.auderis.audatty.app.gui.WorkspaceIcon.FILES);
        detachSessionAction = workspaceAction("Move Session to Separate Window",
                () -> desktop.selectedSession().ifPresent(session -> desktop.detachSession(session, null, true)));
        disconnectAction = action("Disconnect Session", desktop::disconnectSelectedSession);
        reconnectAction = action("Reconnect Session", desktop::reconnectSelectedSession);
        closeSessionAction = action("Close Session", () -> desktop.closeSelectedSession(frame));
        copyAction = action("Copy", () -> desktop.selectedSession().ifPresent(session -> session.terminalPanel().copyVisibleTextToClipboard()));
        captureAction = action("Capture Terminal…", () -> desktop.selectedSession().ifPresent(desktop::showTerminalCapture));
        commandHistoryAction = action("Command History…", () -> desktop.selectedSession().ifPresent(session ->
                CommandNavigationDialog.show(frame, session, desktop.settings().systemPreferences().commandHistory(),
                        desktop.fixedWidthFont(), mcpSessionRegistry)));
        pasteAction = action("Paste", () -> desktop.selectedSession().ifPresent(DesktopMenuActions::paste));
        findAction = new AbstractAction("Find in Terminal") {
            @Override
            public void actionPerformed(ActionEvent event) {
                desktop.selectedSession().ifPresent(session -> desktop.interaction().showTerminalFindDialog(frame, session));
            }
        };
        findAction.putValue(Action.ACCELERATOR_KEY,
                javax.swing.KeyStroke.getKeyStroke(KeyEvent.VK_F, InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK));
        commandEditorAction = action("Command Editor", () -> desktop.interaction().showCommandEditor(frame));
        inputSequencesAction = action("Input Sequences", () -> desktop.inputSequences().showInputSequences(frame));
        serverSnippetsAction = action("Target Server Snippets…",
                () -> desktop.selectedSession().ifPresent(session -> desktop.showServerSnippet(frame, session, ServerSnippets.Task.SHELL_INTEGRATION)));
        holdShellAction = action("Hold Shell", () -> desktop.selectedSession().ifPresent(session -> session.coordinator().holdShell()));
        safetyNetAction = action("Lockout Safety Net…",
                () -> desktop.selectedSession().ifPresent(session -> desktop.safetyNets().open(session)));
        sessionDiagnosticsAction = action("Session Inspector", () -> desktop.showSessionDiagnostics(frame));
        incidentEvidenceAction = action("Export Incident Evidence…", () -> desktop.showIncidentEvidence(frame));
        presentationModeAction = action("Presentation Mode", desktop::togglePresentationMode);
        for (var mode : PresentationKeystrokeMode.values()) {
            String caption = switch (mode) {
                case NONE -> "Hide keystrokes";
                case SPECIAL_ONLY -> "Show special keystrokes";
                case SPECIAL_AND_FOLLOWING -> "Show special and following keystrokes";
            };
            var choice = workspaceToggle(caption, () -> desktop.setPresentationKeystrokeMode(mode));
            choice.setEnabled(false);
            presentationModeActions.put(mode, choice);
        }
        addGroupAction = action("Add Group", () -> desktop.addGroup(frame));
        addServerAction = action("Add Profile", () -> desktop.addServer(frame));
        duplicateNodeAction = action("Duplicate", () -> desktop.duplicateSelectedNode(frame));
        moveUpAction = action("Move Up", () -> desktop.moveSelectedNode(frame, -1));
        moveDownAction = action("Move Down", () -> desktop.moveSelectedNode(frame, 1));
        deleteNodeAction = action("Delete", () -> desktop.deleteSelectedNode(frame));
        specialKeyModeAction = action("Send Special Keys To Server", () -> desktop.selectedSession().ifPresent(session -> {
            session.terminalPanel().setSpecialKeysSentToServer(!session.terminalPanel().specialKeysSentToServer());
            specialKeyModeAction.putValue(Action.SELECTED_KEY, session.terminalPanel().specialKeysSentToServer());
            desktop.updateStatus(session);
        }));
        actionSet = new MainWindowActionSet(
                connectAction,
                disconnectAction,
                reconnectAction,
                closeSessionAction,
                copyAction,
                pasteAction,
                commandEditorAction,
                inputSequencesAction,
                sessionDiagnosticsAction,
                specialKeyModeAction,
                presentationModeAction,
                addGroupAction,
                addServerAction,
                duplicateNodeAction,
                moveUpAction,
                moveDownAction,
                deleteNodeAction,
                openProfileAction,
                editProfileAction,
                sftpAction,
                removeProfileAction,
                detachSessionAction);
    }

    /**
     * Coordinates the action helper behavior for the surrounding workflow.
     */
    Action action(String name, Runnable runnable) {
        return action(name, runnable, false);
    }

    Action workspaceAction(String name, Runnable runnable) {
        return action(name, runnable, true);
    }

    private Action workspaceToggle(String name, Runnable runnable) {
        var toggle = workspaceAction(name, runnable);
        toggle.putValue(Action.SELECTED_KEY, false);
        return toggle;
    }

    private Action action(String name, Runnable runnable, boolean workspaceCommand) {
        AbstractAction action = new AbstractAction(name) {

            /**
             * {@inheritDoc}
             */
            @Override
            public void actionPerformed(java.awt.event.ActionEvent event) {
                if (!workspaceCommand && isAcceleratorEvent(event) && shouldReserveAcceleratorForTerminal()) {
                    return;
                }
                runnable.run();
            }
        };
        return action;
    }

    private boolean isAcceleratorEvent(java.awt.event.ActionEvent event) {
        return event.getModifiers() != 0;
    }

    /**
     * Returns whether should reserve accelerator for terminal is true for the current state.
     */
    private boolean shouldReserveAcceleratorForTerminal() {
        Component focusOwner = KeyboardFocusManager.getCurrentKeyboardFocusManager()
                                                   .getFocusOwner();
        if (focusOwner == null) {
            return false;
        }
        return desktop.selectedSession().filter(session -> session.terminalPanel().specialKeysSentToServer())
                                .filter(session -> SwingUtilities.isDescendingFrom(focusOwner, session.terminalPanel()) || focusOwner == session.terminalPanel())
                                .isPresent();
    }

    /**
     * Shows the show command editor UI or diagnostic view.
     */
    void refreshActionState() {
        refreshAttentionActions();
        desktop.sessions().sessions().stream().filter(session -> session.view().isShowing()).forEach(session -> session.view().refreshTools());
        if (terminalFullScreenAction != null) {
            fitColumnsAction.setEnabled(desktop.sessions().committedSession().map(session ->
                    session.terminalPanel().isShowing() && javax.swing.SwingUtilities.getWindowAncestor(session.terminalPanel()) == desktop.mainFrame())
                    .orElse(false));
            terminalFullScreenAction.setEnabled(desktop.interaction().canToggleTerminalFullScreen(desktop.mainFrame(), desktop.selectedSession().orElse(null)));
        }
        if (connectAction == null || !desktop.acceptsSessions()) {
            if (connectAction != null) {
                for (Action action : List.of(connectAction, disconnectAction, reconnectAction, closeSessionAction,
                        copyAction, captureAction, commandHistoryAction, pasteAction, findAction, commandEditorAction, inputSequencesAction,
                        sessionDiagnosticsAction, incidentEvidenceAction, specialKeyModeAction, presentationModeAction, addGroupAction,
                        addServerAction, duplicateNodeAction, moveUpAction, moveDownAction, deleteNodeAction,
                        liveCommunicationAction, openProfileAction, editProfileAction, sftpAction, removeProfileAction, detachSessionAction,
                        serverSnippetsAction, holdShellAction, safetyNetAction)) {
                    action.setEnabled(false);
                }
                refreshConnectionEditingActions();
            }
            return;
        }
        Optional<ActiveSessionNode> selectedSession = desktop.selectedSession();
        detachSessionAction.setEnabled(selectedSession.isPresent());
        boolean savedProfile = desktop.selectedUserObject().filter(ServerNode.class::isInstance).flatMap(desktop::profileFor).isPresent();
        openProfileAction.setEnabled(savedProfile);
        editProfileAction.setEnabled(savedProfile);
        removeProfileAction.setEnabled(savedProfile && desktop.selectedUserObject().orElse(null) instanceof ServerNode server && server.persisted());
        var sftpBlocker = desktop.sessionSftpBlocker(selectedSession.orElse(null));
        sftpAction.setEnabled(sftpBlocker.isEmpty());
        sftpAction.putValue(Action.NAME, selectedSession.map(session -> desktop.transfers().sftpState(session).action())
                .orElse("Open SFTP") + "…");
        sftpAction.putValue(Action.SHORT_DESCRIPTION, sftpBlocker.map(UserDiagnostic::message).orElse("Transfer files for this session."));
        boolean hasSelectedSession = selectedSession.isPresent();
        // These act on the displayed terminal, which can differ from the highlighted tree row.
        String target = selectedSession.map(ActiveSessionNode::displayLabel).map(DesktopMenuActions::menuLabel).orElse("Session");
        disconnectAction.putValue(Action.NAME, "Disconnect " + target);
        reconnectAction.putValue(Action.NAME, "Reconnect " + target);
        closeSessionAction.putValue(Action.NAME, "Close " + target);
        disconnectAction.setEnabled(selectedSession.map(session -> session.coordinator().canDisconnect())
                                                   .orElse(false));
        reconnectAction.setEnabled(selectedSession.map(session -> session.coordinator().canReconnectOrRetry())
                                                  .orElse(false));
        closeSessionAction.setEnabled(hasSelectedSession);
        copyAction.setEnabled(hasSelectedSession);
        captureAction.setEnabled(hasSelectedSession);
        commandHistoryAction.setEnabled(hasSelectedSession);
        pasteAction.setEnabled(selectedSession.map(DesktopMenuActions::canPaste).orElse(false));
        findAction.setEnabled(hasSelectedSession);
        commandEditorAction.setEnabled(hasSelectedSession);
        inputSequencesAction.setEnabled(hasSelectedSession);
        serverSnippetsAction.setEnabled(selectedSession.map(session -> session.coordinator().captureInputTarget().getAsBoolean())
                .orElse(false));
        safetyNetAction.setEnabled(selectedSession.map(desktop.safetyNets()::available).orElse(false));
        holdShellAction.setEnabled(selectedSession.map(session -> session.coordinator().canHoldShell()).orElse(false));
        sessionDiagnosticsAction.setEnabled(hasSelectedSession);
        incidentEvidenceAction.setEnabled(hasSelectedSession);
        specialKeyModeAction.setEnabled(hasSelectedSession);
        presentationModeAction.setEnabled(hasSelectedSession || PresentationWindow.isPresenting());
        if (liveCommunicationAction != null) {
            liveCommunicationAction.setEnabled(hasSelectedSession);
        }
        specialKeyModeAction.putValue(Action.SELECTED_KEY, selectedSession.map(session -> session.terminalPanel().specialKeysSentToServer())
                                                                          .orElse(false));
        presentationModeAction.putValue(Action.SELECTED_KEY, PresentationWindow.isPresenting());
        refreshConnectionEditingActions();
    }

    private static String menuLabel(String session) {
        int length = session.codePointCount(0, session.length());
        return length <= 48 ? session : session.substring(0, session.offsetByCodePoints(0, 24)) + "…"
                + session.substring(session.offsetByCodePoints(session.length(), -23));
    }

    void refreshConnectionEditingActions() {
        boolean canEdit = desktop.acceptsSessions() && (desktop.shellPanel() == null || desktop.shellPanel().chromeVisibility().manager());
        boolean hasEditableGroup = canEdit && desktop.selectedGroupTreeNode().isPresent();
        addGroupAction.setEnabled(hasEditableGroup);
        addServerAction.setEnabled(hasEditableGroup);
        Object row = desktop.selectedUserObject().orElse(null);
        boolean virtualCopy = row instanceof ServerNode server && desktop.canCopyVirtualProfile(server);
        duplicateNodeAction.putValue(Action.NAME, virtualCopy ? "Copy to Local Profile…" : "Duplicate");
        duplicateNodeAction.setEnabled(canEdit && desktop.selectedTreeNode().filter(node -> !desktop.isProtectedRootNode(node))
                                                         .filter(node -> !(node.getUserObject() instanceof ActiveSessionNode))
                                                         .filter(node -> !(node.getUserObject() instanceof GroupNode groupNode) || groupNode.persisted())
                                                         .filter(node -> !(node.getUserObject() instanceof ServerNode serverNode) || serverNode.persisted() || virtualCopy)
                                                         .isPresent());
        moveUpAction.setEnabled(canEdit && canMoveSelectedNode(-1));
        moveDownAction.setEnabled(canEdit && canMoveSelectedNode(1));
        deleteNodeAction.putValue(Action.NAME, row instanceof ActiveSessionNode ? "Close Session…"
                : row instanceof GroupNode ? "Remove Group…" : "Remove Profile…");
        deleteNodeAction.setEnabled(canEdit && switch (row) {
            case ActiveSessionNode session -> !session.isRetiring();
            case ServerNode server -> server.persisted() && !desktop.removalPending(server);
            case GroupNode group -> group.persisted() && desktop.selectedTreeNode().filter(node -> !desktop.isProtectedRootNode(node)).isPresent();
            case null, default -> false;
        });
        if (renameGroupAction == null) return;
        boolean localGroup = desktop.acceptsSessions() && desktop.selectedTreeNode().filter(node -> !desktop.isProtectedRootNode(node))
                .map(DefaultMutableTreeNode::getUserObject).filter(GroupNode.class::isInstance).map(GroupNode.class::cast)
                .filter(GroupNode::persisted).isPresent();
        boolean localProfile = desktop.acceptsSessions() && row instanceof ServerNode server && server.persisted();
        enable(renameGroupAction, localGroup, "Select a local group below Connections.");
        enable(removeGroupAction, localGroup, "Select a local group below Connections.");
        enable(moveGroupAction, localGroup || localProfile, "Select a local saved profile or group.");
        enable(environmentAction, desktop.acceptsSessions() && environmentTarget(), "Select a saved profile or one of its sessions.");
        boolean probeTarget = desktop.acceptsSessions() && desktop.selectedUserObject().flatMap(desktop::profileFor).isPresent();
        enable(probesAction, probeTarget, "Select a saved profile or one of its sessions.");
        enable(detectPlatformAction, probeTarget, "Select a saved profile or one of its sessions.");
    }

    private boolean environmentTarget() {
        return desktop.selectedTreeNode().map(node -> node.getUserObject() instanceof ActiveSessionNode
                        && node.getParent() instanceof DefaultMutableTreeNode parent ? parent : node)
                .map(DefaultMutableTreeNode::getUserObject).filter(ServerNode.class::isInstance).map(ServerNode.class::cast)
                .filter(server -> server.persisted() || !"internal".equals(server.sourceId())).isPresent();
    }

    /** Explains in the tooltip what a disabled command needs. */
    private static void enable(Action action, boolean enabled, String requirement) {
        action.setEnabled(enabled);
        action.putValue(Action.SHORT_DESCRIPTION, enabled ? null : requirement);
    }

    /**
     * Returns whether can move selected node is true for the current state.
     */
    private boolean canMoveSelectedNode(int direction) {
        return desktop.selectedTreeNode().filter(node -> !desktop.isProtectedRootNode(node))
                                 .filter(node -> !(node.getUserObject() instanceof ActiveSessionNode))
                                 .filter(node -> !(node.getUserObject() instanceof GroupNode groupNode) || groupNode.persisted())
                                 .filter(node -> !(node.getUserObject() instanceof ServerNode serverNode) || serverNode.persisted())
                                 .map(node -> {
                                     DefaultMutableTreeNode parent = (DefaultMutableTreeNode) node.getParent();
                                     if (parent == null) {
                                         return false;
                                     }
                                     int targetIndex = parent.getIndex(node) + direction;
                                     return targetIndex >= 0 && targetIndex < parent.getChildCount();
                                 })
                                 .orElse(false);
    }

    void refreshAttentionActions() {
        if (sessionAttentionAction == null) return;
        var selected = desktop.selectedSession();
        sessionAttentionAction.setEnabled(selected.filter(desktop::canArmAttention).isPresent());
        sessionAttentionAction.putValue(Action.SELECTED_KEY,
                selected.map(session -> session.coordinator().attentionWatch().armed()).orElse(false));
        sessionSettingsAction.setEnabled(selected.isPresent());
    }

    private JMenu terminalSelectionMenu(JFrame owner) {
        var selection = new JMenu("Selection");
        var clear = selection.add(workspaceAction("Clear", () -> desktop.selectedSession().ifPresent(session -> session.terminalPanel().clearSelection())));
        var previous = selection.add(workspaceAction("Select previous", () -> desktop.selectedSession().ifPresent(session -> {
            if (!session.terminalPanel().restorePreviousSelection()) {
                desktop.problem(owner, "Select previous", "PREVIOUS_SELECTION_UNAVAILABLE",
                        "The previous selection is no longer available. Select a new range in the terminal.");
            }
        })));
        selection.addMenuListener(new javax.swing.event.MenuListener() {
            @Override public void menuSelected(javax.swing.event.MenuEvent event) {
                var terminal = desktop.selectedSession().map(session -> session.terminalPanel()).orElse(null);
                clear.setEnabled(terminal != null && terminal.hasSelection());
                previous.setEnabled(terminal != null && terminal.hasPreviousSelection());
            }

            @Override public void menuDeselected(javax.swing.event.MenuEvent event) {}
            @Override public void menuCanceled(javax.swing.event.MenuEvent event) {}
        });
        return selection;
    }

    void installDetachedActions(DetachedSessionWindow window, ActiveSessionNode session) {
        desktop.interaction().installWindowGestures(window, () -> session);
        // Groups follow the Session menu of the main window.
        addDetachedShortcut(window, "session.reconnect", KeyEvent.VK_R,
                workspaceAction("Reconnect Session", () -> desktop.reconnectOrRetry(session)));
        addDetachedShortcut(window, "session.disconnect", KeyEvent.VK_D,
                workspaceAction("Disconnect Session", () -> desktop.requestDisconnectSession(window, session)));
        window.addWindowActions();
        window.separateSessionActions();
        window.addSessionAction(workspaceAction("Copy", session.terminalPanel()::copyVisibleTextToClipboard));
        var paste = workspaceAction("Paste", () -> paste(session));
        window.addSessionAction(paste, () -> paste.setEnabled(canPaste(session)));
        window.separateSessionActions();
        window.addSessionAction(workspaceAction("Find in Terminal", () -> desktop.interaction().showTerminalFindDialog(window, session)));
        window.addSessionAction(workspaceAction("Command History…",
                () -> CommandNavigationDialog.show(window, session, desktop.settings().systemPreferences().commandHistory(),
                        desktop.fixedWidthFont(), mcpSessionRegistry)));
        window.addSessionAction(workspaceAction("Capture Terminal…", () -> desktop.showTerminalCapture(session)));
        window.separateSessionActions();
        addDetachedShortcut(window, "session.editor", KeyEvent.VK_E,
                workspaceAction("Command Editor", () -> desktop.interaction().showSessionCommandEditor(session)));
        addDetachedShortcut(window, "session.inputSequences", KeyEvent.VK_U,
                workspaceAction("Input Sequences", () -> desktop.inputSequences().showInputSequences(desktop.mainFrame(), session)));
        addDetachedShortcut(window, "session.sftp", KeyEvent.VK_S,
                workspaceAction("Open or switch SFTP…", () -> desktop.transfers().toggleSessionSftp(window, session)));
        var hold = workspaceAction("Hold Shell", () -> session.coordinator().holdShell());
        window.addSessionGroup("Shell", hold, workspaceAction("Target Server Snippets…",
                () -> desktop.showServerSnippet(window, session, ServerSnippets.Task.SHELL_INTEGRATION)));
        window.refreshOnMenuOpen(() -> hold.setEnabled(session.coordinator().canHoldShell()));
        window.separateSessionActions();
        addDetachedShortcut(window, "session.inspector", KeyEvent.VK_I,
                workspaceAction("Session Inspector", () -> desktop.showSessionDiagnostics(window, session)));
        var notify = workspaceAction("Notify Me", () -> desktop.toggleSessionAttention(session));
        window.addSessionToggle(notify, () -> {
            notify.setEnabled(desktop.canArmAttention(session));
            notify.putValue(Action.SELECTED_KEY, session.coordinator().attentionWatch().armed());
        });
        var safetyNet = workspaceAction("Lockout Safety Net…", () -> desktop.safetyNets().open(session));
        window.addSessionAction(safetyNet, () -> safetyNet.setEnabled(desktop.safetyNets().available(session)));
        window.addSessionAction(workspaceAction("Session Settings…", () -> desktop.showSessionSettings(session)));
        window.separateSessionActions();
        var overview = workspaceAction("Session Overview…", () -> desktop.interaction().showSessionOverview(desktop.mainFrame()));
        var focusTree = workspaceAction("Focus Connection Tree", () -> desktop.focusConnectionTree(desktop.mainFrame()));
        MainWindowKeyBindings.bindWorkspaceCommand(window, "session.overview", KeyEvent.VK_O, overview);
        MainWindowKeyBindings.bindWorkspaceCommand(window, "connection.focus-tree", KeyEvent.VK_L, focusTree);
        window.addSessionGroup("View", workspaceAction("Terminal Full Screen", () -> desktop.interaction().toggleTerminalFullScreen(window, session)),
                overview, focusTree);
        window.addSessionAction(workspaceAction("Omni-command…", () -> desktop.interaction().showOmniCommand(window, session)));
        window.finishSessionMenu();
    }

    private static void addDetachedShortcut(DetachedSessionWindow window, String id, int key, Action action) {
        MainWindowKeyBindings.bindWorkspaceCommand(window, id, key, action);
        window.addSessionAction(action);
    }

    private static boolean canPaste(ActiveSessionNode session) {
        return !session.view().sftpOverlayMounted() && session.coordinator().captureInputTarget().getAsBoolean();
    }

    private static void paste(ActiveSessionNode session) {
        if (canPaste(session)) session.terminalPanel().pasteClipboardText();
    }
}
