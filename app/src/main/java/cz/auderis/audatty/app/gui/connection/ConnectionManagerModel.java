package cz.auderis.audatty.app.gui.connection;

import javax.swing.JTree;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * Swing tree model facade for the connection manager.
 */
public final class ConnectionManagerModel {

    private final DefaultMutableTreeNode rootNode;
    private final DefaultTreeModel treeModel;
    private final Function<Object, ConnectionNodeKey> keyResolver;
    private final List<ConnectionManagerListener> listeners = new ArrayList<>();

    public ConnectionManagerModel(DefaultMutableTreeNode rootNode, Function<Object, ConnectionNodeKey> keyResolver) {
        this(rootNode, keyResolver, new DefaultTreeModel(rootNode));
    }

    public ConnectionManagerModel(DefaultMutableTreeNode rootNode, Function<Object, ConnectionNodeKey> keyResolver,
                                  DefaultTreeModel treeModel) {
        this.rootNode = rootNode;
        this.treeModel = treeModel;
        this.keyResolver = keyResolver;
    }

    /**
     * Returns the Swing tree model.
     */
    public DefaultTreeModel treeModel() {
        return treeModel;
    }

    /**
     * Returns the root tree node.
     */
    public DefaultMutableTreeNode rootNode() {
        return rootNode;
    }

    /**
     * Adds a listener for logical selection changes.
     */
    public void addListener(ConnectionManagerListener listener) {
        listeners.add(listener);
    }

    /**
     * Publishes the current tree selection to listeners.
     */
    public void publishSelection(DefaultMutableTreeNode node) {
        selection(node).ifPresent(selection -> listeners.forEach(listener -> listener.selectionChanged(selection)));
    }

    /**
     * Returns the logical selection represented by a Swing node.
     */
    public Optional<ConnectionSelection> selection(DefaultMutableTreeNode node) {
        if (node == null) {
            return Optional.empty();
        }
        Object userObject = node.getUserObject();
        ConnectionNodeKey key = keyResolver.apply(userObject);
        String displayName = userObject == null ? "" : userObject.toString();
        return Optional.of(new ConnectionSelection(key, userObject, displayName));
    }

    /**
     * Returns the stable key for a tree node.
     */
    public ConnectionNodeKey key(DefaultMutableTreeNode node) {
        return keyResolver.apply(node.getUserObject());
    }

    /**
     * Restores tree expansion from persisted logical keys.
     */
    public void restoreExpansion(JTree tree, boolean rememberExpansion, List<String> expandedKeys) {
        if (!rememberExpansion) {
            expandAllRows(tree);
            return;
        }
        List<ConnectionNodeKey> keys = expandedKeys == null ? List.of() : expandedKeys.stream()
                .flatMap(key -> parseOptional(key).stream())
                .toList();
        restoreExpansion(tree, rootNode, keys);
    }

    /**
     * Captures expanded tree nodes as stable logical keys.
     */
    public List<String> expandedKeys(JTree tree) {
        List<String> result = new ArrayList<>();
        collectExpandedKeys(tree, rootNode, result);
        return result;
    }

    /**
     * Restores selection by logical key, falling back to the application root.
     */
    public TreePath restoreSelection(JTree tree, String selectedKey) {
        ConnectionNodeKey key;
        try {
            key = ConnectionNodeKey.parse(selectedKey);
        } catch (IllegalArgumentException exception) {
            key = ConnectionNodeKey.application();
        }
        DefaultMutableTreeNode node = key.runtimeOnly() ? null : findNode(key).orElse(null);
        if (node == null) {
            node = rootNode;
        }
        TreePath path = new TreePath(node.getPath());
        tree.setSelectionPath(path);
        return path;
    }

    /**
     * Finds a tree node by logical key.
     */
    public Optional<DefaultMutableTreeNode> findNode(ConnectionNodeKey key) {
        return findNode(rootNode, key);
    }

    private void restoreExpansion(JTree tree, DefaultMutableTreeNode node, List<ConnectionNodeKey> keys) {
        if (keys.contains(key(node))) {
            tree.expandPath(new TreePath(node.getPath()));
        }
        for (int i = 0; i < treeModel.getChildCount(node); i++) {
            restoreExpansion(tree, (DefaultMutableTreeNode) treeModel.getChild(node, i), keys);
        }
    }

    private void collectExpandedKeys(JTree tree, DefaultMutableTreeNode node, List<String> result) {
        TreePath path = new TreePath(node.getPath());
        ConnectionNodeKey key = key(node);
        if (tree.isExpanded(path) && !key.runtimeOnly()) {
            result.add(key.externalForm());
        }
        for (int i = 0; i < treeModel.getChildCount(node); i++) {
            collectExpandedKeys(tree, (DefaultMutableTreeNode) treeModel.getChild(node, i), result);
        }
    }

    private Optional<DefaultMutableTreeNode> findNode(DefaultMutableTreeNode node, ConnectionNodeKey key) {
        if (key(node).equals(key)) {
            return Optional.of(node);
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            Optional<DefaultMutableTreeNode> found = findNode((DefaultMutableTreeNode) node.getChildAt(i), key);
            if (found.isPresent()) {
                return found;
            }
        }
        return Optional.empty();
    }

    private void expandAllRows(JTree tree) {
        for (int row = 0; row < tree.getRowCount(); row++) {
            tree.expandRow(row);
        }
    }

    private Optional<ConnectionNodeKey> parseOptional(String externalForm) {
        try {
            return Optional.of(ConnectionNodeKey.parse(externalForm));
        } catch (IllegalArgumentException exception) {
            return Optional.empty();
        }
    }
}
