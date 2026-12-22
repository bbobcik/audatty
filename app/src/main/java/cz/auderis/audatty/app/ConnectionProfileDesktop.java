package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.gui.connection.*;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.app.gui.session.SavedConnectionDesktopFlow;
import cz.auderis.audatty.app.session.ExecutionContext;
import cz.auderis.audatty.settings.*;
import javax.swing.*;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import java.awt.Component;
import java.io.IOException;
import java.util.Optional;

/** Owns creation and copying of saved connection profiles. */
final class ConnectionProfileDesktop {
    interface Desktop {
        ApplicationSettings settings();
        boolean canLeaveEditor();
        Optional<DefaultMutableTreeNode> selectedGroup();
        DefaultMutableTreeNode internalRoot();
        DefaultMutableTreeNode findNode(Object item);
        Optional<DefaultMutableTreeNode> uniqueProfile(ConnectionNodeKey key);
        DefaultMutableTreeNode uniqueGroup(GroupIdentity id);
        GroupIdentity groupIdentity(GroupNode group);
        ConnectionNodeKey key(ServerNode server);
        ExecutionContext.Environment environment(ServerNode server);
        boolean inventoryCurrent(ServerNode server);
        DefaultTreeModel treeModel();
        boolean commit(JFrame frame, Component owner, ApplicationSettings base, ConfigurationTree tree, Runnable publish);
        boolean showEditor(JFrame frame, DefaultMutableTreeNode row);
        void status(String message);
        void problem(Component owner, String operation, String reason, String recovery);
    }
    private final Desktop desktop;
    ConnectionProfileDesktop(Desktop desktop) { this.desktop = desktop; }

    void addServer(JFrame frame) {
        if (!desktop.canLeaveEditor()) return;
        desktop.selectedGroup().ifPresent(parent -> {
            SavedServerProfile profile = SavedServerProfile.password("New Server", "localhost", 22, "");
            storeNewProfile(frame, parent, profile, true);
        });
    }

    void saveTemporaryAsProfile(JFrame frame, ServerNode temporary) {
        var row = desktop.findNode(temporary);
        if (row == null || !temporary.isTemporary()) return;
        var reviewed = temporary.profile();
        var name = new javax.swing.JTextField(reviewed.name(), 28);
        var naming = new javax.swing.JLabel("Profile name");
        naming.setLabelFor(name);
        var details = new javax.swing.JTextArea(SavedConnectionDesktopFlow.endpoint(reviewed) + "\nAuthentication: "
                + java.util.Objects.toString(reviewed.authentication(), "Inherited"), 2, 34);
        details.setEditable(false);
        Object[] options = {"Save Profile", "Cancel"};
        if (ResizableOptionPane.showOptionDialog(frame, HelpSurfaces.withHelp(new Object[]{naming, name, details}, "connection.save-profile"),
                "Save as Profile", JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE,
                null, options, options[1]) != 0 || desktop.findNode(temporary) != row || temporary.profile() != reviewed) return;
        try {
            var created = new SavedServerProfile("", name.getText().strip(), reviewed.host(), reviewed.port(), reviewed.username(),
                    reviewed.authentication(), reviewed.privateKeyFile(), "", reviewed.terminalPreferences());
            if (storeNewProfile(frame, desktop.internalRoot(), created, false)) {
                desktop.status("Saved profile " + created.name() + " for future connections and workspaces.");
            }
        } catch (IllegalArgumentException rejected) {
            desktop.problem(frame, "Save temporary connection", "INVALID_PROFILE",
                    "Enter a profile name and check the connection endpoint.");
        }
    }

    private boolean storeNewProfile(JFrame frame, DefaultMutableTreeNode parent, SavedServerProfile profile, boolean edit) {
        var base = desktop.settings();
        var parentGroup = (GroupNode) parent.getUserObject();
        try {
            var tree = GroupEdits.addProfile(base.configurationTree(), desktop.groupIdentity(parentGroup), profile);
            var child = new DefaultMutableTreeNode(new ServerNode(profile, true));
            if (!desktop.commit(frame, frame, base, tree, () ->
                    desktop.treeModel().insertNodeInto(child, parent, parent.getChildCount()))) return false;
            if (edit) desktop.showEditor(frame, child);
            return true;
        } catch (IllegalArgumentException rejected) {
            desktop.problem(frame, "Add profile", "PROFILE_ADD_REJECTED", "Select a unique local group and try again.");
            return false;
        }
    }

    boolean canCopyVirtualProfile(ServerNode server) {
        return server.importedHost() != null || server.inventoryTarget() != null && desktop.inventoryCurrent(server);
    }

    void copyVirtualProfile(JFrame frame, ServerNode server) {
        if (!desktop.canLeaveEditor()) return;
        var key = desktop.key(server);
        var source = desktop.uniqueProfile(key).filter(row -> row.getUserObject() == server).orElse(null);
        if (source == null || !canCopyVirtualProfile(server)) {
            desktop.problem(frame, "Copy virtual profile", "SOURCE_UNAVAILABLE",
                    "Select a current, unambiguous source profile and try again.");
            return;
        }
        var base = desktop.settings();
        var reviewed = server.profile();
        var environment = desktop.environment(server);
        var destinations = ConnectionGroupDesktop.destinations(base.rootGroup(), null);
        if (destinations.length == 0) {
            desktop.problem(frame, "Copy virtual profile", "NO_LOCAL_DESTINATIONS", "Create a local destination group and try again.");
            return;
        }

        var name = new javax.swing.JTextField(reviewed.name(), 28);
        var group = new javax.swing.JComboBox<>(destinations);
        desktop.selectedGroup().map(node -> desktop.groupIdentity((GroupNode) node.getUserObject())).ifPresent(selectedGroup ->
            java.util.Arrays.stream(destinations).filter(choice -> choice.destination().group().equals(selectedGroup))
                    .findFirst().ifPresent(group::setSelectedItem));
        var dialog = new javax.swing.JPanel(cz.auderis.audatty.app.gui.GuiLayouts.settingsForm());
        var sourceAddress = new javax.swing.JTextField(SavedConnectionDesktopFlow.endpoint(reviewed), 28);
        sourceAddress.setEditable(false);
        var sourceLabel = new javax.swing.JLabel("Source endpoint");
        sourceLabel.setLabelFor(sourceAddress);
        dialog.add(sourceLabel);
        dialog.add(sourceAddress, "growx, wrap");
        var nameLabel = new javax.swing.JLabel("Profile name");
        nameLabel.setLabelFor(name);
        dialog.add(nameLabel);
        dialog.add(name, "growx, wrap");
        var groupLabel = new javax.swing.JLabel("Destination group");
        groupLabel.setLabelFor(group);
        dialog.add(groupLabel);
        dialog.add(group, "growx, wmax 480, wrap");
        dialog.add(new javax.swing.JLabel("The local profile is edited separately from its source."), "span, wrap");
        Object[] options = {"Copy Profile", "Cancel"};
        if (ResizableOptionPane.showOptionDialog(frame, HelpSurfaces.withHelp(dialog, "connection.copy-local"), "Copy to Local Profile",
                JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, options, options[0]) != 0) return;

        var destination = (ConnectionGroupDesktop.Destination) group.getSelectedItem();
        var parent = destination == null ? null : desktop.uniqueGroup(destination.destination().group());
        if (desktop.settings() != base || desktop.findNode(server) != source || desktop.uniqueProfile(key).orElse(null) != source
                || server.profile() != reviewed || !canCopyVirtualProfile(server) || parent == null
                || desktop.environment(server) != environment) {
            desktop.problem(frame, "Copy virtual profile", "EDIT_STALE",
                    "The source or destination changed. Reopen the copy dialog and review the current configuration.");
            return;
        }
        String label = name.getText().strip();
        if (label.isEmpty()) {
            desktop.problem(frame, "Copy virtual profile", "PROFILE_NAME_REQUIRED", "Enter a name for the local profile and try again.");
            return;
        }
        var created = new SavedServerProfile("", label, reviewed.host(), reviewed.port(), reviewed.username(),
                reviewed.authentication(), reviewed.privateKeyFile(), reviewed.startupCommand(), reviewed.presentationTitle(),
                reviewed.terminalPreferences(), McpAccessPreset.OFF, reviewed.antiIdleSettings(), reviewed.keepaliveSettings(),
                reviewed.portForwardingRules());
        if (storeNewProfile(frame, parent, created, true)) {
            if (environment != ExecutionContext.Environment.UNSPECIFIED) {
                try {
                    LocalEnvironmentSettings.write(ConnectionNodeKey.server("internal", created.id()).externalForm(), environment);
                } catch (IOException | RuntimeException failure) {
                    desktop.problem(frame, "Copy profile environment", "ENVIRONMENT_WRITE_FAILED",
                            "The profile was copied. Set its environment under Connections > Set Profile Environment.");
                    return;
                }
            }
            desktop.status("Copied " + label + " to " + destination.destination().path());
        }
    }
}
