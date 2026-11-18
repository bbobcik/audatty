package cz.auderis.audatty.app.gui.session;

import cz.auderis.audatty.app.gui.connection.*;
import cz.auderis.audatty.settings.*;
import javax.swing.JTree;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.TreePath;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Resolves tree identities, selection and inherited connection settings. */
public final class ConnectionTreeLookup {
    interface Desktop {
        ApplicationSettings settings();
        DefaultMutableTreeNode root();
        DefaultMutableTreeNode internalRoot();
        JTree tree();
        ConnectionManagerModel manager();
    }
    private final Desktop desktop;
    ConnectionTreeLookup(Desktop desktop) { this.desktop = desktop; }

    public ConnectionNodeKey connectionNodeKey(Object userObject) {
        if (userObject instanceof ApplicationNode) {
            return ConnectionNodeKey.application();
        }
        if (userObject instanceof GroupNode groupNode) {
            return ConnectionNodeKey.group(groupNode.persisted() ? "internal" : groupNode.id(), groupNode.id());
        }
        if (userObject instanceof ServerNode serverNode) {
            return ConnectionNodeKey.server(serverNode.sourceId(), serverNode.profile().id());
        }
        if (userObject instanceof ActiveSessionNode sessionNode) {
            return ConnectionNodeKey.session(sessionNode.id());
        }
        throw new IllegalArgumentException("Unsupported connection tree node: " + userObject);
    }

    public String selectedConnectionNodeKey() {
        if (desktop.manager() == null) {
            return UiLayoutSettings.APPLICATION_NODE_KEY;
        }
        return selectedTreeNode()
                .map(desktop.manager()::key)
                .filter(key -> !key.runtimeOnly())
                .map(ConnectionNodeKey::externalForm)
                .orElse(UiLayoutSettings.APPLICATION_NODE_KEY);
    }

    public Optional<DefaultMutableTreeNode> selectedTreeNode() {
        TreePath path = desktop.tree() == null ? null : desktop.tree().getSelectionPath();
        if (path == null) {
            return Optional.empty();
        }
        return Optional.of((DefaultMutableTreeNode) path.getLastPathComponent());
    }

    public boolean isProtectedRootNode(DefaultMutableTreeNode node) {
        return node == desktop.root() || node == desktop.internalRoot();
    }

    public Optional<DefaultMutableTreeNode> selectedGroupTreeNode() {
        return selectedTreeNode().flatMap(node -> {
            Object userObject = node.getUserObject();
            if (userObject instanceof GroupNode groupNode && groupNode.persisted()) {
                return Optional.of(node);
            }
            if (userObject instanceof ServerNode || userObject instanceof ActiveSessionNode) {
                DefaultMutableTreeNode parent = (DefaultMutableTreeNode) node.getParent();
                while (parent != null && (!(parent.getUserObject() instanceof GroupNode groupNode) || !groupNode.persisted())) {
                    parent = (DefaultMutableTreeNode) parent.getParent();
                }
                return Optional.ofNullable(parent);
            }
            return Optional.empty();
        });
    }

    public DefaultMutableTreeNode findNode(Object userObject) {
        return findNode(desktop.root(), userObject);
    }

    public DefaultMutableTreeNode findNode(DefaultMutableTreeNode node, Object userObject) {
        if (node.getUserObject() == userObject) {
            return node;
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            DefaultMutableTreeNode found = findNode((DefaultMutableTreeNode) node.getChildAt(i), userObject);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    public EffectiveConnectionSettings effectiveSettings(ServerNode serverNode) {
        return EffectiveConnectionSettings.resolve(desktop.settings(), ancestorGroups(serverNode), serverNode.profile(), identity(serverNode));
    }

    public List<DisplayAppearanceResolver.Layer> appearanceLayers(ServerNode server) {
        var layers = groupAppearanceLayers(findNode(server), server.sourceId());
        layers.add(new DisplayAppearanceResolver.Layer(appearanceScope(server), server.profile().terminalPreferences()));
        return List.copyOf(layers);
    }

    public List<DisplayAppearanceResolver.Layer> appearanceLayers(GroupNode group) {
        return List.copyOf(groupAppearanceLayers(findNode(group), connectionNodeKey(group).sourceId()));
    }

    public static DisplayAppearanceProfile.Scope appearanceScope(ServerNode server) {
        return server.importedHost() == null ? DisplayAppearanceProfile.Scope.connection(identity(server))
                : DisplayAppearanceProfile.Scope.imported(server.sourceId(), server.importedHost().pattern());
    }

    private static List<DisplayAppearanceResolver.Layer> groupAppearanceLayers(DefaultMutableTreeNode row, String source) {
        var layers = new ArrayList<DisplayAppearanceResolver.Layer>();
        if (row != null) {
            for (var part : row.getPath()) {
                if (((DefaultMutableTreeNode) part).getUserObject() instanceof GroupNode group) {
                    var scope = DisplayAppearanceProfile.Scope.group(new GroupIdentity(source, group.id()));
                    layers.add(new DisplayAppearanceResolver.Layer(scope, group.terminalPreferences()));
                }
            }
        }
        return layers;
    }

    public EffectiveConnectionExplanation explainEffectiveSettings(ServerNode server) {
        List<ServerNode> candidates = configurationServers();
        return ConnectionTreeSnapshot.explainEffectiveSettings(desktop.settings(), findNode(server) == null ? List.of() : ancestorGroups(server),
                server, candidates);
    }

    public List<ServerNode> configurationServers() {
        var nodes = desktop.root().preorderEnumeration();
        List<ServerNode> candidates = new ArrayList<>();
        while (nodes.hasMoreElements()) {
            if (((DefaultMutableTreeNode) nodes.nextElement()).getUserObject() instanceof ServerNode candidate) {
                candidates.add(candidate);
            }
        }
        return candidates;
    }

    public boolean isEditableVisualProfile(ServerNode server) {
        if (findNode(server) == null || !ConnectionTreeSnapshot.isUniqueProfile(server, configurationServers())) {
            return false;
        }
        if (server.persisted()) {
            return true;
        }
        var host = server.importedHost();
        return host != null && desktop.settings().configurationTree().virtualServerOverlays().stream()
                .filter(overlay -> ConnectionTreeSnapshot.overlayMatches(overlay, server.sourceId(), host.pattern())).limit(2).count() <= 1;
    }

    public boolean isUniqueLocalGroup(GroupNode group) {
        if (!group.persisted() || findNode(group) == null) {
            return false;
        }
        int matches = 0;
        var nodes = desktop.internalRoot().preorderEnumeration();
        while (nodes.hasMoreElements()) {
            if (((DefaultMutableTreeNode) nodes.nextElement()).getUserObject() instanceof GroupNode candidate
                    && candidate.persisted() && candidate.id().equals(group.id()) && ++matches > 1) {
                return false;
            }
        }
        return matches == 1;
    }

    public TerminalPreferences ancestorTerminalPreferences(ServerNode serverNode) {
        return ancestorEffectiveSettings(serverNode).terminalPreferences();
    }

    public TerminalPreferences ancestorTerminalPreferences(GroupNode groupNode) {
        TerminalPreferences resolved = desktop.settings().terminalPreferences();
        DefaultMutableTreeNode groupTreeNode = findNode(groupNode);
        if (groupTreeNode == null) {
            return resolved;
        }
        TreePath path = new TreePath(groupTreeNode.getPath());
        for (Object component : path.getPath()) {
            DefaultMutableTreeNode treeNode = (DefaultMutableTreeNode) component;
            if (treeNode == groupTreeNode) {
                break;
            }
            if (treeNode.getUserObject() instanceof GroupNode ancestor) {
                resolved = ancestor.terminalPreferences().applyTo(resolved);
            }
        }
        return resolved;
    }

    public EffectiveConnectionSettings ancestorEffectiveSettings(ServerNode serverNode) {
        return EffectiveConnectionSettings.resolve(desktop.settings(), ancestorGroups(serverNode), null, identity(serverNode));
    }

    private static EffectiveConnectionExplanation.ProfileIdentity identity(ServerNode node) {
        return new EffectiveConnectionExplanation.ProfileIdentity(node.sourceId(), node.profile().id());
    }

    List<ConnectionGroup> ancestorGroups(ServerNode serverNode) {
        DefaultMutableTreeNode serverTreeNode = findNode(serverNode);
        List<ConnectionGroup> groups = new ArrayList<>();
        if (serverTreeNode == null) return groups;
        TreePath path = new TreePath(serverTreeNode.getPath());
        for (Object component : path.getPath()) {
            DefaultMutableTreeNode treeNode = (DefaultMutableTreeNode) component;
            if (treeNode.getUserObject() instanceof GroupNode groupNode) {
                groups.add(ConnectionTreeSnapshot.toConnectionGroup(groupNode, treeNode));
            }
        }
        return groups;
    }
}
