package cz.auderis.audatty.app.gui.connection;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.settings.*;
import cz.auderis.audatty.ssh.*;
import org.slf4j.Logger;
import javax.swing.*;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import java.awt.Component;
import java.io.IOException;
import java.util.List;
import java.util.UUID;

/** Owns the ad-hoc connection dialog and its remembered defaults. */
public final class AdHocConnectionDesktop {
    public interface Desktop {
        ApplicationSettings settings();
        void settings(ApplicationSettings settings);
        boolean canLeaveEditor();
        boolean acceptsSessions();
        boolean writable(Component owner);
        DefaultMutableTreeNode internalRoot();
        List<ServerNode> servers();
        DefaultTreeModel treeModel();
        void open(JFrame frame, ServerNode server, SshConnectionParameters parameters);
    }
    private final ApplicationSettingsStore store;
    private final Desktop desktop;
    private final Logger log;
    public AdHocConnectionDesktop(ApplicationSettingsStore store, Desktop desktop, Logger log) {
        this.store = store;
        this.desktop = desktop;
        this.log = log;
    }

    public void show(JFrame frame) {
        if (!desktop.canLeaveEditor()) return;
        log.info("Ad-hoc connect flow requested");
        try {
            ApplicationSettings current = store.load();
            new ConnectDialog().show(frame, current)
                               .ifPresent(parameters -> {
                                   if (!desktop.acceptsSessions()) {
                                       return;
                                   }
                                   if (!desktop.writable(frame)) {
                                       return;
                                   }
                                   try {
                                       var latest = desktop.settings();
                                       var candidate = new ApplicationSettings(latest.applicationName(), parameters.host(), parameters.port(), parameters.username(), privateKeyFile(parameters), latest.scrollbackSize(), latest.terminalPreferences(), latest.configurationTree()
                                               .withInternalRoot(ConnectionTreeSnapshot.toConnectionGroup((GroupNode) desktop.internalRoot().getUserObject(), desktop.internalRoot()))
                                               .withVirtualServerOverlays(ConnectionTreeSnapshot.virtualServerOverlays(desktop.settings(), desktop.servers())), latest.mcpSettings(), latest.inputSequences(), latest.presentationSettings(), latest.sensitiveTextEntries())
                                               .withUiLayoutSettings(latest.uiLayoutSettings())
                                               .withSystemPreferences(latest.systemPreferences());
                                       store.save(candidate);
                                       desktop.settings(candidate);
                                       log.debug("Remembered last ad-hoc connection target host={} port={} username={}", parameters.host(), parameters.port(), parameters.username());
                                   } catch (IOException exception) {
                                       log.warn("Unable to remember last ad-hoc connection target", exception);
                                   }
                                   log.info("Ad-hoc saved server node created host={} port={} username={}", parameters.host(), parameters.port(), parameters.username());
                                   final String serverId = UUID.randomUUID()
                                                               .toString();
                                   final SavedServerAuthentication savedAuthentication = authentication(parameters);
                                   final String privateKeyFile = privateKeyFile(parameters);
                                   final SavedServerProfile serverProfile = new SavedServerProfile(serverId, parameters.host(), parameters.host(), parameters.port(), parameters.username(), savedAuthentication, privateKeyFile, "", "", InheritableTerminalPreferences.empty(), McpAccessPreset.OFF, AntiIdleSettings.disabled(), SshKeepaliveSettings.disabled(), List.of());
                                   ServerNode serverNode = new ServerNode(serverProfile, false);
                                   DefaultMutableTreeNode treeNode = new DefaultMutableTreeNode(serverNode);
                                   desktop.internalRoot().add(treeNode);
                                   desktop.treeModel().nodesWereInserted(desktop.internalRoot(), new int[] { desktop.internalRoot().getIndex(treeNode) });
                                   desktop.open(frame, serverNode, parameters);
                               });
        } catch (IOException exception) {
            log.warn("Unable to load settings for ad-hoc connect flow", exception);
            ResizableOptionPane.showMessageDialog(frame, HelpSurfaces.problem(frame, exception.getMessage(), "SETTINGS_READ_FAILED"),
                    "Settings Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private String privateKeyFile(SshConnectionParameters parameters) {
        return switch (parameters.authentication()) {
            case SshAuthentication.Password ignored -> "";
            case SshAuthentication.KeyboardInteractive ignored -> "";
            case SshAuthentication.AgentIdentity ignored -> "";
            case SshAuthentication.PublicKeyFile publicKey -> publicKey.privateKeyFile()
                                                                       .toString();
        };
    }

    private SavedServerAuthentication authentication(SshConnectionParameters parameters) {
        return switch (parameters.authentication()) {
            case SshAuthentication.Password ignored -> SavedServerAuthentication.PASSWORD;
            case SshAuthentication.KeyboardInteractive ignored -> SavedServerAuthentication.KEYBOARD_INTERACTIVE;
            case SshAuthentication.AgentIdentity ignored -> throw new IllegalArgumentException("Local SSH agent is unavailable in this desktop profile");
            case SshAuthentication.PublicKeyFile ignored -> SavedServerAuthentication.PUBLIC_KEY;
        };
    }
}
