package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.gui.connection.ConnectionGroupChange;
import cz.auderis.audatty.app.gui.connection.GroupNode;
import cz.auderis.audatty.app.gui.connection.ServerNode;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.settings.*;
import javax.swing.*;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import java.awt.Component;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Owns group changes and the review of their effects on saved profiles. */
final class ConnectionGroupDesktop {
    record Destination(ConnectionGroupChange.Destination destination) {
        @Override public String toString() { return destination.path(); }
    }
    interface Desktop {
        ApplicationSettings settings();
        boolean acceptsSessions();
        Optional<DefaultMutableTreeNode> selected();
        Optional<DefaultMutableTreeNode> selectedGroup();
        boolean protectedRoot(DefaultMutableTreeNode node);
        GroupIdentity groupIdentity(GroupNode group);
        DefaultMutableTreeNode uniqueGroup(GroupIdentity id);
        DefaultTreeModel treeModel();
        boolean commit(JFrame frame, Component owner, ApplicationSettings base, ConfigurationTree tree, Runnable publish);
        void reveal(DefaultMutableTreeNode node);
        void showSelected(JFrame frame);
        void problem(Component owner, String operation, String reason, String recovery);
    }
    private final Desktop desktop;
    ConnectionGroupDesktop(Desktop desktop) { this.desktop = desktop; }

    static Destination[] destinations(ConnectionGroup root, GroupIdentity excluded) {
        return ConnectionGroupChange.destinations(root).stream()
                .filter(choice -> !choice.group().equals(excluded) && (excluded == null || !choice.ancestors().contains(excluded)))
                .map(Destination::new).toArray(Destination[]::new);
    }

    private static int insertionIndex(DefaultMutableTreeNode parent) {
        int index = 0;
        while (index < parent.getChildCount()
                && ((DefaultMutableTreeNode) parent.getChildAt(index)).getUserObject() instanceof GroupNode) index++;
        return index;
    }

    void addGroup(JFrame frame) {
        desktop.selectedGroup().ifPresent(parent -> {
            var base = desktop.settings();
            var label = ResizableOptionPane.showInputDialog(frame, "Group name", "Add Group", JOptionPane.PLAIN_MESSAGE);
            if (label == null) {
                return;
            }
            var groupId = UUID.randomUUID().toString();
            try {
                var tree = GroupEdits.create(base.configurationTree(), desktop.groupIdentity((GroupNode) parent.getUserObject()),
                        groupId, label);
                var child = new DefaultMutableTreeNode(new GroupNode(groupId, label.strip(),
                        InheritableTerminalPreferences.empty(), InheritableAuthenticationSettings.empty()));
                desktop.commit(frame, frame, base, tree, () -> {
                    desktop.treeModel().insertNodeInto(child, parent, insertionIndex(parent));
                    desktop.reveal(child);
                });
            } catch (IllegalArgumentException failure) {
                desktop.problem(frame, "Add group", "INVALID_GROUP", "Choose a valid local parent group and enter a name.");
            }
        });
    }

    void rename(JFrame frame) {
        var selected = desktop.selected().filter(node -> node.getUserObject() instanceof GroupNode group
                && group.persisted() && !desktop.protectedRoot(node)).orElse(null);
        if (selected == null) {
            desktop.problem(frame, "Rename group", "GROUP_REQUIRED", "Select a local group below Connections and try again.");
            return;
        }
        var group = (GroupNode) selected.getUserObject();
        var base = desktop.settings();
        var label = ResizableOptionPane.showInputDialog(frame, "New group name", "Rename Group", JOptionPane.PLAIN_MESSAGE);
        if (label == null) {
            return;
        }
        try {
            var candidate = GroupEdits.rename(base.configurationTree(), desktop.groupIdentity(group), label);
            desktop.commit(frame, frame, base, candidate, () -> {
                group.name(label.strip());
                desktop.treeModel().nodeChanged(selected);
                desktop.showSelected(frame);
            });
        } catch (IllegalArgumentException failure) {
            desktop.problem(frame, "Rename group", "GROUP_RENAME_REJECTED", "Enter a valid name for a unique local group.");
        }
    }

    void move(JFrame frame) {
        var node = desktop.selected().filter(candidate -> !desktop.protectedRoot(candidate)).orElse(null);
        if (node == null || !(node.getUserObject() instanceof GroupNode group && group.persisted()
                || node.getUserObject() instanceof ServerNode server && server.persisted())) {
            desktop.problem(frame, "Move connection", "LOCAL_TARGET_REQUIRED", "Select a local saved profile or group, then choose Move to Group.");
            return;
        }
        var base = desktop.settings();
        var target = node.getUserObject() instanceof GroupNode group ? desktop.groupIdentity(group) : null;
        var destination = chooseDestination(frame, base.rootGroup(), target, "Move to Group");
        if (destination == null) {
            return;
        }
        var newParent = desktop.uniqueGroup(destination);
        if (newParent == null || node.getParent() == newParent) {
            desktop.problem(frame, "Move connection", "CHOOSE_OTHER_GROUP", "Choose a different local destination group.");
            return;
        }
        try {
            var candidate = target != null ? GroupEdits.move(base.configurationTree(), target, destination)
                    : GroupEdits.moveProfile(base.configurationTree(),
                    new EffectiveConnectionExplanation.ProfileIdentity("internal", ((ServerNode) node.getUserObject()).profile().id()), destination);
            if (confirmGroupChange(frame, "Move connection", "Move", "Move the selected item and keep its identity?", base, candidate)) {
                desktop.commit(frame, frame, base, candidate, () -> {
                    moveTreeNode(node, newParent);
                    desktop.reveal(node);
                });
            }
        } catch (IllegalArgumentException failure) {
            desktop.problem(frame, "Move connection", "GROUP_MOVE_REJECTED",
                    "The move could not be reviewed. Check for duplicate profile or group IDs and select the destination again.");
        }
    }

    void remove(JFrame frame) {
        var selected = desktop.selected().filter(node -> node.getUserObject() instanceof GroupNode group
                && group.persisted() && !desktop.protectedRoot(node)).orElse(null);
        if (selected == null) {
            desktop.problem(frame, "Remove group", "GROUP_REQUIRED", "Select an Audatty-owned group below Connections and try again.");
            return;
        }
        var base = desktop.settings();
        var target = desktop.groupIdentity((GroupNode) selected.getUserObject());
        var children = java.util.Collections.list(selected.children()).stream()
                .map(DefaultMutableTreeNode.class::cast).toList();
        var destination = children.isEmpty() ? null : chooseDestination(frame, base.rootGroup(), target, "Move Group Contents");
        if (!children.isEmpty() && destination == null) {
            return;
        }
        var newParent = destination == null ? (DefaultMutableTreeNode) selected.getParent() : desktop.uniqueGroup(destination);
        if (newParent == null) {
            return;
        }
        try {
            var candidate = GroupEdits.remove(base.configurationTree(), target, destination);
            String message = children.isEmpty() ? "Remove the empty group and its tag assignments?"
                    : "Remove the group and move its child groups and profiles to the reviewed destination?";
            if (confirmGroupChange(frame, "Remove group", "Remove Group", message, base, candidate)) {
                desktop.commit(frame, frame, base, candidate, () -> {
                    children.forEach(child -> moveTreeNode(child, newParent));
                    desktop.treeModel().removeNodeFromParent(selected);
                    desktop.reveal(newParent);
                });
            }
        } catch (IllegalArgumentException failure) {
            desktop.problem(frame, "Remove group", "GROUP_REMOVE_REJECTED",
                    "Check for duplicate group or profile IDs and choose a local destination outside the selected group.");
        }
    }

    private GroupIdentity chooseDestination(JFrame frame, ConnectionGroup root, GroupIdentity excluded, String title) {
        var destinations = destinations(root, excluded);
        if (destinations.length == 0) {
            desktop.problem(frame, title, "NO_LOCAL_DESTINATIONS", "Create a local group outside the selected group and try again.");
            return null;
        }
        var choices = new javax.swing.JComboBox<>(destinations);
        choices.getAccessibleContext().setAccessibleName("Destination group");
        Object[] options = {"OK", "Cancel"};
        if (ResizableOptionPane.showOptionDialog(frame, HelpSurfaces.withHelp(new Object[]{"Destination group", choices}, "connection.move-group"), title,
                JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, options, options[0], choices) != 0) return null;
        return ((Destination) choices.getSelectedItem()).destination().group();
    }

    private boolean confirmGroupChange(JFrame frame, String title, String action, String description,
                                       ApplicationSettings before, ConfigurationTree candidate) {
        List<ConnectionGroupChange.Impact> impacts;
        try {
            impacts = ConnectionSettingsWriter.runWithProgress(frame, "Reviewing Connection Changes", "Reviewing affected profiles…",
                    () -> ConnectionGroupChange.preview(before, candidate));
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            return false;
        } catch (java.util.concurrent.ExecutionException failure) {
            throw new IllegalArgumentException("The affected profiles could not be reviewed.");
        }
        if (desktop.settings() != before || !desktop.acceptsSessions()) {
            desktop.problem(frame, title, "EDIT_STALE",
                    "The configuration changed during review. Reopen the edit and review the current settings.");
            return false;
        }
        var message = new StringBuilder(description).append("\n\nProfiles affected: ").append(impacts.size());
        for (var impact : impacts) {
            message.append("\n\n").append(impact.profileName())
                    .append("\n").append(impact.beforePath()).append(" → ").append(impact.afterPath());
            for (var change : impact.changes()) {
                message.append("\n").append(change.label()).append(": ").append(change.before()).append(" → ").append(change.after());
            }
        }
        var text = new javax.swing.JTextArea(message.toString(), Math.clamp(5 + impacts.size() * 3, 7, 20), 60);
        text.setEditable(false);
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        text.setCaretPosition(0);
        return ResizableOptionPane.confirm(frame, new javax.swing.JScrollPane(text), title, action, JOptionPane.QUESTION_MESSAGE);
    }

    private void moveTreeNode(DefaultMutableTreeNode node, DefaultMutableTreeNode parent) {
        desktop.treeModel().removeNodeFromParent(node);
        int index = node.getUserObject() instanceof GroupNode ? insertionIndex(parent) : parent.getChildCount();
        desktop.treeModel().insertNodeInto(node, parent, index);
    }
}
