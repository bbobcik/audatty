package cz.auderis.audatty.app;

import cz.auderis.audatty.app.config.ConfigurationEditorPanel;
import cz.auderis.audatty.app.gui.connection.*;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.app.gui.session.ActiveSessionNode;
import cz.auderis.audatty.settings.*;
import org.slf4j.Logger;
import javax.swing.*;
import javax.swing.tree.*;
import java.awt.Component;
import java.util.*;

/** Owns connection tree edits and temporary rows during profile retirement. */
final class ConnectionTreeEditingDesktop {
    interface Desktop {
        ApplicationSettings settings();
        Optional<DefaultMutableTreeNode> selected();
        boolean protectedRoot(DefaultMutableTreeNode node);
        boolean canCopy(ServerNode server);
        void copy(JFrame frame, ServerNode server);
        DefaultTreeModel treeModel();
        JTree tree();
        DefaultMutableTreeNode root();
        void saveSettings(JFrame frame);
        void removeGroup(JFrame frame);
        void requestCloseSession(JFrame frame, ActiveSessionNode session);
        List<ActiveSessionNode> activeSessions(DefaultMutableTreeNode node);
        Object workspaceOwner();
        ConfigurationEditorPanel currentEditor();
        DefaultMutableTreeNode findNode(Object owner);
        boolean commit(JFrame frame, Component owner, ApplicationSettings base, ConfigurationTree tree, Runnable publish);
        void closeSession(ActiveSessionNode session);
        void problem(Component owner, String operation, String reason, String recovery);
    }
    private final Desktop desktop;
    private final Logger log;
    private final Set<ServerNode> pendingProfileRemovals = new HashSet<>();
    private DefaultMutableTreeNode closingSessionGroup;
    ConnectionTreeEditingDesktop(Desktop desktop, Logger log) {
        this.desktop = desktop;
        this.log = log;
    }
    boolean removalPending(ServerNode server) { return pendingProfileRemovals.contains(server); }
    void removeEmptyClosingGroup() {
        if (closingSessionGroup != null && closingSessionGroup.getChildCount() == 0) {
            desktop.treeModel().removeNodeFromParent(closingSessionGroup);
            closingSessionGroup = null;
        }
    }

    void duplicateSelectedNode(JFrame frame) {
        desktop.selected().ifPresent(node -> {
            if (node.getUserObject() instanceof ServerNode server && !server.persisted()) {
                if (desktop.canCopy(server)) desktop.copy(frame, server);
                return;
            }
            if (desktop.protectedRoot(node) || node.getUserObject() instanceof ActiveSessionNode) {
                return;
            }
            DefaultMutableTreeNode parent = (DefaultMutableTreeNode) node.getParent();
            if (parent == null) {
                return;
            }
            DefaultMutableTreeNode duplicate = duplicatePersistedNode(node);
            parent.insert(duplicate, parent.getIndex(node) + 1);
            desktop.treeModel().nodesWereInserted(parent, new int[] { parent.getIndex(duplicate) });
            desktop.tree().setSelectionPath(new TreePath(duplicate.getPath()));
            log.info("Connection tree node duplicated sourceType={} targetIndex={}", node.getUserObject()
                                                                                         .getClass()
                                                                                         .getSimpleName(), parent.getIndex(duplicate));
            desktop.saveSettings(frame);
        });
    }

    private DefaultMutableTreeNode duplicatePersistedNode(DefaultMutableTreeNode node) {
        Object userObject = node.getUserObject();
        if (userObject instanceof GroupNode groupNode) {
            final String groupId = UUID.randomUUID()
                                       .toString();
            GroupNode copy = new GroupNode(groupId, groupNode.name() + " Copy", groupNode.terminalPreferences(), groupNode.authenticationSettings());
            DefaultMutableTreeNode duplicate = new DefaultMutableTreeNode(copy);
            for (int i = 0; i < node.getChildCount(); i++) {
                DefaultMutableTreeNode child = (DefaultMutableTreeNode) node.getChildAt(i);
                if (!(child.getUserObject() instanceof ActiveSessionNode)) {
                    duplicate.add(duplicatePersistedNode(child));
                }
            }
            return duplicate;
        }
        if (userObject instanceof ServerNode serverNode) {
            SavedServerProfile profile = serverNode.profile();
            final String serverId = UUID.randomUUID()
                                        .toString();
            final SavedServerProfile profileCopy = new SavedServerProfile(serverId, profile.name() + " Copy", profile.host(), profile.port(), profile.username(), profile.authentication(), profile.privateKeyFile(), profile.startupCommand(), profile.presentationTitle(), profile.terminalPreferences(), profile.mcpAccessPreset(), profile.antiIdleSettings(), profile.keepaliveSettings(), profile.portForwardingRules());
            return new DefaultMutableTreeNode(new ServerNode(profileCopy, true));
        }
        throw new IllegalArgumentException("Unsupported node type");
    }

    void moveSelectedNode(JFrame frame, int direction) {
        desktop.selected().ifPresent(node -> {
            if (desktop.protectedRoot(node) || node.getUserObject() instanceof ActiveSessionNode) {
                return;
            }
            DefaultMutableTreeNode parent = (DefaultMutableTreeNode) node.getParent();
            if (parent == null) {
                return;
            }
            int index = parent.getIndex(node);
            int targetIndex = index + direction;
            if (targetIndex < 0 || targetIndex >= parent.getChildCount()) {
                return;
            }
            desktop.treeModel().removeNodeFromParent(node);
            parent.insert(node, targetIndex);
            desktop.treeModel().nodesWereInserted(parent, new int[] { targetIndex });
            desktop.tree().setSelectionPath(new TreePath(node.getPath()));
            log.info("Connection tree node moved nodeType={} direction={} targetIndex={}", node.getUserObject()
                                                                                               .getClass()
                                                                                               .getSimpleName(), direction, targetIndex);
            desktop.saveSettings(frame);
        });
    }

    void deleteSelectedNode(JFrame frame) {
        desktop.selected().ifPresent(node -> {
            if (desktop.protectedRoot(node)) {
                return;
            }
            Object userObject = node.getUserObject();
            if (userObject instanceof GroupNode) {
                desktop.removeGroup(frame);
                return;
            }
            if (userObject instanceof ActiveSessionNode session) {
                desktop.requestCloseSession(frame, session);
            } else if (userObject instanceof ServerNode server && server.persisted()) {
                removeProfile(frame, node, server);
            }
        });
    }

    void removeProfile(JFrame frame, DefaultMutableTreeNode node, ServerNode server) {
        var base = desktop.settings();
        var reviewed = server.profile();
        var affected = desktop.activeSessions(node);
        var names = affected.stream().map(ActiveSessionNode::toString).collect(java.util.stream.Collectors.joining("\n"));
        String detail = affected.isEmpty() ? "" : "\n\nSessions to close:\n" + names;
        var editor = desktop.workspaceOwner() == server ? desktop.currentEditor() : null;
        if (editor != null && editor.isDirty()) detail += "\n\nThis also discards unsaved profile changes.";
        Object[] options = { "Remove Profile", "Cancel" };
        if (ResizableOptionPane.showOptionDialog(frame, "Remove " + reviewed.name() + "?" + detail,
                "Remove Profile", JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, options, options[1]) != 0) {
            return;
        }
        if (desktop.findNode(server) != node || server.profile() != reviewed || !desktop.activeSessions(node).equals(affected)) {
            desktop.problem(frame, "Remove profile", "PROFILE_REMOVAL_STALE",
                    "The profile or its sessions changed. Review the current profile and try again.");
            return;
        }
        try {
            var candidate = GroupEdits.removeProfile(base.configurationTree(),
                    new EffectiveConnectionExplanation.ProfileIdentity(server.sourceId(), reviewed.id()));
            pendingProfileRemovals.add(server);
            try {
                desktop.commit(frame, frame, base, candidate, () -> {
                    if (editor != null) editor.discardDraft();
                    affected.forEach(session -> {
                        var child = desktop.findNode(session);
                        if (child != null) moveToClosingGroup(child);
                        desktop.closeSession(session);
                    });
                    desktop.treeModel().removeNodeFromParent(node);
                });
            } finally {
                pendingProfileRemovals.remove(server);
            }
        } catch (IllegalArgumentException failure) {
            desktop.problem(frame, "Remove profile", "PROFILE_REMOVAL_REJECTED",
                    "Choose an unambiguous Audatty-owned profile and try again.");
        }
    }

    private void moveToClosingGroup(DefaultMutableTreeNode node) {
        if (closingSessionGroup == null) {
            closingSessionGroup = new DefaultMutableTreeNode(new GroupNode("runtime-closing", "Closing sessions",
                    InheritableTerminalPreferences.empty(), InheritableAuthenticationSettings.empty(),
                    ConfigurationSourceType.INTERNAL, false));
            desktop.treeModel().insertNodeInto(closingSessionGroup, desktop.root(), desktop.root().getChildCount());
        }
        desktop.treeModel().removeNodeFromParent(node);
        desktop.treeModel().insertNodeInto(node, closingSessionGroup, closingSessionGroup.getChildCount());
        desktop.tree().expandPath(new TreePath(closingSessionGroup.getPath()));
    }
}
