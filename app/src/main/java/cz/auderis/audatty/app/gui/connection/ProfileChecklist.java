package cz.auderis.audatty.app.gui.connection;

import cz.auderis.audatty.settings.ConnectionGroup;

import javax.swing.tree.DefaultMutableTreeNode;
import java.util.LinkedHashSet;
import java.util.Set;

/** Saved groups and profiles as a tree in which a whole branch can be ticked at once. */
public final class ProfileChecklist {
    private ProfileChecklist() {}

    /** A row of the tree; a group has no profile ID. */
    record Entry(String groupId, String profileId, String label) {
        @Override
        public String toString() {
            return label;
        }
    }

    /** Builds the rows in the order of the connection tree and leaves out groups without profiles. */
    static DefaultMutableTreeNode tree(ConnectionGroup group) {
        var node = new DefaultMutableTreeNode(new Entry(group.id(), null, group.name()));
        for (var child : group.groups()) {
            var branch = tree(child);
            if (branch.getChildCount() > 0) {
                node.add(branch);
            }
        }
        for (var server : group.servers()) {
            node.add(new DefaultMutableTreeNode(new Entry(null, server.id(), server.name()), false));
        }
        return node;
    }

    static Set<String> profileIds(DefaultMutableTreeNode node) {
        var ids = new LinkedHashSet<String>();
        var nodes = node.depthFirstEnumeration();
        while (nodes.hasMoreElements()) {
            var entry = (Entry) ((DefaultMutableTreeNode) nodes.nextElement()).getUserObject();
            if (entry.profileId() != null) {
                ids.add(entry.profileId());
            }
        }
        return ids;
    }

    /** Ticks the whole branch, or clears it when all of it is already ticked. */
    static void toggle(DefaultMutableTreeNode node, Set<String> ticked) {
        var ids = profileIds(node);
        if (ticked.containsAll(ids)) {
            ticked.removeAll(ids);
        } else {
            ticked.addAll(ids);
        }
    }

    /** All profiles in the named group and its subgroups, or none when there is no such group. */
    public static Set<String> profileIdsUnder(ConnectionGroup root, String groupId) {
        var nodes = tree(root).depthFirstEnumeration();
        while (nodes.hasMoreElements()) {
            var node = (DefaultMutableTreeNode) nodes.nextElement();
            if (groupId.equals(((Entry) node.getUserObject()).groupId())) {
                return profileIds(node);
            }
        }
        return Set.of();
    }
}
