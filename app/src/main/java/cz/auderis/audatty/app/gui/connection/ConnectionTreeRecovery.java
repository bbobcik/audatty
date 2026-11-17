package cz.auderis.audatty.app.gui.connection;

import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.settings.SavedServerProfile;
import org.slf4j.Logger;
import javax.swing.JTree;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import java.awt.Component;
import java.util.HashMap;
import java.util.List;

/** Reconciles the visible connection tree after a committed publication fails. */
public final class ConnectionTreeRecovery {
    public interface Desktop {
        DefaultMutableTreeNode root();
        DefaultMutableTreeNode internalRoot();
        void internalRoot(DefaultMutableTreeNode root);
        DefaultTreeModel treeModel();
        ConnectionManagerModel manager();
        JTree tree();
        void publishAuthority();
        void clearAuthority();
        void recoverySucceeded();
        void problem(Component owner, String operation, String reason, String recovery);
    }
    private final Desktop desktop;
    private final Logger log;
    public ConnectionTreeRecovery(Desktop desktop, Logger log) {
        this.desktop = desktop;
        this.log = log;
    }

    public List<DefaultMutableTreeNode> localServerNodes() {
        return java.util.Collections.list(desktop.internalRoot().preorderEnumeration()).stream()
                .map(DefaultMutableTreeNode.class::cast)
                .filter(node -> node.getUserObject() instanceof ServerNode)
                .toList();
    }

    public boolean recover(Component owner, ApplicationSettings committed,
                                              List<DefaultMutableTreeNode> originalServers) {
        boolean recoveryFailed = true;
        try {
            var localRoot = ConnectionTreeSnapshot.toTree(committed.rootGroup());
            var savedServers = new HashMap<SavedServerProfile, java.util.ArrayDeque<DefaultMutableTreeNode>>();
            for (DefaultMutableTreeNode node : originalServers) {
                var server = (ServerNode) node.getUserObject();
                if (server.persisted()) {
                    savedServers.computeIfAbsent(server.profile(), ignored -> new java.util.ArrayDeque<>()).add(node);
                } else {
                    localRoot.add(node);
                }
            }
            var nodes = java.util.Collections.list(localRoot.preorderEnumeration());
            for (var element : nodes) {
                var node = (DefaultMutableTreeNode) element;
                if (node.getUserObject() instanceof ServerNode server && server.persisted()) {
                    var originals = savedServers.get(server.profile());
                    if (originals != null && !originals.isEmpty()) {
                        var parent = (DefaultMutableTreeNode) node.getParent();
                        int index = parent.getIndex(node);
                        node.removeFromParent();
                        parent.insert(originals.removeFirst(), index);
                    }
                }
            }
            int index = desktop.root().getIndex(desktop.internalRoot());
            desktop.root().remove(index);
            desktop.root().insert(localRoot, index);
            desktop.internalRoot(localRoot);
            desktop.treeModel().nodeStructureChanged(desktop.root());
            var layout = committed.uiLayoutSettings();
            desktop.manager().restoreExpansion(desktop.tree(), layout.rememberConnectionTreeExpansion(), layout.expandedConnectionNodeKeys());
            var selection = desktop.manager().restoreSelection(desktop.tree(), layout.selectedConnectionNodeKey());
            desktop.tree().scrollPathToVisible(selection);
            desktop.publishAuthority();
            desktop.tree().repaint();
            recoveryFailed = false;
            desktop.recoverySucceeded();
        } catch (RuntimeException reconciliationFailure) {
            log.warn("Connection tree recovery failed type={}", reconciliationFailure.getClass().getSimpleName());
            desktop.clearAuthority();
        }
        if (recoveryFailed) {
            desktop.problem(owner, "Reload connection tree", "CONFIGURATION_RELOAD_REQUIRED",
                    "The edit was saved. Restart Audatty to reload the saved configuration before making more changes.");
        } else {
            desktop.problem(owner, "Reload connection tree", "CONFIGURATION_RELOADED",
                    "The edit was saved and the connection tree was reloaded. Check the current selection before continuing.");
        }
        return !recoveryFailed;
    }
}
