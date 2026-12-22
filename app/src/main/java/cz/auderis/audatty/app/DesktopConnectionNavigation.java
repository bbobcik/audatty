package cz.auderis.audatty.app;

import cz.auderis.audatty.app.config.ConfigurationEditorPanel;
import cz.auderis.audatty.app.diagnostics.UserDiagnostic;
import cz.auderis.audatty.app.gui.WorkspaceIcon;
import cz.auderis.audatty.app.gui.config.MainWindowConfigurationController;
import cz.auderis.audatty.app.gui.config.MainWindowConfigurationPanelFactory;
import cz.auderis.audatty.app.gui.config.TemporaryConnectionPanel;
import cz.auderis.audatty.app.gui.connection.ApplicationNode;
import cz.auderis.audatty.app.gui.connection.ConnectionNodeKey;
import cz.auderis.audatty.app.gui.connection.FileInventoryPanel;
import cz.auderis.audatty.app.gui.connection.FileInventorySources;
import cz.auderis.audatty.app.gui.connection.GroupNode;
import cz.auderis.audatty.app.gui.connection.ServerNode;
import cz.auderis.audatty.app.gui.session.ActiveSessionNode;
import cz.auderis.audatty.app.gui.session.DesktopChrome;
import cz.auderis.audatty.app.gui.session.SavedConnectionDesktopFlow;
import cz.auderis.audatty.app.gui.session.SessionWorkspace;
import cz.auderis.audatty.app.gui.shell.ApplicationOverviewPanel;
import cz.auderis.audatty.app.gui.shell.MainWindowShellPanel;
import cz.auderis.audatty.app.gui.shell.StatusBarPanel;
import cz.auderis.audatty.app.gui.shell.WorkspacePanel;
import cz.auderis.audatty.app.launch.ConnectionOpenIntent;
import cz.auderis.audatty.app.semantic.SessionCurrentDirectory;
import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.settings.ConfigurationSourceSettings;
import cz.auderis.audatty.settings.ConfigurationSourceType;
import cz.auderis.audatty.settings.GroupIdentity;
import cz.auderis.audatty.settings.UiLayoutSettings;
import cz.auderis.audatty.settings.WindowPlacement;
import java.awt.Component;
import java.awt.Window;
import java.util.Optional;
import javax.swing.Action;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JPopupMenu;
import javax.swing.JTree;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import org.slf4j.Logger;

/** Owns connection-tree navigation, dirty editor transitions, and row-specific actions. */
final class DesktopConnectionNavigation {
    interface Desktop {
        boolean activateSession(ActiveSessionNode session, boolean focus);
        SavedConnectionDesktopFlow savedConnections();
        ConnectionNodeKey connectionNodeKey(Object target);
        Action workspaceAction(String label, Runnable work);
        Action action(String label, Runnable work);
        Optional<ServerNode> profileFor(Object target);
        void reconnectOrRetry(ActiveSessionNode session);
        Optional<UserDiagnostic> sessionSftpBlocker(ActiveSessionNode session);
        void openInspectorSftp(Window frame, ActiveSessionNode session, SessionCurrentDirectory directory);
        Window windowFor(ActiveSessionNode session);
        boolean reattachSession(ActiveSessionNode session, boolean focus);
        boolean detachSession(ActiveSessionNode session, WindowPlacement placement, boolean focus);
        Optional<ActiveSessionNode> findSessionById(String id);
        boolean requestCloseSession(Window frame, ActiveSessionNode session);
        void requestDisconnectSession(Window frame, ActiveSessionNode session);
        void saveTemporaryAsProfile(JFrame frame, ServerNode server);
        boolean inventoryCurrent(ServerNode server);
        Optional<ConfigurationSourceSettings> configuredFileInventory();
        void refreshFileInventory(JFrame frame, ConfigurationSourceSettings source);
        Optional<DefaultMutableTreeNode> uniqueProfileRow(ConnectionNodeKey key);
        boolean canCopyVirtualProfile(ServerNode server);
        void copyVirtualProfile(JFrame frame, ServerNode server);
        void removeProfile(JFrame frame, DefaultMutableTreeNode node, ServerNode server);
        DefaultMutableTreeNode uniqueGroupNode(GroupIdentity identity);
        GroupIdentity groupIdentity(GroupNode group);
        void revealConnectionNode(DefaultMutableTreeNode node);
        Optional<Object> selectedUserObject();
        DefaultMutableTreeNode findNode(Object owner);
        void refreshActionState();
        void chooseFileInventory(JFrame frame);
        MainWindowConfigurationController configurationController(Object owner);
        boolean saveOpenSshAliasView(JFrame frame, boolean firstOnly);
        JComponent fileInventoryProfilePanel(JFrame frame, ServerNode server);
        void updateRecentWorkspaces(JFrame frame, ApplicationOverviewPanel panel);
        void configurationProblem(Component owner, String operation, String reason, String recovery);
        SessionWorkspace sessions();
        boolean acceptsSessions();
        boolean removalPending(ServerNode server);
        FileInventorySources.View inventoryView(ConfigurationSourceSettings source);
        DefaultMutableTreeNode rootTreeNode();
        JTree connectionTree();
        DefaultTreeModel treeModel();
        MainWindowShellPanel shellPanel();
        DesktopChrome chrome();
        DesktopMenuActions commands();
        WorkspacePanel workspacePanel();
        StatusBarPanel statusBarPanel();
        MainWindowConfigurationPanelFactory configurationPanelFactory();
        ApplicationSettings settings();
        DesktopSessionInteraction interaction();
    }

    private final Desktop desktop;
    private final Logger log;
    private boolean checkingEditorNavigation;

    DesktopConnectionNavigation(Desktop desktop, Logger log) {
        this.desktop = desktop;
        this.log = log;
    }

    boolean checkingEditorNavigation() { return checkingEditorNavigation; }

    void revealSession(ActiveSessionNode session) {
        var node = desktop.findNode(session);
        checkingEditorNavigation = true;
        try {
            if (node != null) desktop.revealConnectionNode(node);
        } finally {
            checkingEditorNavigation = false;
        }
    }

    void activateTreeRow(JFrame frame, TreePath path) {
        var row = (DefaultMutableTreeNode) path.getLastPathComponent();
        switch (row.getUserObject()) {
            case ActiveSessionNode session -> desktop.activateSession(session, true);
            case ServerNode server when !server.isTemporary() -> desktop.savedConnections().open(frame, new ConnectionOpenIntent(desktop.connectionNodeKey(server)));
            default -> showEditor(frame, row);
        }
    }

    JPopupMenu treeRowMenu(JFrame frame, TreePath path) {
        var row = (DefaultMutableTreeNode) path.getLastPathComponent();
        var menu = new JPopupMenu();
        var key = desktop.connectionNodeKey(row.getUserObject());
        switch (row.getUserObject()) {
            case ActiveSessionNode session when !session.isRetiring() -> {
                menu.add(desktop.workspaceAction("Focus Terminal", () -> desktop.activateSession(session, true)));
                desktop.profileFor(session).map(desktop::connectionNodeKey).ifPresent(profile ->
                        menu.add(desktop.action("Open Another Session", () -> desktop.savedConnections().open(frame, new ConnectionOpenIntent(profile)))));
                if (session.coordinator().canReconnectOrRetry()) {
                    menu.add(desktop.action("Reconnect", () -> desktop.reconnectOrRetry(session)));
                }
                if (session.coordinator().canDisconnect()) {
                    menu.add(desktop.action("Disconnect", () -> desktop.requestDisconnectSession(desktop.windowFor(session), session)));
                }
                if (desktop.sessionSftpBlocker(session).isEmpty()) {
                    menu.add(desktop.action("Open SFTP…", () -> desktop.openInspectorSftp(desktop.windowFor(session), session, null)));
                }
                menu.addSeparator();
                if (desktop.sessions().detachedWindow(session).isPresent()) {
                    menu.add(desktop.action("Return Session to Main Window", () -> desktop.reattachSession(session, true)));
                } else {
                    menu.add(desktop.action("Move Session to Separate Window", () -> desktop.detachSession(session, null, true)));
                }
                menu.add(desktop.action("Close Session…", () -> desktop.findSessionById(session.id()).ifPresent(current -> desktop.requestCloseSession(desktop.windowFor(current), current))));
            }
            case ServerNode server when server.isTemporary() -> {
                menu.add(desktop.action("Save as Profile…", () -> desktop.saveTemporaryAsProfile(frame, server)));
            }
            case ServerNode server -> {
                if (desktop.profileFor(server).isPresent() && !desktop.removalPending(server)) {
                    var open = desktop.action("Open Session", () -> desktop.savedConnections().open(frame, new ConnectionOpenIntent(key)));
                    open.putValue(Action.SMALL_ICON, cz.auderis.audatty.app.gui.WorkspaceIcon.CONNECT);
                    menu.add(open);
                } else if (!desktop.inventoryCurrent(server)) {
                    menu.add(desktop.action("Refresh Inventory", () -> desktop.configuredFileInventory().ifPresent(source -> desktop.refreshFileInventory(frame, source))));
                }
                if (desktop.uniqueProfileRow(key).isPresent()) menu.add(desktop.action(server.inventoryTarget() != null ? "Connection Details" : "Edit Profile…",
                        () -> editSavedConnection(frame, key)));
                if (desktop.canCopyVirtualProfile(server) && desktop.uniqueProfileRow(key).isPresent()) {
                    menu.add(desktop.action("Copy to Local Profile…", () -> desktop.copyVirtualProfile(frame, server)));
                }
                if (server.persisted() && desktop.uniqueProfileRow(key).isPresent()) menu.add(desktop.action("Remove Profile…",
                        () -> desktop.uniqueProfileRow(key).ifPresent(current -> desktop.removeProfile(frame, current, (ServerNode) current.getUserObject()))));
            }
            case GroupNode group -> {
                if (!desktop.treeModel().isLeaf(row)) {
                    boolean expanded = desktop.connectionTree().isExpanded(path);
                    menu.add(desktop.action(expanded ? "Collapse Group" : "Expand Group", () -> {
                        if (expanded) desktop.connectionTree().collapsePath(path);
                        else desktop.connectionTree().expandPath(path);
                    }));
                }
                if (!group.persisted() || desktop.uniqueGroupNode(desktop.groupIdentity(group)) != null) {
                    menu.add(desktop.action(group.persisted() ? "Edit Group" : "Source Details", () -> showEditor(frame, row)));
                }
            }
            default -> { }
        }
        return menu;
    }

    boolean showEditor(JFrame frame, DefaultMutableTreeNode row) {
        if (row.getRoot() != desktop.rootTreeNode()) return false;
        var editor = currentEditor();
        if (desktop.sessions().owner() == row.getUserObject() && editor != null) {
            editor.focusCategory();
            return true;
        }
        if (desktop.sessions().owner() != row.getUserObject() && !canLeaveEditor()) return false;
        desktop.revealConnectionNode(row);
        showSelectedNode(frame);
        editor = currentEditor();
        if (editor != null && desktop.sessions().owner() == row.getUserObject()) editor.focusCategory();
        return true;
    }

    void editSavedConnection(JFrame frame, ConnectionNodeKey key) {
        var row = desktop.uniqueProfileRow(key).orElse(null);
        if (row != null) showEditor(frame, row);
        else desktop.configurationProblem(frame, "Edit profile", "PROFILE_REFERENCE_UNAVAILABLE",
                "The profile is unavailable or ambiguous. Choose it again from Connections.");
    }

    void focusConnectionTree(JFrame frame) {
        if (!desktop.shellPanel().chromeVisibility().manager()) {
            desktop.chrome().change(prior -> new UiLayoutSettings.ChromeVisibility(true, prior.detailedStatus(), prior.sessionToolbar()));
        }
        frame.setExtendedState(frame.getExtendedState() & ~java.awt.Frame.ICONIFIED);
        if (!frame.isFocused()) {
            frame.toFront();
            desktop.connectionTree().requestFocus();
        } else desktop.connectionTree().requestFocusInWindow();
    }

    void showSelectedNode(JFrame frame) {
        if (!desktop.acceptsSessions() || checkingEditorNavigation) {
            return;
        }
        Object selected = desktop.selectedUserObject().orElse(null);
        var editor = currentEditor();
        if (editor != null && editor.isDirty()) {
            if (selected == desktop.sessions().owner()) return;
            checkingEditorNavigation = true;
            try {
                if (!editor.canLeave()) {
                    var editorNode = desktop.findNode(desktop.sessions().owner());
                    if (editorNode != null) desktop.connectionTree().setSelectionPath(new TreePath(editorNode.getPath()));
                    desktop.refreshActionState();
                    return;
                }
            } finally {
                checkingEditorNavigation = false;
            }
        }
        if (selected != desktop.sessions().owner()) desktop.interaction().fullScreen().exitFrom(frame);
        desktop.sessions().owner(selected);
        desktop.interaction().closeFindForSelection(selected);
        if (!(selected instanceof ActiveSessionNode)) desktop.sessions().publishSelection(null);
        if (selected instanceof GroupNode groupNode) {
            log.debug("Connection tree selection changed nodeType=group name={} id={}", groupNode.name(), groupNode.id());
            if (groupNode.sourceType() == ConfigurationSourceType.FILE_INVENTORY) {
                desktop.configuredFileInventory().ifPresent(source -> desktop.sessions().showConfiguration(FileInventoryPanel.overview(
                        desktop.inventoryView(source),
                        desktop.action("Refresh", () -> desktop.refreshFileInventory(frame, source)),
                        desktop.action("Choose File…", () -> desktop.chooseFileInventory(frame)))));
            } else {
                desktop.sessions().showConfiguration(groupNode.persisted()
                        ? desktop.configurationPanelFactory().groupPanel(frame, groupNode, desktop.configurationController(groupNode))
                        : desktop.configurationPanelFactory().virtualGroupPanel(groupNode, desktop.settings().uiLayoutSettings().showFirstOpenSshAliasOnly(),
                                firstOnly -> desktop.saveOpenSshAliasView(frame, firstOnly)));
            }
            desktop.statusBarPanel().setStatusText("GROUP: " + groupNode.name());
        } else if (selected instanceof ApplicationNode applicationNode) {
            log.debug("Connection tree selection changed nodeType=application name={}", applicationNode.name());
            desktop.sessions().showConfiguration(applicationPanel(frame, applicationNode));
            desktop.statusBarPanel().setStatusText("APPLICATION: " + applicationNode.name());
        } else if (selected instanceof ServerNode serverNode) {
            log.debug("Connection tree selection changed nodeType=server name={} host={} port={}", serverNode.profile().name(), serverNode.profile().host(), serverNode.profile().port());
            if (serverNode.inventoryTarget() != null) {
                desktop.sessions().showConfiguration(desktop.fileInventoryProfilePanel(frame, serverNode));
            } else if (serverNode.isTemporary()) {
                desktop.sessions().showConfiguration(new TemporaryConnectionPanel(SavedConnectionDesktopFlow.endpoint(serverNode.profile()),
                        desktop.action("Save as Profile…", () -> desktop.saveTemporaryAsProfile(frame, serverNode))));
            } else {
                desktop.sessions().showConfiguration(serverNode.persisted()
                        ? desktop.configurationPanelFactory().serverPanel(frame, serverNode, desktop.configurationController(serverNode))
                        : desktop.configurationPanelFactory().virtualServerPanel(frame, serverNode, desktop.configurationController(serverNode)));
            }
            desktop.statusBarPanel().setStatusText("SERVER: " + serverNode.profile().name());
        } else if (selected instanceof ActiveSessionNode sessionNode) {
            desktop.activateSession(sessionNode, true);
        } else {
            desktop.sessions().clear();
            desktop.statusBarPanel().setStatusText("Select a connection");
        }
        desktop.refreshActionState();
    }

    ConfigurationEditorPanel currentEditor() {
        return desktop.workspacePanel() != null && desktop.workspacePanel().getComponentCount() > 0
                && desktop.workspacePanel().getComponent(0) instanceof ConfigurationEditorPanel editor ? editor : null;
    }

    boolean canLeaveEditor() {
        var editor = currentEditor();
        return editor == null || editor.canLeave();
    }

    JComponent applicationPanel(JFrame frame, ApplicationNode applicationNode) {
        var panel = new ApplicationOverviewPanel(desktop.commands().connectAction(), desktop.commands().findProfilesAction(), desktop.commands().settingsAction());
        desktop.updateRecentWorkspaces(frame, panel);
        return panel;
    }



    /**
     * Shows the show connect flow UI or diagnostic view.
     */
}
