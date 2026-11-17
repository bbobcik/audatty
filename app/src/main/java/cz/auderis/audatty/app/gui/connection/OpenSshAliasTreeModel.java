package cz.auderis.audatty.app.gui.connection;

import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreeNode;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Filters only the displayed children of the OpenSSH source. */
@SuppressWarnings("serial") // Live Swing tree state is never serialized.
public final class OpenSshAliasTreeModel extends DefaultTreeModel {
    private static final long serialVersionUID = 1L;

    private final DefaultMutableTreeNode source;
    private final Set<DefaultMutableTreeNode> revealed = new HashSet<>();
    private List<TreeNode> displayedAliases;

    public OpenSshAliasTreeModel(DefaultMutableTreeNode root, DefaultMutableTreeNode source, boolean firstOnly) {
        super(root);
        this.source = source;
        setFirstOnly(firstOnly);
    }

    public void setFirstOnly(boolean firstOnly) {
        if (source == null) {
            return;
        }
        revealed.clear();
        displayedAliases = firstOnly ? compactAliases() : null;
        nodeStructureChanged(source);
    }

    public void reveal(DefaultMutableTreeNode node) {
        if (node != null && displayedAliases != null && node.getParent() == source && !displayedAliases.contains(node)) {
            revealed.add(node);
            displayedAliases = compactAliases();
            fireTreeNodesInserted(this, source.getPath(),
                    new int[]{displayedAliases.indexOf(node)}, new Object[]{node});
        }
    }

    private List<TreeNode> compactAliases() {
        return Collections.list(source.children()).stream()
                .filter(item -> revealed.contains(item) || item.getChildCount() > 0 || !secondary((DefaultMutableTreeNode) item))
                .toList();
    }

    private static boolean secondary(DefaultMutableTreeNode node) {
        return node.getUserObject() instanceof ServerNode server && server.importedHost() != null
                && server.importedHost().secondaryAlias();
    }

    @Override public Object getChild(Object parent, int index) {
        return displayedAliases != null && parent == source ? displayedAliases.get(index) : super.getChild(parent, index);
    }

    @Override public int getChildCount(Object parent) {
        return displayedAliases != null && parent == source ? displayedAliases.size() : super.getChildCount(parent);
    }

    @Override public int getIndexOfChild(Object parent, Object child) {
        return displayedAliases != null && parent == source ? displayedAliases.indexOf(child) : super.getIndexOfChild(parent, child);
    }

    @Override public boolean isLeaf(Object node) {
        return getChildCount(node) == 0;
    }
}
