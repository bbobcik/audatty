package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.gui.connection.AdHocConnectionDesktop;
import cz.auderis.audatty.app.gui.sftp.DesktopTransfers;
import cz.auderis.audatty.app.gui.connection.ConnectionTreeRecovery;
import cz.auderis.audatty.app.gui.connection.OpenSshSourceDesktop;
import cz.auderis.audatty.app.gui.session.ConnectionTreeDesktopModel;
import cz.auderis.audatty.app.gui.session.ConnectionTreeLookup;

import cz.auderis.audatty.app.config.ConfigurationEditorPanel;
import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;
import cz.auderis.audatty.app.gui.connection.ConnectionInventory;
import cz.auderis.audatty.app.gui.connection.ConnectionManagerModel;
import cz.auderis.audatty.app.gui.connection.ConnectionNodeKey;
import cz.auderis.audatty.app.gui.connection.GroupNode;
import cz.auderis.audatty.app.gui.connection.OpenSshAliasTreeModel;
import cz.auderis.audatty.app.gui.connection.SavedConnectionAdmission;
import cz.auderis.audatty.app.gui.connection.ServerNode;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.app.gui.presentation.PresentationWindow;
import cz.auderis.audatty.app.gui.session.ActiveSessionNode;
import cz.auderis.audatty.app.gui.session.SavedConnectionDesktopFlow;
import cz.auderis.audatty.app.gui.session.SessionWorkspace;
import cz.auderis.audatty.app.gui.workspace.DesktopWorkspaceLayouts;
import cz.auderis.audatty.app.launch.ConnectionOpenIntent;
import cz.auderis.audatty.app.mcp.AppMcpProfileAuthority;
import cz.auderis.audatty.app.mcp.AppMcpSessionRegistry;
import cz.auderis.audatty.app.session.ExecutionContext;
import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.settings.ApplicationSettingsStore;
import cz.auderis.audatty.settings.ConfigurationTree;
import cz.auderis.audatty.settings.EffectiveConnectionExplanation;
import cz.auderis.audatty.settings.EffectiveConnectionSettings;
import cz.auderis.audatty.settings.GroupIdentity;
import cz.auderis.audatty.settings.OrganizationSettings;
import cz.auderis.audatty.settings.TerminalPreferences;
import cz.auderis.audatty.settings.UiLayoutSettings;
import cz.auderis.audatty.ssh.SshClientFactory;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import cz.auderis.audatty.ssh.hostkey.HostKeyPolicy;
import java.awt.Component;
import java.awt.Font;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.JTree;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import org.slf4j.Logger;

/** Assembles the connection workflows around their owned tree, settings, and publication state. */
final class DesktopConnectionBindings {
    interface Desktop {
        ConnectionTreeDesktopModel tree();
        cz.auderis.audatty.app.gui.config.DisplayAppearanceDialog.ReferenceDisplay referenceDisplay(JFrame frame);
        DesktopSettings settings();
        DesktopWorkspaceLayouts layouts();
        DesktopConnectionNavigation navigation();
        DesktopSessionLifecycle lifecycle();
        DesktopSessionControls controls();
        DesktopSessionInteraction interaction();
        DesktopTransfers transfers();
        SessionWorkspace sessions();
        SensitiveTextVault vault();
        boolean acceptsSessions();
        void status(String text);
        Font font();
        void openSession(JFrame frame, ServerNode server, Optional<SshConnectionParameters> parameters, BooleanSupplier permitted);
        Optional<ActiveSessionNode> openAdmittedSession(JFrame frame, SavedConnectionAdmission.Target target, boolean activate);
    }

    private final Desktop desktop;
    private final ApplicationSettingsStore settingsStore;
    private final AppMcpSessionRegistry mcpSessionRegistry;
    private final SshClientFactory keyEnrollmentClientFactory;
    private final HostKeyPolicy keyEnrollmentHostKeyPolicy;
    private final Logger log;
    private ConnectionConfigurationDesktop connectionConfiguration;
    private AdHocConnectionDesktop adHocConnections;
    private ConnectionProfileDesktop connectionProfiles;
    private ConnectionTreeEditingDesktop connectionTreeEditing;
    private ConnectionGroupDesktop connectionGroups;
    private InputSequenceDesktop inputSequences;
    private ConnectionOrganizationDesktop organizationDesktop;
    private ConnectionSettingsWriter connectionSettingsWriter;
    private ConnectionTreeRecovery connectionTreeRecovery;
    private FileInventoryDesktop fileInventory;
    private OpenSshSourceDesktop openSshSourceDesktop;
    private SavedConnectionDesktopFlow savedConnections;

    DesktopConnectionBindings(Desktop desktop, ApplicationSettingsStore settingsStore, AppMcpSessionRegistry registry,
                              SshClientFactory keyEnrollmentClientFactory, HostKeyPolicy keyEnrollmentHostKeyPolicy, Logger log) {
        this.desktop = desktop;
        this.settingsStore = settingsStore;
        mcpSessionRegistry = registry;
        this.keyEnrollmentClientFactory = keyEnrollmentClientFactory;
        this.keyEnrollmentHostKeyPolicy = keyEnrollmentHostKeyPolicy;
        this.log = log;
    }

    ConnectionConfigurationDesktop connectionConfiguration() {
        if (connectionConfiguration == null) {
            connectionConfiguration = new ConnectionConfigurationDesktop(new ConnectionConfigurationDesktop.Desktop() {
                @Override public ApplicationSettings settings() { return desktop.settings().settings(); }
                @Override public boolean acceptsSessions() { return desktop.acceptsSessions(); }
                @Override public boolean canLeaveEditor() { return desktop.navigation().canLeaveEditor(); }
                @Override public boolean isUniqueLocalGroup(GroupNode group) { return DesktopConnectionBindings.this.isUniqueLocalGroup(group); }
                @Override public boolean isEditableVisualProfile(ServerNode server) { return DesktopConnectionBindings.this.isEditableVisualProfile(server); }
                @Override public GroupIdentity groupIdentity(GroupNode group) { return DesktopConnectionBindings.this.groupIdentity(group); }
                @Override public InputSequenceDesktop inputSequences() { return DesktopConnectionBindings.this.inputSequences(); }
                @Override public javax.swing.JComponent snippetVariables(JFrame frame, Object owner) {
                    return connectionSnippetVariables(frame, owner);
                }
                @Override public TerminalPreferences ancestorTerminalPreferences(GroupNode group) { return DesktopConnectionBindings.this.ancestorTerminalPreferences(group); }
                @Override public TerminalPreferences ancestorTerminalPreferences(ServerNode server) { return DesktopConnectionBindings.this.ancestorTerminalPreferences(server); }
                @Override public EffectiveConnectionSettings ancestorEffectiveSettings(ServerNode server) { return DesktopConnectionBindings.this.ancestorEffectiveSettings(server); }
                @Override public EffectiveConnectionExplanation explainEffectiveSettings(ServerNode server) { return DesktopConnectionBindings.this.explainEffectiveSettings(server); }
                @Override public EffectiveConnectionSettings effectiveSettings(ServerNode server) { return DesktopConnectionBindings.this.effectiveSettings(server); }
                @Override public cz.auderis.audatty.app.gui.config.DisplayAppearanceDialog.ReferenceDisplay referenceDisplay(JFrame frame) {
                    return desktop.referenceDisplay(frame);
                }
                @Override public List<cz.auderis.audatty.settings.DisplayAppearanceResolver.Layer> appearanceLayers(Object owner) {
                    var lookup = connectionTreeLookup();
                    return switch (owner) {
                        case GroupNode group -> lookup.appearanceLayers(group);
                        case ServerNode server -> lookup.appearanceLayers(server);
                        default -> List.of();
                    };
                }
                @Override public DefaultMutableTreeNode findNode(Object owner) { return DesktopConnectionBindings.this.findNode(owner); }
                @Override public void open(JFrame frame, ServerNode server) { savedConnections().open(frame, new ConnectionOpenIntent(connectionNodeKey(server))); }
                @Override public void openSftpTransfer(JFrame frame, ServerNode server) { desktop.transfers().openSftpTransfer(frame, server); }
                @Override public void openReviewed(JFrame frame, ServerNode server, SshConnectionParameters parameters, BooleanSupplier current) { desktop.openSession(frame, server, Optional.of(parameters), current); }
                @Override public boolean commit(JFrame frame, Component owner, ApplicationSettings base, ConfigurationTree tree, Runnable publish) { return commitConnectionEdit(frame, owner, base, tree, publish); }
                @Override public void nodeChanged(DefaultMutableTreeNode node) { desktop.tree().treeModel().nodeChanged(node); }
                @Override public void refreshVisuals() { desktop.controls().refreshOpenTerminalVisuals(); }
                @Override public Object workspaceOwner() { return desktop.sessions().owner(); }
                @Override public void status(String text) { desktop.status(text); }
                @Override public void problem(Component owner, String operation, String reason, String recovery) { configurationProblem(owner, operation, reason, recovery); }
            }, keyEnrollmentClientFactory, keyEnrollmentHostKeyPolicy, log);
        }
        return connectionConfiguration;
    }

    AdHocConnectionDesktop adHocConnections() {
        if (adHocConnections == null) {
            adHocConnections = new AdHocConnectionDesktop(settingsStore, new AdHocConnectionDesktop.Desktop() {
                @Override public ApplicationSettings settings() { return desktop.settings().settings(); }
                @Override public void settings(ApplicationSettings value) { desktop.settings().settings(value); }
                @Override public boolean canLeaveEditor() { return desktop.navigation().canLeaveEditor(); }
                @Override public boolean acceptsSessions() { return desktop.acceptsSessions(); }
                @Override public boolean writable(Component owner) { return connectionSettingsWritable(owner); }
                @Override public DefaultMutableTreeNode internalRoot() { return desktop.tree().internalRoot(); }
                @Override public List<ServerNode> servers() { return configurationServers(); }
                @Override public DefaultTreeModel treeModel() { return desktop.tree().treeModel(); }
                @Override public void open(JFrame frame, ServerNode server, SshConnectionParameters parameters) { desktop.openSession(frame, server, Optional.of(parameters), () -> true); }
            }, log);
        }
        return adHocConnections;
    }

    ConnectionProfileDesktop connectionProfiles() {
        if (connectionProfiles == null) {
            connectionProfiles = new ConnectionProfileDesktop(new ConnectionProfileDesktop.Desktop() {
                @Override public ApplicationSettings settings() { return desktop.settings().settings(); }
                @Override public boolean canLeaveEditor() { return desktop.navigation().canLeaveEditor(); }
                @Override public Optional<DefaultMutableTreeNode> selectedGroup() { return selectedGroupTreeNode(); }
                @Override public DefaultMutableTreeNode internalRoot() { return desktop.tree().internalRoot(); }
                @Override public DefaultMutableTreeNode findNode(Object item) { return DesktopConnectionBindings.this.findNode(item); }
                @Override public Optional<DefaultMutableTreeNode> uniqueProfile(ConnectionNodeKey key) { return uniqueProfileRow(key); }
                @Override public DefaultMutableTreeNode uniqueGroup(GroupIdentity id) { return uniqueGroupNode(id); }
                @Override public GroupIdentity groupIdentity(GroupNode group) { return DesktopConnectionBindings.this.groupIdentity(group); }
                @Override public ConnectionNodeKey key(ServerNode server) { return connectionNodeKey(server); }
                @Override public ExecutionContext.Environment environment(ServerNode server) { return localEnvironment(server); }
                @Override public boolean inventoryCurrent(ServerNode server) { return DesktopConnectionBindings.this.fileInventory().current(server); }
                @Override public DefaultTreeModel treeModel() { return desktop.tree().treeModel(); }
                @Override public boolean commit(JFrame frame, Component owner, ApplicationSettings base, ConfigurationTree tree, Runnable publish) { return commitConnectionEdit(frame, owner, base, tree, publish); }
                @Override public boolean showEditor(JFrame frame, DefaultMutableTreeNode row) { return desktop.navigation().showEditor(frame, row); }
                @Override public void status(String message) { desktop.status(message); }
                @Override public void problem(Component owner, String operation, String reason, String recovery) { configurationProblem(owner, operation, reason, recovery); }
            });
        }
        return connectionProfiles;
    }

    ConnectionTreeEditingDesktop connectionTreeEditing() {
        if (connectionTreeEditing == null) {
            connectionTreeEditing = new ConnectionTreeEditingDesktop(new ConnectionTreeEditingDesktop.Desktop() {
                @Override public ApplicationSettings settings() { return desktop.settings().settings(); }
                @Override public Optional<DefaultMutableTreeNode> selected() { return selectedTreeNode(); }
                @Override public boolean protectedRoot(DefaultMutableTreeNode node) { return isProtectedRootNode(node); }
                @Override public boolean canCopy(ServerNode server) { return connectionProfiles().canCopyVirtualProfile(server); }
                @Override public void copy(JFrame frame, ServerNode server) { connectionProfiles().copyVirtualProfile(frame, server); }
                @Override public DefaultTreeModel treeModel() { return desktop.tree().treeModel(); }
                @Override public JTree tree() { return desktop.tree().tree(); }
                @Override public DefaultMutableTreeNode root() { return desktop.tree().root(); }
                @Override public void saveSettings(JFrame frame) { desktop.settings().saveSettings(frame); }
                @Override public void removeGroup(JFrame frame) { connectionGroups().remove(frame); }
                @Override public void requestCloseSession(JFrame frame, ActiveSessionNode session) { desktop.lifecycle().requestClose(frame, session); }
                @Override public List<ActiveSessionNode> activeSessions(DefaultMutableTreeNode node) { return DesktopConnectionBindings.this.activeSessions(node); }
                @Override public Object workspaceOwner() { return desktop.sessions().owner(); }
                @Override public ConfigurationEditorPanel currentEditor() { return desktop.navigation().currentEditor(); }
                @Override public DefaultMutableTreeNode findNode(Object owner) { return DesktopConnectionBindings.this.findNode(owner); }
                @Override public boolean commit(JFrame frame, Component owner, ApplicationSettings base, ConfigurationTree tree, Runnable publish) { return commitConnectionEdit(frame, owner, base, tree, publish); }
                @Override public void closeSession(ActiveSessionNode session) { desktop.lifecycle().retire(session); }
                @Override public void problem(Component owner, String operation, String reason, String recovery) { configurationProblem(owner, operation, reason, recovery); }
            }, log);
        }
        return connectionTreeEditing;
    }

    ConnectionGroupDesktop connectionGroups() {
        if (connectionGroups == null) {
            connectionGroups = new ConnectionGroupDesktop(new ConnectionGroupDesktop.Desktop() {
                @Override public ApplicationSettings settings() { return desktop.settings().settings(); }
                @Override public boolean acceptsSessions() { return desktop.acceptsSessions(); }
                @Override public Optional<DefaultMutableTreeNode> selected() { return selectedTreeNode(); }
                @Override public Optional<DefaultMutableTreeNode> selectedGroup() { return selectedGroupTreeNode(); }
                @Override public boolean protectedRoot(DefaultMutableTreeNode node) { return isProtectedRootNode(node); }
                @Override public GroupIdentity groupIdentity(GroupNode group) { return DesktopConnectionBindings.this.groupIdentity(group); }
                @Override public DefaultMutableTreeNode uniqueGroup(GroupIdentity id) { return uniqueGroupNode(id); }
                @Override public DefaultTreeModel treeModel() { return desktop.tree().treeModel(); }
                @Override public boolean commit(JFrame frame, Component owner, ApplicationSettings base, ConfigurationTree tree, Runnable publish) {
                    return commitConnectionEdit(frame, owner, base, tree, publish);
                }
                @Override public void reveal(DefaultMutableTreeNode node) { revealConnectionNode(node); }
                @Override public void showSelected(JFrame frame) { desktop.navigation().showSelectedNode(frame); }
                @Override public void problem(Component owner, String operation, String reason, String recovery) { configurationProblem(owner, operation, reason, recovery); }
            });
        }
        return connectionGroups;
    }

    ConnectionSettingsWriter connectionSettingsWriter() {
        if (connectionSettingsWriter == null) {
            connectionSettingsWriter = new ConnectionSettingsWriter(settingsStore, new ConnectionSettingsWriter.Desktop() {
                @Override public ApplicationSettings settings() { return desktop.settings().settings(); }
                @Override public void settings(ApplicationSettings value) { desktop.settings().settings(value); }
                @Override public boolean acceptsSessions() { return desktop.acceptsSessions(); }
                @Override public UiLayoutSettings layout(JFrame frame) { return desktop.layouts().uiLayoutSettingsForPersistence(frame); }
                @Override public SensitiveTextVault vault() { return desktop.vault(); }
                @Override public List<DefaultMutableTreeNode> localServers() { return localServerNodes(); }
                @Override public void publishAuthority() { publishMcpProfileAuthority(); }
                @Override public void refreshTreePresentation(OrganizationSettings previous) { desktop.tree().refreshPresentation(previous); }
                @Override public boolean recover(Component owner, ApplicationSettings committed, List<DefaultMutableTreeNode> servers) {
                    return recoverConnectionPublication(owner, committed, servers);
                }
                @Override public void refreshSequenceTarget() { inputSequences().refreshTarget(); }
                @Override public void problem(Component owner, String operation, String reason, String recovery) {
                    configurationProblem(owner, operation, reason, recovery);
                }
            }, log);
        }
        return connectionSettingsWriter;
    }

    ConnectionTreeRecovery connectionTreeRecovery() {
        if (connectionTreeRecovery == null) {
            connectionTreeRecovery = new ConnectionTreeRecovery(new ConnectionTreeRecovery.Desktop() {
                @Override public DefaultMutableTreeNode root() { return desktop.tree().root(); }
                @Override public DefaultMutableTreeNode internalRoot() { return desktop.tree().internalRoot(); }
                @Override public void internalRoot(DefaultMutableTreeNode root) { desktop.tree().internalRoot(root); }
                @Override public DefaultTreeModel treeModel() { return desktop.tree().treeModel(); }
                @Override public ConnectionManagerModel manager() { return desktop.tree().manager(); }
                @Override public JTree tree() { return desktop.tree().tree(); }
                @Override public void publishAuthority() { publishMcpProfileAuthority(); }
                @Override public void clearAuthority() { mcpSessionRegistry.replaceProfiles(java.util.Map.of()); }
                @Override public void recoverySucceeded() { connectionSettingsWriter().recoverySucceeded(); }
                @Override public void problem(Component owner, String operation, String reason, String recovery) { configurationProblem(owner, operation, reason, recovery); }
            }, log);
        }
        return connectionTreeRecovery;
    }

    FileInventoryDesktop fileInventory() {
        if (fileInventory == null) {
            fileInventory = new FileInventoryDesktop(new FileInventoryDesktop.Desktop() {
                @Override public ApplicationSettings settings() { return desktop.settings().settings(); }
                @Override public boolean acceptsSessions() { return desktop.acceptsSessions(); }
                @Override public boolean commit(JFrame frame, Component owner, ApplicationSettings base, ConfigurationTree tree, Runnable publish) {
                    return commitConnectionEdit(frame, owner, base, tree, publish);
                }
                @Override public Optional<DefaultMutableTreeNode> selected() { return selectedTreeNode(); }
                @Override public String selectedKey() { return selectedConnectionNodeKey(); }
                @Override public DefaultMutableTreeNode root() { return desktop.tree().root(); }
                @Override public DefaultTreeModel treeModel() { return desktop.tree().treeModel(); }
                @Override public DefaultMutableTreeNode sessionNode(ActiveSessionNode session) { return findNode(session); }
                @Override public DefaultMutableTreeNode find(ConnectionNodeKey key) { return desktop.tree().manager().findNode(key).orElse(null); }
                @Override public void reveal(DefaultMutableTreeNode node) { revealConnectionNode(node); }
                @Override public boolean hasSelectedSession() { return desktop.sessions().selectedSession().isPresent(); }
                @Override public void showSelected(JFrame frame) { desktop.navigation().showSelectedNode(frame); }
                @Override public void problem(Component owner, String operation, String reason, String recovery) {
                    configurationProblem(owner, operation, reason, recovery);
                }
            }, log);
        }
        return fileInventory;
    }

    OpenSshSourceDesktop openSshSourceDesktop() {
        if (openSshSourceDesktop == null) {
            openSshSourceDesktop = new OpenSshSourceDesktop(settingsStore, new OpenSshSourceDesktop.Desktop() {
                @Override public ApplicationSettings settings() { return desktop.settings().settings(); }
                @Override public void settings(ApplicationSettings value) { desktop.settings().settings(value); }
                @Override public boolean acceptsSessions() { return desktop.acceptsSessions(); }
                @Override public boolean writable(Component owner) { return connectionSettingsWritable(owner); }
                @Override public UiLayoutSettings layout(JFrame frame) { return desktop.layouts().uiLayoutSettingsForPersistence(frame); }
                @Override public JTree tree() { return desktop.tree().tree(); }
                @Override public ConnectionManagerModel manager() { return desktop.tree().manager(); }
                @Override public OpenSshAliasTreeModel aliases() { return desktop.tree().aliases(); }
            }, log);
        }
        return openSshSourceDesktop;
    }

    SavedConnectionAdmission admission() {
        return new SavedConnectionAdmission(() -> desktop.tree().root(), fileInventory()::admits, this::effectiveSettings, this::localEnvironment);
    }

    ExecutionContext.Environment localEnvironment(ServerNode server) {
        if (!server.persisted() && "internal".equals(server.sourceId())) {
            return ExecutionContext.Environment.UNSPECIFIED;
        }
        return LocalEnvironmentSettings.read(connectionNodeKey(server).externalForm());
    }

    void publishMcpProfileAuthority() {
        var profiles = new HashMap<String, AppMcpProfileAuthority.Target>();
        var ambiguous = new HashSet<String>();
        var nodes = desktop.tree().root().preorderEnumeration();
        while (nodes.hasMoreElements()) {
            var node = (DefaultMutableTreeNode) nodes.nextElement();
            if (node.getUserObject() instanceof ServerNode server && isMcpProfile(server)) {
                var profile = server.profile();
                var target = new AppMcpProfileAuthority.Target(server.sourceId(), profile.host(), profile.port(),
                        profile.username(), profile.mcpAccessPreset());
                if (profiles.putIfAbsent(profile.id(), target) != null) {
                    ambiguous.add(profile.id());
                }
            }
        }
        ambiguous.forEach(profiles::remove);
        mcpSessionRegistry.replaceProfiles(profiles);
    }

    List<DefaultMutableTreeNode> localServerNodes() { return connectionTreeRecovery().localServerNodes(); }

    boolean recoverConnectionPublication(Component owner, ApplicationSettings committed, List<DefaultMutableTreeNode> servers) {
        return connectionTreeRecovery().recover(owner, committed, servers);
    }

    boolean connectionSettingsWritable(Component owner) { return connectionSettingsWriter().writable(owner); }

    boolean sequenceValueStillReferenced(String id) { return connectionSettingsWriter().references(id); }

    static <T> T runWithProgress(Component owner, String title, String message, java.util.concurrent.Callable<T> operation)
            throws InterruptedException, java.util.concurrent.ExecutionException {
        return ConnectionSettingsWriter.runWithProgress(owner, title, message, operation);
    }

    String selectedConnectionNodeKey() { return connectionTreeLookup().selectedConnectionNodeKey(); }

    List<ServerNode> configurationServers() { return connectionTreeLookup().configurationServers(); }

    TerminalPreferences ancestorTerminalPreferences(GroupNode group) { return connectionTreeLookup().ancestorTerminalPreferences(group); }

    private ConnectionTreeLookup connectionTreeLookup() { return desktop.tree().lookup(); }

    private DefaultMutableTreeNode findNode(Object owner) {
        return desktop.tree() == null ? null : desktop.tree().lookup().findNode(owner);
    }

    private boolean commitConnectionEdit(JFrame frame, Component owner, ApplicationSettings base,
                                         ConfigurationTree tree, Runnable publish) {
        return connectionSettingsWriter().commit(frame, owner, base, tree, publish);
    }

    javax.swing.JComponent applicationSnippetVariables(JFrame frame, Runnable saved) {
        return variableScope(frame, cz.auderis.audatty.settings.ScopedInputSequences.Scope.application(),
                "Application", () -> true, saved);
    }

    private javax.swing.JComponent variableScope(JFrame frame, cz.auderis.audatty.settings.ScopedInputSequences.Scope scope,
                                                   String label, BooleanSupplier current, Runnable saved) {
        return SnippetVariablesDesktopEditor.view(() -> desktop.settings().settings(), scope, label, null, current, true,
                (owner, base, tree) -> commitConnectionEdit(frame, owner, base, tree, saved), this::configurationProblem);
    }

    private javax.swing.JComponent connectionSnippetVariables(JFrame frame, Object owner) {
        if (owner instanceof GroupNode group && isUniqueLocalGroup(group)) {
            return variableScope(frame, cz.auderis.audatty.settings.ScopedInputSequences.Scope.group(groupIdentity(group)),
                    "Group · " + group.name(), () -> isUniqueLocalGroup(group), () -> {});
        }
        if (owner instanceof ServerNode server) {
            var key = connectionNodeKey(server);
            if (key == null) return null;
            var scope = cz.auderis.audatty.settings.ScopedInputSequences.Scope.connection(
                    new cz.auderis.audatty.settings.EffectiveConnectionExplanation.ProfileIdentity(key.sourceId(), key.nodeId()));
            return SnippetVariablesDesktopEditor.view(() -> desktop.settings().settings(), scope, server.profile().name(),
                    () -> uniqueProfileRow(key).map(row -> new DesktopSnippetVariables.Profile(key, row)).orElse(null),
                    () -> isEditableVisualProfile(server) && uniqueProfileRow(key).isPresent(), isEditableVisualProfile(server),
                    (component, base, tree) -> commitConnectionEdit(frame, component, base, tree, () -> {}),
                    this::configurationProblem);
        }
        return null;
    }

    InputSequenceDesktop inputSequences() {
        if (inputSequences == null) {
            inputSequences = new InputSequenceDesktop(new InputSequenceDesktop.Access() {
                @Override public ApplicationSettings settings() { return desktop.settings().settings(); }
                @Override public Optional<ActiveSessionNode> selectedSession() { return desktop.sessions().selectedSession(); }
                @Override public boolean contains(ActiveSessionNode session) { return desktop.sessions().contains(session); }
                @Override public SensitiveTextVault vault() { return desktop.vault(); }
                @Override public Font font() { return desktop.font(); }
                @Override public Optional<DefaultMutableTreeNode> uniqueProfileRow(ConnectionNodeKey key) { return DesktopConnectionBindings.this.uniqueProfileRow(key); }
                @Override public ConnectionNodeKey key(ServerNode server) { return connectionNodeKey(server); }
                @Override public boolean editable(ServerNode server) { return isEditableVisualProfile(server); }
                @Override public boolean groupExists(GroupIdentity id) { return uniqueGroupNode(id) != null; }
                @Override public boolean references(String id) { return sequenceValueStillReferenced(id); }
                @Override public boolean acceptsSessions() { return desktop.acceptsSessions(); }
                @Override public boolean writable(Component owner) { return connectionSettingsWritable(owner); }
                @Override public boolean commit(JFrame frame, Component owner, ApplicationSettings base, ConfigurationTree tree, Runnable publish) {
                    return commitConnectionEdit(frame, owner, base, tree, publish);
                }
                @Override public void problem(Component owner, String operation, String reason, String recovery) {
                    configurationProblem(owner, operation, reason, recovery);
                }
            }, log);
        }
        return inputSequences;
    }

    ConnectionOrganizationDesktop organizationDesktop() {
        if (organizationDesktop == null) {
            organizationDesktop = new ConnectionOrganizationDesktop(new ConnectionOrganizationDesktop.Access() {
                @Override public ApplicationSettings settings() { return desktop.settings().settings(); }
                @Override public Optional<DefaultMutableTreeNode> selected() { return selectedTreeNode(); }
                @Override public ConnectionNodeKey key(Object value) { return connectionNodeKey(value); }
                @Override public boolean canLeaveEditor() { return desktop.navigation().canLeaveEditor(); }
                @Override public EffectiveConnectionSettings effectiveSettings(ServerNode server) { return DesktopConnectionBindings.this.effectiveSettings(server); }
                @Override public TerminalPreferences ancestorTerminalPreferences(GroupNode group) { return DesktopConnectionBindings.this.ancestorTerminalPreferences(group); }
                @Override public boolean editable(ServerNode server) { return isEditableVisualProfile(server); }
                @Override public DefaultMutableTreeNode findNode(Object owner) { return DesktopConnectionBindings.this.findNode(owner); }
                @Override public void nodeChanged(DefaultMutableTreeNode node) { desktop.tree().treeModel().nodeChanged(node); }
                @Override public void refreshVisuals() { desktop.controls().refreshOpenTerminalVisuals(); }
                @Override public void showSelected(JFrame frame) { desktop.navigation().showSelectedNode(frame); }
                @Override public DefaultMutableTreeNode root() { return desktop.tree().root(); }
                @Override public List<ServerNode> servers() { return configurationServers(); }
                @Override public ConnectionNodeKey key(ServerNode server) { return connectionNodeKey(server); }
                @Override public GroupIdentity groupIdentity(GroupNode group) { return DesktopConnectionBindings.this.groupIdentity(group); }
                @Override public boolean groupExists(GroupIdentity group) { return uniqueGroupNode(group) != null; }
                @Override public boolean open(JFrame frame, ConnectionNodeKey key) {
                    return savedConnections().open(frame, new ConnectionOpenIntent(key)).isPresent();
                }
                @Override public boolean showEditor(JFrame frame, DefaultMutableTreeNode node) { return desktop.navigation().showEditor(frame, node); }
                @Override public Optional<String> openBlocker(String source) { return fileInventory().openBlocker(source); }
                @Override public InputSequenceCatalogEditor sequenceEditor(JFrame frame, String tagId) {
                    return inputSequences().createSequenceEditor(frame, inputSequences().tagSequenceLocation(tagId));
                }
                @Override public javax.swing.JComponent snippetVariables(JFrame frame, cz.auderis.audatty.settings.TagDefinition tag) {
                    return variableScope(frame, cz.auderis.audatty.settings.ScopedInputSequences.Scope.tag(tag.id()),
                            "Tag · " + tag.label(), () -> desktop.settings().settings().configurationTree().organization()
                                    .tags().stream().anyMatch(current -> current.id().equals(tag.id())), () -> {});
                }
                @Override public boolean commit(JFrame frame, Component owner, ApplicationSettings base, ConfigurationTree tree, Runnable publish) {
                    return commitConnectionEdit(frame, owner, base, tree, publish);
                }
                @Override public void problem(Component owner, String operation, String reason, String recovery) {
                    configurationProblem(owner, operation, reason, recovery);
                }
                @Override public ConnectionInventory readWithProgress(Component owner, java.util.concurrent.Callable<ConnectionInventory> work)
                        throws InterruptedException, java.util.concurrent.ExecutionException {
                    return runWithProgress(owner, "Read Inventory", "Reading profile classifications…", work);
                }
            }, log);
        }
        return organizationDesktop;
    }

    SavedConnectionDesktopFlow savedConnections() {
        if (savedConnections == null) {
            savedConnections = new SavedConnectionDesktopFlow(this::admission, () -> desktop.acceptsSessions(),
                    desktop.navigation()::canLeaveEditor, this::configurationProblem, desktop::openAdmittedSession);
        }
        return savedConnections;
    }

    Optional<ServerNode> serverFor(Object target) {
        if (target instanceof ServerNode server && findNode(server) != null) return Optional.of(server);
        var node = target instanceof ActiveSessionNode active ? findNode(active) : null;
        if (node != null
                && node.getParent() instanceof DefaultMutableTreeNode parent && parent.getUserObject() instanceof ServerNode server) {
            return Optional.of(server);
        }
        return Optional.empty();
    }

    Optional<ServerNode> profileFor(Object target) {
        return serverFor(target).filter(server -> !server.isTemporary() && fileInventory().current(server)
                && uniqueProfileRow(connectionNodeKey(server)).isPresent());
    }

    Optional<DefaultMutableTreeNode> uniqueProfileRow(ConnectionNodeKey key) {
        return admission().uniqueProfileRow(key);
    }

    DefaultMutableTreeNode uniqueGroupNode(GroupIdentity identity) {
        var key = ConnectionNodeKey.group(identity.sourceId(), identity.groupId());
        var matches = java.util.Collections.list(desktop.tree().root().preorderEnumeration()).stream()
                .filter(DefaultMutableTreeNode.class::isInstance).map(DefaultMutableTreeNode.class::cast)
                .filter(node -> node.getUserObject() instanceof GroupNode && key.equals(connectionNodeKey(node.getUserObject())))
                .limit(2).toList();
        return matches.size() == 1 ? matches.getFirst() : null;
    }

    GroupIdentity groupIdentity(GroupNode group) {
        var key = connectionNodeKey(group);
        return new GroupIdentity(key.sourceId(), key.nodeId());
    }

    void revealConnectionNode(DefaultMutableTreeNode node) {
        desktop.tree().aliases().reveal(node);
        var path = new TreePath(node.getPath());
        desktop.tree().tree().setSelectionPath(path);
        desktop.tree().tree().scrollPathToVisible(path);
    }

    List<ActiveSessionNode> activeSessions(DefaultMutableTreeNode serverTreeNode) {
        List<ActiveSessionNode> sessions = new ArrayList<>();
        for (int index = 0; index < serverTreeNode.getChildCount(); index++) {
            Object child = ((DefaultMutableTreeNode) serverTreeNode.getChildAt(index)).getUserObject();
            if (child instanceof ActiveSessionNode sessionNode) {
                sessions.add(sessionNode);
            }
        }
        return sessions;
    }

    ExecutionContext.Environment displayedEnvironment(ServerNode server) {
        if (server.displayedEnvironment() == null) server.displayedEnvironment(localEnvironment(server));
        return server.displayedEnvironment();
    }

    boolean isMcpProfile(ServerNode server) {
        return server.persisted() || "ssh-config".equals(server.sourceId());
    }

    boolean isUniqueLocalGroup(GroupNode group) { return connectionTreeLookup().isUniqueLocalGroup(group); }

    boolean isEditableVisualProfile(ServerNode server) { return connectionTreeLookup().isEditableVisualProfile(server); }

    TerminalPreferences ancestorTerminalPreferences(ServerNode server) { return connectionTreeLookup().ancestorTerminalPreferences(server); }

    EffectiveConnectionSettings ancestorEffectiveSettings(ServerNode server) { return connectionTreeLookup().ancestorEffectiveSettings(server); }

    EffectiveConnectionExplanation explainEffectiveSettings(ServerNode server) { return connectionTreeLookup().explainEffectiveSettings(server); }

    Optional<DefaultMutableTreeNode> selectedTreeNode() { return connectionTreeLookup().selectedTreeNode(); }

    Optional<DefaultMutableTreeNode> selectedGroupTreeNode() { return connectionTreeLookup().selectedGroupTreeNode(); }

    ConnectionNodeKey connectionNodeKey(Object value) { return connectionTreeLookup().connectionNodeKey(value); }

    EffectiveConnectionSettings effectiveSettings(ServerNode server) { return connectionTreeLookup().effectiveSettings(server); }

    boolean isProtectedRootNode(DefaultMutableTreeNode node) { return connectionTreeLookup().isProtectedRootNode(node); }

    private void configurationProblem(Component owner, String operation, String reason, String recovery) {
        showProblem(log, owner, operation, reason, recovery);
    }

    static void showProblem(Logger log, Component owner, String operation, String reason, String recovery) {
        String message = OperationDiagnostics.report(log, operation, reason, recovery);
        ResizableOptionPane.showMessageDialog(owner, HelpSurfaces.problem(owner, message, reason), operation, JOptionPane.WARNING_MESSAGE);
    }

    void chooseEnvironment(JFrame frame) {
        var node = selectedTreeNode().orElse(null);
        if (node != null && node.getUserObject() instanceof ActiveSessionNode
                && node.getParent() instanceof DefaultMutableTreeNode parent) {
            node = parent;
        }
        if (node == null || !(node.getUserObject() instanceof ServerNode server)
                || (!server.persisted() && "internal".equals(server.sourceId()))) {
            ResizableOptionPane.showMessageDialog(frame, "Select a saved profile or one of its sessions.",
                    "Profile Environment", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        Object choice = ResizableOptionPane.showInputDialog(frame, "Environment for the selected profile",
                "Profile Environment", JOptionPane.QUESTION_MESSAGE, null,
                ExecutionContext.Environment.values(), localEnvironment(server));
        if (choice instanceof ExecutionContext.Environment environment) {
            try {
                LocalEnvironmentSettings.write(connectionNodeKey(server).externalForm(), environment);
            } catch (IOException | RuntimeException exception) {
                ResizableOptionPane.showMessageDialog(frame, "The environment could not be saved.",
                        "Profile Environment", JOptionPane.ERROR_MESSAGE);
                return;
            }
            server.displayedEnvironment(environment);
            desktop.tree().treeModel().nodeChanged(node);
            activeSessions(node).forEach(session -> {
                session.coordinator().setEnvironment(environment);
                desktop.interaction().refreshInputWindows(session);
                session.view().setAppearance(session.appearance());
                PresentationWindow.updateSourceAppearance(session.terminalPanel(), session.appearance());
                var row = findNode(session);
                if (row != null) desktop.tree().treeModel().nodeChanged(row);
                if (desktop.sessions().owner() == session) desktop.controls().updateStatus(session);
            });
        }
    }
}
