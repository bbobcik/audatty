package cz.auderis.audatty.app.gui.connection;

import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.settings.*;
import org.slf4j.Logger;
import javax.swing.*;
import javax.swing.tree.DefaultMutableTreeNode;
import java.awt.Component;
import java.io.IOException;

/** Loads the OpenSSH source and manages its alias display preference. */
public final class OpenSshSourceDesktop {
    public interface Desktop {
        ApplicationSettings settings();
        void settings(ApplicationSettings settings);
        boolean acceptsSessions();
        boolean writable(Component owner);
        UiLayoutSettings layout(JFrame frame);
        JTree tree();
        ConnectionManagerModel manager();
        OpenSshAliasTreeModel aliases();
    }
    private final ApplicationSettingsStore store;
    private final Desktop desktop;
    private final Logger log;
    public OpenSshSourceDesktop(ApplicationSettingsStore store, Desktop desktop, Logger log) {
        this.store = store; this.desktop = desktop; this.log = log;
    }

    public DefaultMutableTreeNode addSource(DefaultMutableTreeNode parent) {
        boolean enabled = desktop.settings().configurationTree()
                                  .sources()
                                  .stream()
                                  .anyMatch(source -> source.type() == ConfigurationSourceType.SSH_CONFIG && source.enabled());
        if (!enabled) {
            return null;
        }
        GroupNode group = new GroupNode("ssh-config", "OpenSSH config", InheritableTerminalPreferences.empty(),
                InheritableAuthenticationSettings.empty(), ConfigurationSourceType.SSH_CONFIG, false);
        DefaultMutableTreeNode groupNode = new DefaultMutableTreeNode(group);
        parent.add(groupNode);
        try {
            var snapshot = SshConfigVirtualSource.userDefault().inspect();
            var configuration = snapshot.configuration();
            if (!snapshot.present()) {
                group.sourceStatus(OperationDiagnostics.report(log, "Import OpenSSH profiles", "CONFIG_NOT_FOUND",
                        "No OpenSSH config was found at startup. To import profiles, create ~/.ssh/config and restart Audatty."));
            } else if (configuration.hosts().isEmpty()) {
                group.sourceStatus(OperationDiagnostics.report(log, "Import OpenSSH profiles", "NO_SUPPORTED_HOSTS",
                        "The OpenSSH file contains no supported host entries. Add a named Host entry and restart Audatty to import it."));
            } else {
                group.sourceStatus("Read at application startup");
            }
            for (SshConfigHost host : configuration.hosts()) {
                VirtualServerOverlay overlay = desktop.settings().configurationTree()
                                                       .overlay("ssh-config", host.pattern())
                                                       .orElseGet(() -> VirtualServerOverlay.empty("ssh-config", host.pattern()));
                groupNode.add(new DefaultMutableTreeNode(new ServerNode(host.toProfile(overlay), false, "ssh-config",
                        host, configuration.outOfScope())));
            }
            log.info("OpenSSH config virtual group loaded hostCount={}", configuration.hosts().size());
        } catch (IOException exception) {
            group.sourceStatus(OperationDiagnostics.report(log, "Import OpenSSH profiles", exception.getClass().getSimpleName(),
                    "The OpenSSH config could not be read. Check that ~/.ssh/config is readable and correctly formatted, then restart Audatty."));
        }
        return groupNode;
    }

    public boolean saveView(JFrame frame, boolean firstOnly) {
        if (!desktop.acceptsSessions() || !desktop.writable(frame)) {
            return false;
        }
        var candidate = desktop.settings().withUiLayoutSettings(desktop.layout(frame).withShowFirstOpenSshAliasOnly(firstOnly));
        try {
            store.save(candidate);
        } catch (IOException failure) {
            String guidance = OperationDiagnostics.forFailure(log, "Save OpenSSH alias display", failure,
                    "The alias display preference could not be saved. Check that Audatty's settings are writable and Credential Migration is complete, then try again.");
            ResizableOptionPane.showMessageDialog(frame, guidance, "OpenSSH Alias Display", JOptionPane.WARNING_MESSAGE);
            return false;
        }
        desktop.settings(candidate);
        applyView(firstOnly);
        log.info("OpenSSH alias display saved firstOnly={}", firstOnly);
        return true;
    }

    public void applyView(boolean firstOnly) {
        var selected = desktop.tree().getSelectionPath();
        var expanded = desktop.manager().expandedKeys(desktop.tree());
        desktop.aliases().setFirstOnly(firstOnly);
        desktop.manager().restoreExpansion(desktop.tree(), true, expanded);
        if (selected != null) {
            desktop.tree().setSelectionPath(selected);
            desktop.tree().expandPath(selected);
        }
    }
}
