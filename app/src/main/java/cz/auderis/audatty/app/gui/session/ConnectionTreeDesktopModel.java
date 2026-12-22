package cz.auderis.audatty.app.gui.session;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.gui.connection.ConnectionTreeSnapshot;

import cz.auderis.audatty.app.gui.connection.ApplicationNode;
import cz.auderis.audatty.app.gui.connection.ConnectionManagerModel;
import cz.auderis.audatty.app.gui.connection.ConnectionNodeKey;
import cz.auderis.audatty.app.gui.connection.ConnectionTreeActions;
import cz.auderis.audatty.app.gui.connection.ConnectionTreeCellRenderer;
import cz.auderis.audatty.app.gui.connection.OpenSshAliasTreeModel;
import cz.auderis.audatty.app.gui.connection.ServerNode;
import cz.auderis.audatty.app.session.ExecutionContext;
import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.settings.OrganizationSettings;
import cz.auderis.audatty.settings.TagDefinition;
import cz.auderis.audatty.settings.UiLayoutSettings;

import javax.swing.JPopupMenu;
import javax.swing.JTree;
import javax.swing.ToolTipManager;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/** Owns the live connection tree and its presentation and lookup models. */
public final class ConnectionTreeDesktopModel {
    private final Supplier<ApplicationSettings> settings;
    private final DefaultMutableTreeNode root;
    private DefaultMutableTreeNode internalRoot;
    private final DefaultMutableTreeNode openSshSource;
    private OpenSshAliasTreeModel aliases;
    private ConnectionManagerModel manager;
    private JTree tree;
    private Supplier<ConnectionTreeCellRenderer> rendererFactory;
    private final ConnectionTreeLookup lookup;

    private ActiveSessionNode displayedSession;

    public ConnectionTreeDesktopModel(Supplier<ApplicationSettings> settings,
                               Function<DefaultMutableTreeNode, DefaultMutableTreeNode> openSshSource) {
        this.settings = settings;
        var initial = settings.get();
        root = new DefaultMutableTreeNode(new ApplicationNode(initial.applicationName()));
        internalRoot = ConnectionTreeSnapshot.toTree(initial.rootGroup());
        root.add(internalRoot);
        this.openSshSource = openSshSource.apply(root);
        lookup = new ConnectionTreeLookup(new ConnectionTreeLookup.Desktop() {
            @Override public ApplicationSettings settings() { return ConnectionTreeDesktopModel.this.settings.get(); }
            @Override public DefaultMutableTreeNode root() { return root; }
            @Override public DefaultMutableTreeNode internalRoot() { return internalRoot; }
            @Override public JTree tree() { return tree; }
            @Override public ConnectionManagerModel manager() { return manager; }
        });
    }

    public void initialize(Function<DefaultMutableTreeNode, List<TagDefinition>> tags,
                    Function<ServerNode, ExecutionContext.Environment> environment,
                    Runnable selectionChanged, Consumer<TreePath> activate,
                    Function<TreePath, JPopupMenu> menu) {
        aliases = new OpenSshAliasTreeModel(root, openSshSource,
                settings.get().uiLayoutSettings().showFirstOpenSshAliasOnly());
        manager = new ConnectionManagerModel(root, lookup::connectionNodeKey, aliases);
        tree = new JTree(manager.treeModel());
        HelpSurfaces.mark(tree, "connection.tree");
        tree.getAccessibleContext().setAccessibleName("Connections");
        tree.setRootVisible(true);
        tree.setShowsRootHandles(true);
        rendererFactory = () -> new ConnectionTreeCellRenderer(tags, environment, this::sessionRow);
        tree.setCellRenderer(rendererFactory.get());
        ToolTipManager.sharedInstance().registerComponent(tree);
        tree.addTreeSelectionListener(event -> selectionChanged.run());
        ConnectionTreeActions.install(tree, activate, menu);
    }

    private ConnectionTreeCellRenderer.SessionRow sessionRow(Object value) {
        var row = SessionTreePresentation.row(value);
        return row != null && value == displayedSession ? row.asDisplayed() : row;
    }

    /** Marks the row of the terminal shown in the main window, or no row for null. */
    public void displayedSession(ActiveSessionNode session) {
        if (session == displayedSession) return;
        var previous = displayedSession;
        displayedSession = session;
        // The marker changes the row width, which Swing caches until the node changes.
        for (var changed : new ActiveSessionNode[]{previous, session}) {
            var node = changed == null ? null : lookup.findNode(changed);
            if (node != null) treeModel().nodeChanged(node);
        }
    }

    public void refreshPresentation(OrganizationSettings previous) {
        var current = settings.get().configurationTree().organization();
        if (!previous.profileMemberships().equals(current.profileMemberships())
                || !previous.groupMemberships().equals(current.groupMemberships())) {
            // Swing caches row widths. Replacing the renderer invalidates the sizes while retaining the tree paths.
            tree.setCellRenderer(rendererFactory.get());
        }
        tree.repaint();
    }

    public void restore(UiLayoutSettings layout) {
        manager.restoreExpansion(tree, layout.rememberConnectionTreeExpansion(), layout.expandedConnectionNodeKeys());
        try {
            manager.findNode(ConnectionNodeKey.parse(layout.selectedConnectionNodeKey())).ifPresent(aliases::reveal);
        } catch (IllegalArgumentException ignored) {
            // Selection restore falls back to the application root for unknown keys.
        }
        manager.restoreSelection(tree, layout.selectedConnectionNodeKey());
    }

    public DefaultMutableTreeNode root() { return root; }
    public DefaultMutableTreeNode internalRoot() { return internalRoot; }
    public void internalRoot(DefaultMutableTreeNode root) { internalRoot = root; }
    public OpenSshAliasTreeModel aliases() { return aliases; }
    public ConnectionManagerModel manager() { return manager; }
    public DefaultTreeModel treeModel() { return manager.treeModel(); }
    public JTree tree() { return tree; }
    public ConnectionTreeLookup lookup() { return lookup; }
}
