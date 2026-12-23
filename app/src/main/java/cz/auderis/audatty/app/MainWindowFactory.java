package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.sftp.DesktopTransfers;
import cz.auderis.audatty.app.gui.connection.ConnectionTreeSnapshot;
import cz.auderis.audatty.app.gui.session.ConnectionTreeDesktopModel;

import cz.auderis.audatty.app.gui.mcp.McpDesktopControls;
import cz.auderis.audatty.app.gui.session.DesktopChrome;
import cz.auderis.audatty.app.gui.forwarding.NamedForwarding;

import cz.auderis.audatty.app.gui.connection.ApplicationNode;
import cz.auderis.audatty.app.gui.connection.FileInventorySources;
import cz.auderis.audatty.app.gui.connection.GroupNode;
import cz.auderis.audatty.app.gui.connection.SavedConnectionAdmission;
import cz.auderis.audatty.app.gui.connection.SessionConnectionParameters;
import cz.auderis.audatty.app.gui.connection.ServerNode;

import cz.auderis.audatty.app.gui.session.ActiveSessionNode;
import cz.auderis.audatty.app.gui.session.SavedConnectionDesktopFlow;
import cz.auderis.audatty.app.gui.session.SessionTerminalFactory;
import cz.auderis.audatty.app.gui.session.SessionWorkspace;
import cz.auderis.audatty.app.gui.session.InputTargetControl;
import cz.auderis.audatty.app.gui.session.CommandEditorDialog;
import cz.auderis.audatty.app.gui.session.SwingSessionLifecycleDelegate;
import cz.auderis.audatty.app.gui.workspace.DesktopWorkspaceLayouts;


import cz.auderis.audatty.app.gui.editor.ServerSnippets;

import cz.auderis.audatty.app.mcp.AppMcpSessionLifecycleService;
import cz.auderis.audatty.app.mcp.AppMcpSessionRegistry;
import cz.auderis.audatty.app.session.ExecutionContext;
import cz.auderis.audatty.app.diagnostics.UserDiagnostic;
import cz.auderis.audatty.app.workspace.WorkspaceProfile;
import cz.auderis.audatty.app.gui.help.HelpDesktop;
import cz.auderis.audatty.app.workspace.DialogPlacementPreferences;
import cz.auderis.audatty.app.launch.ConnectionOpenIntent;
import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;
import cz.auderis.audatty.app.gui.dialog.FontChoice;
import cz.auderis.audatty.app.gui.dialog.FixedWidthFonts;

import com.formdev.flatlaf.FlatClientProperties;
import com.google.inject.Inject;
import com.google.inject.Provider;
import com.sun.jna.Platform;
import cz.auderis.audatty.app.config.ConfigurationPanelAssembler;
import cz.auderis.audatty.app.gui.config.MainWindowConfigurationController;
import cz.auderis.audatty.app.gui.config.DisplayAppearanceDialog;
import cz.auderis.audatty.app.gui.config.MainWindowConfigurationPanelFactory;
import cz.auderis.audatty.app.gui.connection.ConnectionNodeKey;
import cz.auderis.audatty.app.gui.presentation.SessionOverviewWindow;
import cz.auderis.audatty.app.gui.shell.ApplicationOverviewPanel;
import cz.auderis.audatty.app.gui.shell.ConnectionManagerPanel;
import cz.auderis.audatty.app.gui.shell.MainMenuFactory;
import cz.auderis.audatty.app.gui.shell.MainWindowShellPanel;
import cz.auderis.audatty.app.gui.shell.StatusBarPanel;
import cz.auderis.audatty.app.gui.shell.WorkspacePanel;
import cz.auderis.audatty.app.gui.shell.DetachedSessionWindow;
import cz.auderis.audatty.app.gui.shell.DisplaySetup;
import cz.auderis.audatty.app.gui.shell.DisplayObservation;
import cz.auderis.audatty.app.gui.shell.WindowsDisplayInventory;
import cz.auderis.audatty.app.policy.TerminalFeaturePolicyService;
import cz.auderis.audatty.app.semantic.SessionCurrentDirectory;
import cz.auderis.audatty.mcp.api.McpAccessControl;
import cz.auderis.audatty.mcp.api.McpRuntime;
import cz.auderis.audatty.mcp.api.McpRuntimeStatus;
import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.settings.ApplicationSettingsStore;
import cz.auderis.audatty.settings.ConfigurationSourceSettings;
import cz.auderis.audatty.settings.ConnectionGroup;
import cz.auderis.audatty.settings.ConfigurationTree;
import cz.auderis.audatty.settings.GroupIdentity;
import cz.auderis.audatty.settings.EffectiveConnectionSettings;
import cz.auderis.audatty.settings.EffectiveConnectionExplanation;
import cz.auderis.audatty.settings.DisplayAppearanceResolver;
import cz.auderis.audatty.settings.DisplayAppearanceProfile.DisplayId;
import cz.auderis.audatty.settings.DisplayPositionPreference;
import cz.auderis.audatty.settings.TerminalPreferences;
import cz.auderis.audatty.settings.UiLayoutSettings;
import cz.auderis.audatty.settings.WindowPlacement;
import cz.auderis.audatty.ssh.SshClientFactory;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import cz.auderis.audatty.ssh.SshShellSessionConnector;
import cz.auderis.audatty.ssh.hostkey.HostKeyPolicy;
import cz.auderis.audatty.ssh.SftpTransferService;
import cz.auderis.audatty.terminal.swing.PresentationKeystrokeMode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import javax.swing.Action;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JTree;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import java.awt.Component;
import java.awt.Font;
import java.awt.Window;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletionStage;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Provides main window factory behavior for desktop application code.
 */

@Slf4j
@RequiredArgsConstructor(onConstructor_ = @Inject)
public final class MainWindowFactory {

    private final SshShellSessionConnector connector;
    private final SftpTransferService sftpTransferService;
    private final NamedForwarding namedForwarding;
    private final cz.auderis.audatty.ssh.SshForwardingRegistry forwardingRegistry;
    private final cz.auderis.audatty.ssh.probe.SshProbeExecutor probeExecutor;
    private final ApplicationSettingsStore settingsStore;
    private final cz.auderis.audatty.app.snippets.SnippetLibrary snippetLibrary;
    final AppMcpSessionRegistry mcpSessionRegistry;
    final DevJobService devJobs;
    final IncidentHandoffService handoffs;
    private final SshClientFactory keyEnrollmentClientFactory;
    private final HostKeyPolicy keyEnrollmentHostKeyPolicy;
    private final cz.auderis.audatty.ssh.hostkey.KnownHostsStore knownHosts;
    private final AppMcpSessionLifecycleService mcpSessionLifecycleService;
    private final McpRuntime mcpRuntime;
    private final McpAccessControl mcpAccessControl;
    private final TerminalFeaturePolicyService terminalFeaturePolicyService;
    private final ConfigurationPanelAssembler configurationPanelAssembler;
    private final MainWindowConfigurationPanelFactory configurationPanelFactory;
    private final MainMenuFactory mainMenuFactory;
    private final Provider<WorkspacePanel> workspacePanelProvider;
    private final Provider<StatusBarPanel> statusBarPanelProvider;
    private final cz.auderis.audatty.ssh.guard.GuardLogin guardLogin;

    private StatusBarPanel statusBarPanel;
    private WorkspacePanel workspacePanel;
    private SessionWorkspace sessionWorkspace;
    private DesktopSessionLifecycle sessionLifecycle;
    private final SessionTerminalFactory sessionTerminals = new SessionTerminalFactory();
    private MainWindowShellPanel shellPanel;
    private JFrame mainFrame;
    private DesktopWorkspaceLayouts workspaceLayouts;
    private HelpDesktop help;
    private DesktopSessionInteraction interaction;
    private DesktopSessionControls controls;
    private DesktopMenuActions commands;
    private DesktopChrome chrome;
    JTree connectionTree;
    private ConnectionTreeDesktopModel connectionTreeDesktop;
    DefaultTreeModel treeModel;
    static final String FILE_INVENTORY_ID = FileInventoryDesktop.SOURCE_ID;
    private DesktopSettings desktopSettings;
    private DesktopConnectionBindings connections;
    private SensitiveTextVault sensitiveTextVault;
    private DesktopTransfers transfers;
    private DesktopOperatorTools operatorTools;
    private DesktopSafetyNets safetyNets;
    private DesktopConnectionNavigation navigation;
    private DesktopWindowLifecycle shutdown;
    private McpDesktopControls mcpDesktopControls;
    private DesktopTerminalDisplayAppearance displayAppearance;

    public JFrame create() {
        return create(() -> DisplaySetup.current().orElse(null));
    }

    java.util.concurrent.CompletableFuture<List<DisplayObservation>> startupDisplayInventory() {
        return workspaceLayouts.startupDisplayInventory();
    }

    void restoreStartupPosition(List<DisplayObservation> inventory) {
        workspaceLayouts.restoreStartupPosition(inventory);
    }

    java.util.concurrent.CompletableFuture<Void> pendingLayoutWrites() {
        return workspaceLayouts.writes();
    }

    JFrame create(Supplier<DisplaySetup> sampler) {
        return create(sampler, new WindowsDisplayInventory()::sample);
    }

    JFrame create(Supplier<DisplaySetup> sampler, Supplier<List<DisplayObservation>> displays) {
        java.util.Objects.requireNonNull(sampler);
        log.trace("Creating main application window");
        JFrame frame = new JFrame("Audatty");
        AudattyArtwork.install(frame);
        if (Platform.isWindows()) {
            // FlatLaf title bars can retain stale frame geometry after a Windows display scaling change.
            frame.getRootPane().putClientProperty(FlatClientProperties.USE_WINDOW_DECORATIONS, Boolean.FALSE);
            log.debug("Using Windows system frame for the main window reason=DISPLAY_SCALING_COMPATIBILITY");
        }
        mainFrame = frame;
        mcpSessionRegistry.setStagePresenter((request, result) ->
                SwingUtilities.invokeLater(() -> reviewAgentCommand(request, result)));
        devJobs.setOperatorOpened(id -> DevJobDialog.show(frame, devJobs, id));
        handoffs.setPresenter((sessionId, id) -> {
            try {
                findSessionById(sessionId).ifPresent(session -> handoffs.review(id).ifPresent(review ->
                        IncidentEvidenceDialog.show(windowFor(session), session.targetLabel(), review.choices(),
                                true, review.current(), java.time.Clock.systemUTC(), fixedWidthFont(), review.note(), true)));
            } finally {
                handoffs.dismiss(id);
            }
        });
        frame.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        sensitiveTextVault = new SensitiveTextVault(ApplicationPaths.audattyHome().resolve("sensitive-text.vault"));
        desktopSettings().settings(loadSettings(frame));
        connections = new DesktopConnectionBindings(new DesktopConnectionBindings.Desktop() {
            @Override public ConnectionTreeDesktopModel tree() { return connectionTreeDesktop; }
            @Override public DisplayAppearanceDialog.ReferenceDisplay referenceDisplay(JFrame owner) {
                return appearanceReference(owner);
            }
            @Override public DesktopSettings settings() { return desktopSettings(); }
            @Override public DesktopWorkspaceLayouts layouts() { return workspaceLayouts; }
            @Override public DesktopConnectionNavigation navigation() { return navigation; }
            @Override public DesktopSessionLifecycle lifecycle() { return sessionLifecycle; }
            @Override public DesktopSessionControls controls() { return controls; }
            @Override public DesktopSessionInteraction interaction() { return interaction; }
            @Override public DesktopTransfers transfers() { return transfers; }
            @Override public SessionWorkspace sessions() { return sessionWorkspace; }
            @Override public SensitiveTextVault vault() { return sensitiveTextVault; }
            @Override public boolean acceptsSessions() { return shutdown.acceptsSessions(); }
            @Override public void status(String text) { statusBarPanel.setStatusText(text); }
            @Override public Font font() { return fixedWidthFont(); }
            @Override public void openSession(JFrame owner, ServerNode server, Optional<SshConnectionParameters> parameters, BooleanSupplier permitted) {
                MainWindowFactory.this.openSession(owner, server, parameters, permitted);
            }
            @Override public Optional<ActiveSessionNode> openAdmittedSession(JFrame owner, SavedConnectionAdmission.Target target, boolean activate) {
                return MainWindowFactory.this.openAdmittedSession(owner, target, activate);
            }
        }, settingsStore, mcpSessionRegistry, keyEnrollmentClientFactory, keyEnrollmentHostKeyPolicy, log);
        controls = new DesktopSessionControls(new DesktopSessionControls.Desktop() {
            @Override public ApplicationSettings settings() { return desktopSettings().settings(); }
            @Override public SessionWorkspace sessions() { return sessionWorkspace; }
            @Override public SensitiveTextVault vault() { return sensitiveTextVault; }
            @Override public DesktopMenuActions commands() { return commands; }
            @Override public DesktopSessionInteraction interaction() { return interaction; }
            @Override public JFrame mainFrame() { return mainFrame; }
            @Override public MainWindowShellPanel shellPanel() { return shellPanel; }
            @Override public StatusBarPanel statusBar() { return statusBarPanel; }
            @Override public boolean acceptsSessions() { return shutdown.acceptsSessions(); }
            @Override public void rowChanged(DefaultMutableTreeNode row) { treeModel.nodeChanged(row); }
            @Override public void refreshActionState() { MainWindowFactory.this.refreshActionState(); }
            @Override public void refreshAttentionActions() { commands.refreshAttentionActions(); }
            @Override public DefaultMutableTreeNode findNode(Object target) { return MainWindowFactory.this.findNode(target); }
            @Override public Optional<ActiveSessionNode> selectedSession() { return MainWindowFactory.this.selectedSession(); }
            @Override public void reconnectOrRetry(ActiveSessionNode session) { sessionLifecycle.reconnectOrRetry(session); }
            @Override public Optional<UserDiagnostic> sessionSftpBlocker(ActiveSessionNode session) { return MainWindowFactory.this.sessionSftpBlocker(session); }
            @Override public DesktopTransfers transfers() { return transfers; }
            @Override public Window windowFor(ActiveSessionNode session) { return MainWindowFactory.this.windowFor(session); }
            @Override public InputSequenceDesktop inputSequences() { return connections.inputSequences(); }
            @Override public void showSessionDiagnostics(Window owner, ActiveSessionNode session) { MainWindowFactory.this.showSessionDiagnostics(owner, session); }
            @Override public boolean canMoveSession(ActiveSessionNode session) { return sessionLifecycle.canMove(session); }
            @Override public boolean reattachSession(ActiveSessionNode session, boolean focus) { return MainWindowFactory.this.reattachSession(session, focus); }
            @Override public boolean detachSession(ActiveSessionNode session, WindowPlacement placement, boolean focus) { return MainWindowFactory.this.detachSession(session, placement, focus); }
            @Override public boolean requestCloseSession(Window owner, ActiveSessionNode session) { return MainWindowFactory.this.requestCloseSession(owner, session); }
            @Override public void requestDisconnectSession(Window owner, ActiveSessionNode session) { MainWindowFactory.this.requestDisconnectSession(owner, session); }
            @Override public EffectiveConnectionSettings effectiveSettings(ServerNode server) { return connections.effectiveSettings(server); }
            @Override public TerminalPreferences displayTerminalPreferences(ServerNode server, Optional<DisplayId> display) {
                var settings = desktopSettings().settings();
                return DisplayAppearanceResolver.resolve(settings.terminalPreferences(), settings.configurationTree(),
                        connectionTreeDesktop.lookup().appearanceLayers(server), display).preferences();
            }
            @Override public Optional<DisplayId> currentDisplay(ActiveSessionNode session) {
                return displayAppearance.currentIdentity(session);
            }
        }, log);
        displayAppearance = new DesktopTerminalDisplayAppearance(displays, controls::refreshDisplayAppearance);
        var displayObserver = displayAppearance;
        frame.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowClosed(java.awt.event.WindowEvent event) { displayObserver.close(); }
        });
        transfers = new DesktopTransfers(new DesktopTransfers.Desktop() {
            @Override public boolean acceptsSessions() { return shutdown.acceptsSessions(); }
            @Override public JFrame mainFrame() { return mainFrame; }
            @Override public void refreshActions() { MainWindowFactory.this.refreshActionState(); }
            @Override public cz.auderis.audatty.settings.SftpNavigationPreferences sftpNavigation() {
                return desktopSettings().settings().systemPreferences().sftpNavigation();
            }
            @Override public boolean updateSftpNavigation(
                    java.util.function.UnaryOperator<cz.auderis.audatty.settings.SftpNavigationPreferences> change, boolean persistNow) {
                return desktopSettings().updateSftpNavigation(frame, change, persistNow);
            }
            @Override public boolean flashSftpCompletion(ActiveSessionNode session, ServerNode profile) {
                return controls.flashSftpCompletion(session, profile);
            }
            @Override public void sftpCompletionMessage(String summary) { statusBarPanel.setStatusText(summary); }
            @Override public void place(JDialog window) { workspaceLayouts.place(window, DialogPlacementPreferences.Type.SFTP); }
            @Override public SessionWorkspace sessions() { return sessionWorkspace; }
            @Override public Optional<ServerNode> serverFor(Object target) { return connections.serverFor(target); }
            @Override public boolean inventoryCurrent(ServerNode server) { return MainWindowFactory.this.inventoryCurrent(server); }
            @Override public Optional<SshConnectionParameters> parameters(Window owner, ServerNode server, BooleanSupplier permitted) {
                return connectionParameters(owner, server, permitted);
            }
            @Override public DefaultMutableTreeNode findNode(Object target) { return MainWindowFactory.this.findNode(target); }
            @Override public ExecutionContext.Environment displayedEnvironment(ServerNode server) { return connections.displayedEnvironment(server); }
            @Override public void problem(Component owner, String operation, String reason, String recovery) {
                configurationProblem(owner, operation, reason, recovery);
            }
        }, sftpTransferService, mcpSessionRegistry, log);
        operatorTools = new DesktopOperatorTools(new DesktopOperatorTools.Desktop() {
            @Override public ApplicationSettings settings() { return desktopSettings().settings(); }
            @Override public Optional<DefaultMutableTreeNode> uniqueProfileRow(ConnectionNodeKey key) { return connections.uniqueProfileRow(key); }
            @Override public boolean acceptsSessions() { return shutdown.acceptsSessions(); }
            @Override public SessionWorkspace sessions() { return sessionWorkspace; }
            @Override public Optional<ActiveSessionNode> selectedSession() { return MainWindowFactory.this.selectedSession(); }
            @Override public Optional<Object> selectedUserObject() { return MainWindowFactory.this.selectedUserObject(); }
            @Override public Optional<ServerNode> profileFor(Object target) { return connections.profileFor(target); }
            @Override public boolean activateSession(ActiveSessionNode session, boolean focus) { return MainWindowFactory.this.activateSession(session, focus); }
            @Override public DefaultMutableTreeNode findNode(Object target) { return MainWindowFactory.this.findNode(target); }
            @Override public DefaultMutableTreeNode root() { return connectionTreeDesktop.root(); }
            @Override public ConnectionNodeKey connectionKey(Object target) { return connections.connectionNodeKey(target); }
            @Override public EffectiveConnectionSettings effectiveSettings(ServerNode server) { return connections.effectiveSettings(server); }
            @Override public Optional<SshConnectionParameters> parameters(Window owner, ServerNode server, BooleanSupplier permitted) {
                return connectionParameters(owner, server, permitted);
            }
            @Override public Window windowFor(ActiveSessionNode session) { return MainWindowFactory.this.windowFor(session); }
            @Override public void reconnectOrRetry(ActiveSessionNode session) { sessionLifecycle.reconnectOrRetry(session); }
            @Override public Font fixedWidthFont() { return MainWindowFactory.this.fixedWidthFont(); }
            @Override public DesktopTransfers transfers() { return transfers; }
            @Override public DesktopSessionInteraction interaction() { return interaction; }
            @Override public void placeCapture(JDialog dialog) { workspaceLayouts.place(dialog, DialogPlacementPreferences.Type.TERMINAL_CAPTURE); }
            @Override public void problem(Component owner, String operation, String reason, String recovery) {
                configurationProblem(owner, operation, reason, recovery);
            }
        }, namedForwarding, forwardingRegistry, probeExecutor, knownHosts, mcpAccessControl, mcpSessionRegistry, snippetLibrary, log);
        safetyNets = new DesktopSafetyNets(new DesktopSafetyNets.Desktop() {
            @Override public boolean acceptsSessions() { return shutdown.acceptsSessions(); }
            @Override public boolean isOpen(ActiveSessionNode session) { return sessionWorkspace.contains(session) && !session.isRetiring(); }
            @Override public Optional<ServerNode> profileFor(Object target) { return connections.profileFor(target); }
            @Override public Optional<SshConnectionParameters> parameters(Window owner, ServerNode server, BooleanSupplier permitted) {
                return connectionParameters(owner, server, permitted);
            }
            @Override public Optional<SshConnectionParameters> reviewRoute(Window owner, SshConnectionParameters destination,
                    BooleanSupplier current, cz.auderis.audatty.app.gui.connection.ReviewedSshRouteDialog.Prefill prefill) {
                return cz.auderis.audatty.app.gui.connection.ReviewedSshRouteDialog.show(owner, destination, current, prefill);
            }
            @Override public Window windowFor(ActiveSessionNode session) { return MainWindowFactory.this.windowFor(session); }
            @Override public void problem(Component owner, String operation, String reason, String recovery) {
                configurationProblem(owner, operation, reason, recovery);
            }
            @Override public void refreshActions() { refreshActionState(); }
        }, guardLogin, log);
        interaction = new DesktopSessionInteraction(new DesktopSessionInteraction.Desktop() {
            @Override public void updateStatus(ActiveSessionNode session) { controls.updateStatus(session); }
            @Override public JFrame mainFrame() { return mainFrame; }
            @Override public HelpDesktop help() { return help; }
            @Override public SessionWorkspace sessions() { return sessionWorkspace; }
            @Override public boolean acceptsSessions() { return shutdown.acceptsSessions(); }
            @Override public boolean separateSftpForFullScreen(ActiveSessionNode session) { return transfers.separateForFullScreen(session); }
            @Override public ApplicationSettings settings() { return desktopSettings().settings(); }
            @Override public Optional<ActiveSessionNode> selectedSession() { return MainWindowFactory.this.selectedSession(); }
            @Override public JFrame sessionWindow(ActiveSessionNode session) { return sessionLifecycle.sessionWindow(session); }
            @Override public Action workspaceAction(String label, Runnable action) { return commands.workspaceAction(label, action); }
            @Override public InputSequenceDesktop inputSequences() { return connections.inputSequences(); }
            @Override public SensitiveTextVault vault() { return sensitiveTextVault; }
            @Override public void focusTerminal(Window owner, ActiveSessionNode session) { sessionLifecycle.focusTerminal(owner, session); }
            @Override public boolean activateSession(ActiveSessionNode session, boolean focus) {
                return MainWindowFactory.this.activateSession(session, focus);
            }
            @Override public WindowPlacement overviewPlacement() { return workspaceLayouts.overviewPlacement(); }
            @Override public Font fixedWidthFont() { return MainWindowFactory.this.fixedWidthFont(); }
            @Override public void trackSessionDialog(ActiveSessionNode session, JDialog dialog) { DesktopOperatorTools.trackSessionDialog(session, dialog); }
            @Override public void showSessionPrompt(ActiveSessionNode session, JDialog dialog) { DesktopOperatorTools.showSessionPrompt(session, dialog); }
            @Override public void problem(Component owner, String operation, String reason, String recovery) {
                configurationProblem(owner, operation, reason, recovery);
            }
        }, log);
        initializeWorkspaceStores(frame, sampler);
        shutdown = new DesktopWindowLifecycle(frame, new DesktopWindowLifecycle.Desktop() {
            @Override public SessionWorkspace sessions() { return sessionWorkspace; }
            @Override public StatusBarPanel statusBar() { return statusBarPanel; }
            @Override public DesktopWorkspaceLayouts layouts() { return workspaceLayouts; }
            @Override public ConnectionSettingsWriter connectionWriter() { return connections.connectionSettingsWriter(); }
            @Override public DesktopTransfers transfers() { return transfers; }
            @Override public McpDesktopControls mcpControls() { return mcpDesktopControls(); }
            @Override public DesktopSessionInteraction interaction() { return interaction; }
            @Override public DesktopSessionControls controls() { return controls; }
            @Override public boolean safetyNetRunning() { return safetyNets.anyWatching(); }
            @Override public ApplicationSettings settings() { return desktopSettings().settings(); }
            @Override public boolean canLeaveEditor() { return navigation.canLeaveEditor(); }
            @Override public InputSequenceDesktop inputSequences() { return connections.inputSequences(); }
            @Override public void retireSession(ActiveSessionNode session) { sessionLifecycle.retire(session); }
            @Override public void persistMainWindowLayout(ApplicationSettings settings) { MainWindowFactory.this.persistMainWindowLayout(settings); }
            @Override public void refreshActionState() { MainWindowFactory.this.refreshActionState(); }
        }, sensitiveTextVault, sftpTransferService, mcpSessionLifecycleService, namedForwarding, mcpRuntime, log);
        help = new HelpDesktop(mainFrame, window -> workspaceLayouts.place(window, DialogPlacementPreferences.Type.HELP));
        commands = new DesktopMenuActions(mainMenuFactory, settingsStore, knownHosts, mcpSessionRegistry,
                new DesktopMenuActions.Desktop() {
            @Override public DesktopSafetyNets safetyNets() { return safetyNets; }
            @Override public void showPreferencesDialog(JFrame frame) { MainWindowFactory.this.showPreferencesDialog(frame); }
            @Override public void focusConnectionTree(JFrame frame) { navigation.focusConnectionTree(frame); }
            @Override public ConnectionOrganizationDesktop organizationDesktop() { return connections.organizationDesktop(); }
            @Override public void editSelectedConnectionTags(JFrame frame) { MainWindowFactory.this.editSelectedConnectionTags(frame); }
            @Override public void copyTimeoutToTag(JFrame frame) { MainWindowFactory.this.copyTimeoutToTag(frame); }
            @Override public void renameConnectionGroup(JFrame frame) { MainWindowFactory.this.renameConnectionGroup(frame); }
            @Override public void moveConnectionItem(JFrame frame) { MainWindowFactory.this.moveConnectionItem(frame); }
            @Override public void removeConnectionGroup(JFrame frame) { MainWindowFactory.this.removeConnectionGroup(frame); }
            @Override public void showFileInventory(JFrame frame) { MainWindowFactory.this.showFileInventory(frame); }
            @Override public void chooseEnvironment(JFrame frame) { connections.chooseEnvironment(frame); }
            @Override public void showConnectionProbes(JFrame frame) { operatorTools.showConnectionProbes(frame); }
            @Override public void showCanaryProbes(JFrame frame) { operatorTools.showCanaryProbes(frame); }
            @Override public void detectPlatform(JFrame frame) {
                operatorTools.detectPlatform(frame, connections.organizationDesktop()::offerPlatform);
            }
            @Override public void showNamedTunnels(JFrame frame) { operatorTools.showNamedTunnels(frame); }
            @Override public boolean activateSession(ActiveSessionNode session, boolean focus) { return MainWindowFactory.this.activateSession(session, focus); }
            @Override public void showDiagnostics(JFrame frame) { operatorTools.showDiagnostics(frame); }
            @Override public void showLiveCommunication(JFrame frame) { operatorTools.showLiveCommunication(frame); }
            @Override public McpDesktopControls mcpDesktopControls() { return MainWindowFactory.this.mcpDesktopControls(); }
            @Override public void resetMcpAccess(JFrame frame) { operatorTools.resetMcpAccess(frame); }
            @Override public void requestExit() { shutdown.requestExit(); }
            @Override public void toggleSessionAttention(ActiveSessionNode session) { controls.toggleSessionAttention(session); }
            @Override public void showSessionSettings(ActiveSessionNode session) { controls.showSessionSettings(session); }
            @Override public void showTunnelOverview(JFrame frame) { operatorTools.showTunnelOverview(frame); }
            @Override public HelpDesktop help() { return help; }
            @Override public void showConnectFlow(JFrame frame) { MainWindowFactory.this.showConnectFlow(frame); }
            @Override public Optional<Object> selectedUserObject() { return MainWindowFactory.this.selectedUserObject(); }
            @Override public ConnectionNodeKey connectionNodeKey(Object value) { return connections.connectionNodeKey(value); }
            @Override public SavedConnectionDesktopFlow savedConnections() { return connections.savedConnections(); }
            @Override public void editSavedConnection(JFrame frame, ConnectionNodeKey key) { navigation.editSavedConnection(frame, key); }
            @Override public Optional<DefaultMutableTreeNode> selectedTreeNode() { return connections.selectedTreeNode(); }
            @Override public void removeProfile(JFrame frame, DefaultMutableTreeNode row, ServerNode server) { MainWindowFactory.this.removeProfile(frame, row, server); }
            @Override public Optional<ActiveSessionNode> selectedSession() { return MainWindowFactory.this.selectedSession(); }
            @Override public DesktopTransfers transfers() { return transfers; }
            @Override public boolean detachSession(ActiveSessionNode session, WindowPlacement placement, boolean focus) { return MainWindowFactory.this.detachSession(session, placement, focus); }
            @Override public void disconnectSelectedSession() { MainWindowFactory.this.disconnectSelectedSession(); }
            @Override public void requestDisconnectSession(Window owner, ActiveSessionNode session) { MainWindowFactory.this.requestDisconnectSession(owner, session); }
            @Override public void reconnectSelectedSession() { MainWindowFactory.this.reconnectSelectedSession(); }
            @Override public void closeSelectedSession(JFrame frame) { MainWindowFactory.this.closeSelectedSession(frame); }
            @Override public void showTerminalCapture(ActiveSessionNode session) { operatorTools.showTerminalCapture(session); }
            @Override public Font fixedWidthFont() { return MainWindowFactory.this.fixedWidthFont(); }
            @Override public InputSequenceDesktop inputSequences() { return connections.inputSequences(); }
            @Override public void showServerSnippet(JFrame frame, ActiveSessionNode session, ServerSnippets.Task task) { MainWindowFactory.this.showServerSnippet(frame, session, task); }
            @Override public void showSessionDiagnostics(JFrame frame) { MainWindowFactory.this.showSessionDiagnostics(frame); }
            @Override public void showIncidentEvidence(JFrame frame) { operatorTools.showIncidentEvidence(frame); }
            @Override public void togglePresentationMode() { controls.togglePresentationMode(); }
            @Override public void setPresentationKeystrokeMode(PresentationKeystrokeMode mode) { controls.setPresentationKeystrokeMode(mode); }
            @Override public void addGroup(JFrame frame) { MainWindowFactory.this.addGroup(frame); }
            @Override public void addServer(JFrame frame) { MainWindowFactory.this.addServer(frame); }
            @Override public void duplicateSelectedNode(JFrame frame) { MainWindowFactory.this.duplicateSelectedNode(frame); }
            @Override public void moveSelectedNode(JFrame frame, int direction) { MainWindowFactory.this.moveSelectedNode(frame, direction); }
            @Override public void deleteSelectedNode(JFrame frame) { MainWindowFactory.this.deleteSelectedNode(frame); }
            @Override public void updateStatus(ActiveSessionNode session) { controls.updateStatus(session); }
            @Override public Optional<ServerNode> profileFor(Object value) { return MainWindowFactory.this.profileFor(value); }
            @Override public Optional<UserDiagnostic> sessionSftpBlocker(ActiveSessionNode session) { return MainWindowFactory.this.sessionSftpBlocker(session); }
            @Override public Optional<DefaultMutableTreeNode> selectedGroupTreeNode() { return connections.selectedGroupTreeNode(); }
            @Override public boolean canCopyVirtualProfile(ServerNode server) { return MainWindowFactory.this.canCopyVirtualProfile(server); }
            @Override public boolean isProtectedRootNode(DefaultMutableTreeNode node) { return connections.isProtectedRootNode(node); }
            @Override public boolean canArmAttention(ActiveSessionNode session) { return controls.canArmAttention(session); }
            @Override public DesktopChrome chrome() { return chrome; }
            @Override public MainWindowShellPanel shellPanel() { return shellPanel; }
            @Override public DesktopSessionInteraction interaction() { return interaction; }
            @Override public DesktopWorkspaceLayouts workspace() { return workspaceLayouts; }
            @Override public SessionWorkspace sessions() { return sessionWorkspace; }
            @Override public JFrame mainFrame() { return mainFrame; }
            @Override public void reconnectOrRetry(ActiveSessionNode session) { sessionLifecycle.reconnectOrRetry(session); }
            @Override public void showSessionDiagnostics(Window owner, ActiveSessionNode session) { operatorTools.showSessionDiagnostics(owner, session); }
            @Override public boolean acceptsSessions() { return shutdown.acceptsSessions(); }
            @Override public ApplicationSettings settings() { return desktopSettings().settings(); }
            @Override public boolean removalPending(ServerNode server) { return connections.connectionTreeEditing().removalPending(server); }
            @Override public void problem(Component owner, String operation, String reason, String recovery) { configurationProblem(owner, operation, reason, recovery); }
        });
        frame.setJMenuBar(commands.menuBar(frame));
        frame.setContentPane(contentPane(frame));
        mcpSessionLifecycleService.install(sessionLifecycleDelegate(frame));
        chrome.apply(desktopSettings().settings().uiLayoutSettings().chromeVisibility());
        shutdown.showReady();
        if (Platform.isWindows()) displayObserver.start();
        log.info("Main application window created");
        return frame;
    }

    boolean acceptsSessionRequests() {
        return shutdown.acceptsSessions();
    }

    SwingSessionLifecycleDelegate sessionLifecycleDelegate(JFrame frame) {
        return new SwingSessionLifecycleDelegate(sessionWorkspace, this::acceptsSessionRequests,
                (profileId, permitted) -> {
                    var candidates = java.util.Collections.list(connectionTreeDesktop.root().depthFirstEnumeration()).stream()
                            .map(DefaultMutableTreeNode.class::cast)
                            .map(DefaultMutableTreeNode::getUserObject)
                            .filter(ServerNode.class::isInstance).map(ServerNode.class::cast)
                            .filter(server -> connections.isMcpProfile(server) && server.profile().id().equals(profileId))
                            .limit(2).toList();
                    if (candidates.size() == 1) {
                        connections.savedConnections().resolve(frame, new ConnectionOpenIntent(connections.connectionNodeKey(candidates.getFirst())), false, permitted)
                                .ifPresent(target -> openAdmittedSession(frame, target, false));
                    }
                },
                this::reconnectSession, this::refreshActionState);
    }

    private DesktopSessionLifecycle createSessionLifecycle(JFrame frame) {
        return new DesktopSessionLifecycle(frame, workspacePanel, interaction, mcpSessionRegistry,
                new DesktopSessionLifecycle.Connections() {
            @Override public boolean removed(ServerNode server) { return connections.connectionTreeEditing().removalPending(server); }
            @Override public boolean admit(Window owner, ServerNode server) { return inventoryAdmission(owner, server); }
            @Override public boolean current(ServerNode server) { return inventoryCurrent(server); }
            @Override public Optional<SshConnectionParameters> parameters(Window owner, ServerNode server, BooleanSupplier permitted, SavedConnectionAdmission.Target target) {
                return connectionParameters(owner, server, permitted, target);
            }
            @Override public EffectiveConnectionSettings effective(ServerNode server) { return effectiveSettings(server); }
            @Override public ExecutionContext.Environment environment(ServerNode server) { return connections.localEnvironment(server); }
            @Override public ConnectionNodeKey key(ServerNode server) { return connections.connectionNodeKey(server); }
            @Override public Optional<SavedConnectionAdmission.Target> resolve(ServerNode server) {
                return connections.savedConnections().resolve(frame, new ConnectionOpenIntent(connections.connectionNodeKey(server)), false, () -> true);
            }
            @Override public boolean current(SavedConnectionAdmission.Target target) {
                return connections.admission().revalidate(target) == SavedConnectionAdmission.Status.CURRENT;
            }
        }, new DesktopSessionLifecycle.Rows() {
            @Override public boolean contains(ActiveSessionNode session) { return findNode(session) != null; }
            @Override public boolean contains(ServerNode server) { return findNode(server) != null; }
            @Override public ServerNode parent(ActiveSessionNode session) {
                var node = findNode(session);
                return node != null && node.getParent() instanceof DefaultMutableTreeNode parent && parent.getUserObject() instanceof ServerNode server ? server : null;
            }
            @Override public void add(ServerNode server, ActiveSessionNode session) {
                var serverNode = findNode(server);
                connectionTreeDesktop.aliases().reveal(serverNode);
                var node = new DefaultMutableTreeNode(session);
                serverNode.add(node);
                treeModel.nodesWereInserted(serverNode, new int[] { serverNode.getIndex(node) });
                connectionTree.expandPath(new TreePath(serverNode.getPath()));
            }
            @Override public void changed(ActiveSessionNode session) {
                var node = findNode(session);
                if (node != null) treeModel.nodeChanged(node);
            }
            @Override public void reveal(ActiveSessionNode session) { navigation.revealSession(session); }
            @Override public void recordSelected(String id) { recordSelectedSession(id); }
            @Override public void showApplication() {
                var owner = (JFrame) SwingUtilities.getWindowAncestor(workspacePanel);
                selectApplicationRoot();
                navigation.showSelectedNode(owner);
            }
            @Override public void retirementCompleted(ActiveSessionNode session, Throwable failure) {
                var node = findNode(session);
                if (failure == null) {
                    if (node != null) {
                        boolean selected = connections.selectedTreeNode().orElse(null) == node;
                        treeModel.removeNodeFromParent(node);
                        connections.connectionTreeEditing().removeEmptyClosingGroup();
                        if (selected && shutdown.acceptsSessions()) selectApplicationRoot();
                    }
                } else {
                    if (node != null) treeModel.nodeChanged(node);
                    String message = OperationDiagnostics.report(log, "Close session " + session.id(), "SESSION_CLEANUP_FAILED",
                            "The session could not finish closing. Check the application log before exiting.");
                    if (connections.selectedTreeNode().orElse(null) == node && statusBarPanel != null) statusBarPanel.setStatusText(message);
                }
            }
        }, new DesktopSessionLifecycle.Presentation() {
            @Override public boolean acceptsSessions() { return shutdown.acceptsSessions(); }
            @Override public boolean canActivateDocked(boolean focus) {
                var editor = navigation.currentEditor();
                return editor == null || !editor.isDirty() || (focus && navigation.canLeaveEditor());
            }
            @Override public boolean canLeaveEditor() { return navigation.canLeaveEditor(); }
            @Override public Component localFocus() { return connectionTree.isShowing() ? connectionTree : workspacePanel; }
            @Override public void status(ActiveSessionNode session) { controls.updateStatus(session); }
            @Override public void statusText(String text) { statusBarPanel.setStatusText(text); }
            @Override public void refreshActions() { refreshActionState(); }
            @Override public boolean safetyNetRunning(ActiveSessionNode session) { return safetyNets.watching(session); }
            @Override public void installTools(ActiveSessionNode session) {
                controls.installSessionTools(session);
                if (Platform.isWindows()) displayAppearance.track(session);
            }
            @Override public void untrackDisplay(ActiveSessionNode session) { displayAppearance.untrack(session); }
            @Override public void installDetachedActions(DetachedSessionWindow window, ActiveSessionNode session) { commands.installDetachedActions(window, session); }
            @Override public Action workspaceAction(String name, Runnable operation) { return commands.workspaceAction(name, operation); }
            @Override public void capture(ActiveSessionNode session) { operatorTools.showTerminalCapture(session); }
            @Override public void diagnostic(ActiveSessionNode session, UserDiagnostic diagnostic) { showSessionFailure(windowFor(session), session, diagnostic); }
            @Override public void problem(Window owner, String operation, String reason, String recovery) { configurationProblem(owner, operation, reason, recovery); }
            @Override public void prompt(ActiveSessionNode session, JDialog dialog) { DesktopOperatorTools.showSessionPrompt(session, dialog); }
            @Override public void specialKeyMode(boolean sent) { commands.specialKeyModeAction().putValue(Action.SELECTED_KEY, sent); }
            @Override public void stopPresentation(ActiveSessionNode session) { controls.stopPresentationFor(session); }
            @Override public java.util.concurrent.CompletionStage<Void> closeSessionSftp(ActiveSessionNode session) {
                return transfers.closeSessionSftp(session);
            }
        }, sessionTerminals, connector, terminalFeaturePolicyService, log);
    }

    private JComponent contentPane(JFrame frame) {
        initializeNavigation();
        statusBarPanel = statusBarPanelProvider.get();
        statusBarPanel.setMcpStatusText(mcpStatusText());
        workspacePanel = workspacePanelProvider.get();
        sessionLifecycle = createSessionLifecycle(frame);
        sessionWorkspace = sessionLifecycle.workspace();
        connectionTreeDesktop = new ConnectionTreeDesktopModel(() -> desktopSettings().settings(), this::addSshConfigVirtualGroup);
        connections.publishMcpProfileAuthority();
        connectionTreeDesktop.initialize(this::tagsForTreeNode, this::displayedEnvironment, () -> {
            if (navigation.checkingEditorNavigation()) return;
            if (selectedSession().isPresent() || selectedUserObject().orElse(null) instanceof ActiveSessionNode) {
                refreshActionState();
            } else {
                navigation.showSelectedNode(frame);
            }
        }, path -> navigation.activateTreeRow(frame, path), path -> navigation.treeRowMenu(frame, path));
        connectionTree = connectionTreeDesktop.tree();
        treeModel = connectionTreeDesktop.treeModel();
        interaction.observeInputFocus(frame);
        interaction.installWindowGestures(frame, () -> selectedSession().orElse(null));

        controls.start();
        var managerPanel = new ConnectionManagerPanel(connectionTree);
        final UiLayoutSettings layoutSettings = desktopSettings().settings().uiLayoutSettings();
        shellPanel = new MainWindowShellPanel(managerPanel, workspacePanel, statusBarPanel, layoutSettings,
                commands.managerVisibilityAction(), commands.overviewAction(), commands.compactModeAction(), commands.actionSet(), commands.findProfilesAction());
        chrome = new DesktopChrome(frame, shellPanel, sessionWorkspace, commands.managerVisibilityAction(),
                commands.detailedStatusVisibilityAction(), commands.sessionToolbarVisibilityAction(), commands.compactModeAction(),
                layoutSettings.chromeBeforeCompact(), this::refreshConnectionEditingActions);
        connectionTreeDesktop.restore(layoutSettings);
        if (!(workspacePanel.getComponentCount() > 0 && workspacePanel.getComponent(0) instanceof ApplicationOverviewPanel)) {
            var application = (ApplicationNode) connectionTreeDesktop.root().getUserObject();
            sessionWorkspace.owner(application);
            sessionWorkspace.showConfiguration(navigation.applicationPanel(frame, application));
        }
        configuredFileInventory().ifPresent(source -> refreshFileInventory(frame, source));
        refreshActionState();
        return shellPanel;
    }

    private void initializeNavigation() {
        navigation = new DesktopConnectionNavigation(new DesktopConnectionNavigation.Desktop() {
            @Override public boolean activateSession(ActiveSessionNode session, boolean focus) { return MainWindowFactory.this.activateSession(session, focus); }
            @Override public SavedConnectionDesktopFlow savedConnections() { return connections.savedConnections(); }
            @Override public ConnectionNodeKey connectionNodeKey(Object target) { return connections.connectionNodeKey(target); }
            @Override public Action workspaceAction(String label, Runnable work) { return commands.workspaceAction(label, work); }
            @Override public Action action(String label, Runnable work) { return MainWindowFactory.this.action(label, work); }
            @Override public Optional<ServerNode> profileFor(Object target) { return connections.profileFor(target); }
            @Override public void reconnectOrRetry(ActiveSessionNode session) { sessionLifecycle.reconnectOrRetry(session); }
            @Override public Optional<UserDiagnostic> sessionSftpBlocker(ActiveSessionNode session) { return MainWindowFactory.this.sessionSftpBlocker(session); }
            @Override public void openInspectorSftp(Window frame, ActiveSessionNode session, SessionCurrentDirectory directory) { MainWindowFactory.this.openInspectorSftp(frame, session, directory); }
            @Override public Window windowFor(ActiveSessionNode session) { return MainWindowFactory.this.windowFor(session); }
            @Override public boolean reattachSession(ActiveSessionNode session, boolean focus) { return MainWindowFactory.this.reattachSession(session, focus); }
            @Override public boolean detachSession(ActiveSessionNode session, WindowPlacement placement, boolean focus) { return MainWindowFactory.this.detachSession(session, placement, focus); }
            @Override public Optional<ActiveSessionNode> findSessionById(String id) { return MainWindowFactory.this.findSessionById(id); }
            @Override public boolean requestCloseSession(Window frame, ActiveSessionNode session) { return MainWindowFactory.this.requestCloseSession(frame, session); }
            @Override public void requestDisconnectSession(Window frame, ActiveSessionNode session) { MainWindowFactory.this.requestDisconnectSession(frame, session); }
            @Override public void saveTemporaryAsProfile(JFrame frame, ServerNode server) { MainWindowFactory.this.saveTemporaryAsProfile(frame, server); }
            @Override public boolean inventoryCurrent(ServerNode server) { return MainWindowFactory.this.inventoryCurrent(server); }
            @Override public Optional<ConfigurationSourceSettings> configuredFileInventory() { return MainWindowFactory.this.configuredFileInventory(); }
            @Override public void refreshFileInventory(JFrame frame, ConfigurationSourceSettings source) { MainWindowFactory.this.refreshFileInventory(frame, source); }
            @Override public Optional<DefaultMutableTreeNode> uniqueProfileRow(ConnectionNodeKey key) { return connections.uniqueProfileRow(key); }
            @Override public boolean canCopyVirtualProfile(ServerNode server) { return MainWindowFactory.this.canCopyVirtualProfile(server); }
            @Override public void copyVirtualProfile(JFrame frame, ServerNode server) { MainWindowFactory.this.copyVirtualProfile(frame, server); }
            @Override public void removeProfile(JFrame frame, DefaultMutableTreeNode node, ServerNode server) { MainWindowFactory.this.removeProfile(frame, node, server); }
            @Override public DefaultMutableTreeNode uniqueGroupNode(GroupIdentity identity) { return connections.uniqueGroupNode(identity); }
            @Override public GroupIdentity groupIdentity(GroupNode group) { return connections.groupIdentity(group); }
            @Override public void revealConnectionNode(DefaultMutableTreeNode node) { connections.revealConnectionNode(node); }
            @Override public Optional<Object> selectedUserObject() { return MainWindowFactory.this.selectedUserObject(); }
            @Override public DefaultMutableTreeNode findNode(Object owner) { return MainWindowFactory.this.findNode(owner); }
            @Override public void refreshActionState() { MainWindowFactory.this.refreshActionState(); }
            @Override public void chooseFileInventory(JFrame frame) { MainWindowFactory.this.chooseFileInventory(frame); }
            @Override public MainWindowConfigurationController configurationController(Object owner) { return MainWindowFactory.this.configurationController(owner); }
            @Override public boolean saveOpenSshAliasView(JFrame frame, boolean firstOnly) { return MainWindowFactory.this.saveOpenSshAliasView(frame, firstOnly); }
            @Override public JComponent fileInventoryProfilePanel(JFrame frame, ServerNode server) { return MainWindowFactory.this.fileInventoryProfilePanel(frame, server); }
            @Override public void updateRecentWorkspaces(JFrame frame, ApplicationOverviewPanel panel) { MainWindowFactory.this.updateRecentWorkspaces(frame, panel); }
            @Override public void configurationProblem(Component owner, String operation, String reason, String recovery) { MainWindowFactory.configurationProblem(owner, operation, reason, recovery); }
            @Override public SessionWorkspace sessions() { return sessionWorkspace; }
            @Override public boolean acceptsSessions() { return shutdown.acceptsSessions(); }
            @Override public boolean removalPending(ServerNode server) { return connections.connectionTreeEditing().removalPending(server); }
            @Override public FileInventorySources.View inventoryView(ConfigurationSourceSettings source) { return connections.fileInventory().current(source.id(), Path.of(source.location())); }
            @Override public DefaultMutableTreeNode rootTreeNode() { return connectionTreeDesktop.root(); }
            @Override public JTree connectionTree() { return connectionTree; }
            @Override public DefaultTreeModel treeModel() { return treeModel; }
            @Override public MainWindowShellPanel shellPanel() { return shellPanel; }
            @Override public DesktopChrome chrome() { return chrome; }
            @Override public DesktopMenuActions commands() { return commands; }
            @Override public WorkspacePanel workspacePanel() { return workspacePanel; }
            @Override public StatusBarPanel statusBarPanel() { return statusBarPanel; }
            @Override public MainWindowConfigurationPanelFactory configurationPanelFactory() { return configurationPanelFactory; }
            @Override public ApplicationSettings settings() { return desktopSettings().settings(); }
            @Override public DesktopSessionInteraction interaction() { return interaction; }
        }, log);
    }

    private String mcpStatusText() {
        return mcpStatusText(mcpRuntime.status());
    }

    private static String mcpStatusText(McpRuntimeStatus status) {
        return switch (status.state()) {
            case STOPPED -> "";
            default -> "MCP · " + status.state().name().toLowerCase(java.util.Locale.ROOT);
        };
    }

    void updateMcpStatus(McpRuntimeStatus status) {
        statusBarPanel.setMcpStatusText(mcpStatusText(status));
    }

    boolean activateSession(ActiveSessionNode session, boolean focus) { return sessionLifecycle.activate(session, focus); }
    Window windowFor(ActiveSessionNode session) { return sessionLifecycle.windowFor(session); }
    boolean detachSession(ActiveSessionNode session, WindowPlacement placement, boolean focus) { return sessionLifecycle.detach(session, placement, focus); }
    boolean reattachSession(ActiveSessionNode session, boolean focus) { return sessionLifecycle.reattach(session, focus); }
    private MainWindowConfigurationController configurationController(Object owner) { return connections.connectionConfiguration().controller(owner); }
    private void showConnectFlow(JFrame frame) { connections.adHocConnections().show(frame); }
    private void addServer(JFrame frame) { connections.connectionProfiles().addServer(frame); }
    private void saveTemporaryAsProfile(JFrame frame, ServerNode server) { connections.connectionProfiles().saveTemporaryAsProfile(frame, server); }
    private boolean canCopyVirtualProfile(ServerNode server) { return connections.connectionProfiles().canCopyVirtualProfile(server); }
    private void copyVirtualProfile(JFrame frame, ServerNode server) { connections.connectionProfiles().copyVirtualProfile(frame, server); }
    private void duplicateSelectedNode(JFrame frame) { connections.connectionTreeEditing().duplicateSelectedNode(frame); }
    private void moveSelectedNode(JFrame frame, int direction) { connections.connectionTreeEditing().moveSelectedNode(frame, direction); }
    private void deleteSelectedNode(JFrame frame) { connections.connectionTreeEditing().deleteSelectedNode(frame); }
    private void removeProfile(JFrame frame, DefaultMutableTreeNode node, ServerNode server) { connections.connectionTreeEditing().removeProfile(frame, node, server); }

    void openSession(JFrame frame, ServerNode serverNode) {
        if (navigation.canLeaveEditor()) openSession(frame, serverNode, () -> true, true);
    }

    private void addGroup(JFrame frame) { connections.connectionGroups().addGroup(frame); }
    private void renameConnectionGroup(JFrame frame) { connections.connectionGroups().rename(frame); }
    private void moveConnectionItem(JFrame frame) { connections.connectionGroups().move(frame); }
    private void removeConnectionGroup(JFrame frame) { connections.connectionGroups().remove(frame); }

    void openSession(JFrame frame, ServerNode serverNode, BooleanSupplier permitted, boolean activate) {
        if (serverNode.isTemporary()) openSession(frame, serverNode, Optional.empty(), permitted, activate);
        else connections.savedConnections().resolve(frame, new ConnectionOpenIntent(connections.connectionNodeKey(serverNode)), false, permitted)
                .ifPresent(target -> openAdmittedSession(frame, target, activate));
    }

    private void openSession(JFrame frame, ServerNode serverNode, Optional<SshConnectionParameters> explicitParameters,
                             BooleanSupplier permitted) {
        openSession(frame, serverNode, explicitParameters, permitted, true);
    }

    private Optional<ActiveSessionNode> openSession(JFrame frame, ServerNode serverNode,
                                                   Optional<SshConnectionParameters> explicitParameters,
                                                   BooleanSupplier permitted, boolean activate) {
        return openSession(frame, serverNode, explicitParameters, permitted, activate, null);
    }

    private Optional<ActiveSessionNode> openAdmittedSession(JFrame frame, SavedConnectionAdmission.Target target, boolean activate) {
        return openSession(frame, target.server(), Optional.empty(),
                () -> connections.admission().revalidate(target) == SavedConnectionAdmission.Status.CURRENT, activate, target);
    }

    private Optional<ActiveSessionNode> openSession(JFrame frame, ServerNode serverNode,
                                                   Optional<SshConnectionParameters> explicitParameters,
                                                   BooleanSupplier permitted, boolean activate, SavedConnectionAdmission.Target target) {
        return sessionLifecycle.open(frame, serverNode, explicitParameters, permitted, activate, target);
    }

    private Optional<SshConnectionParameters> connectionParameters(JFrame frame, ServerNode serverNode) {
        return connectionParameters(frame, serverNode, shutdown::acceptsSessions);
    }

    private Optional<SshConnectionParameters> connectionParameters(Window frame, ServerNode serverNode, BooleanSupplier loginPermitted) {
        return connectionParameters(frame, serverNode, loginPermitted, null);
    }

    private Optional<SshConnectionParameters> connectionParameters(Window frame, ServerNode serverNode, BooleanSupplier loginPermitted,
                                                                   SavedConnectionAdmission.Target target) {
        return new SessionConnectionParameters(this::inventoryAdmission, this::effectiveSettings, log)
                .resolve(frame, serverNode, loginPermitted, target);
    }

    private void recordSelectedSession(String selectedSessionId) {
        for (int index = 0; index < connectionTreeDesktop.root().getChildCount(); index++) {
            recordSelectedSession((DefaultMutableTreeNode) connectionTreeDesktop.root().getChildAt(index), selectedSessionId);
        }
    }

    private void recordSelectedSession(DefaultMutableTreeNode node, String selectedSessionId) {
        Object value = node.getUserObject();
        if (value instanceof ActiveSessionNode sessionNode) {
            sessionNode.coordinator().recordSelected(sessionNode.id().equals(selectedSessionId));
        }
        for (int index = 0; index < node.getChildCount(); index++) {
            recordSelectedSession((DefaultMutableTreeNode) node.getChildAt(index), selectedSessionId);
        }
    }

    private void disconnectSelectedSession() {
        selectedSession().ifPresent(session -> requestDisconnectSession(windowFor(session), session));
    }

    private void requestDisconnectSession(Window owner, ActiveSessionNode session) {
        sessionLifecycle.requestDisconnect(owner, session);
    }

    private void reconnectSelectedSession() {
        selectedSession().ifPresent(session -> {
            log.info("Reconnect selected SSH session requested sessionId={} title={}", session.id(), session.title());
            sessionLifecycle.reconnectOrRetry(session);
        });
    }

    void reconnectSession(ActiveSessionNode session, BooleanSupplier permitted) { sessionLifecycle.reconnect(session, permitted); }

    private void closeSelectedSession(JFrame frame) {
        selectedSession().ifPresent(session -> requestCloseSession(frame, session));
    }

    boolean requestCloseSession(Window frame, ActiveSessionNode session) { return sessionLifecycle.requestClose(frame, session); }
    CompletionStage<Void> closeSession(ActiveSessionNode session) { return sessionLifecycle.close(session); }

    private void selectApplicationRoot() {
        connectionTree.setSelectionPath(new TreePath(connectionTreeDesktop.root().getPath()));
    }

    private DesktopSettings desktopSettings() {
        if (desktopSettings == null) {
            desktopSettings = new DesktopSettings(settingsStore, new DesktopSettings.Desktop() {
                @Override public boolean acceptsSessions() { return shutdown.acceptsSessions(); }
                @Override public boolean writable(Component owner) { return connections.connectionSettingsWritable(owner); }
                @Override public DisplayAppearanceDialog.ReferenceDisplay referenceDisplay(JFrame owner) {
                    return appearanceReference(owner);
                }
                @Override public UiLayoutSettings currentLayout(JFrame frame) { return currentUiLayoutSettings(frame); }
                @Override public UiLayoutSettings persistedLayout(JFrame frame) { return workspaceLayouts.uiLayoutSettingsForPersistence(frame); }
                @Override public boolean hasActiveProfile() { return workspaceLayouts.hasActiveProfile(); }
                @Override public ConfigurationTree currentTree(ApplicationSettings current) {
                    var internalRoot = connectionTreeDesktop.internalRoot();
                    return current.configurationTree().withInternalRoot(ConnectionTreeSnapshot.toConnectionGroup(
                            (GroupNode) internalRoot.getUserObject(), internalRoot))
                            .withVirtualServerOverlays(ConnectionTreeSnapshot.virtualServerOverlays(current, connections.configurationServers()));
                }
                @Override public InputSequenceDesktop inputSequences() { return connections.inputSequences(); }
                @Override public javax.swing.JComponent snippetVariables(JFrame frame, Runnable saved) {
                    return connections.applicationSnippetVariables(frame, saved);
                }
                @Override public SensitiveTextVault vault() { return sensitiveTextVault; }
                @Override public void restoreChrome(UiLayoutSettings.ChromeVisibility visible, UiLayoutSettings.ChromeVisibility beforeCompact) { chrome.restore(visible, beforeCompact); }
                @Override public void applyAliases(boolean firstOnly) { applyOpenSshAliasDisplay(firstOnly); }
                @Override public void refreshTerminals() { controls.refreshOpenTerminalVisuals(); }
                @Override public void publishProfileAuthority() { connections.publishMcpProfileAuthority(); }
                @Override public void problem(Component owner, String operation, String reason, String recovery) { configurationProblem(owner, operation, reason, recovery); }
            }, log);
        }
        return desktopSettings;
    }

    private void showPreferencesDialog(JFrame frame) { desktopSettings().showPreferences(frame); }

    private DisplayAppearanceDialog.ReferenceDisplay appearanceReference(JFrame owner) {
        if (!Platform.isWindows()) return null;
        return changed -> {
            Component pane = sessionWorkspace.committedSession().<Component>map(ActiveSessionNode::terminalPanel)
                    .filter(Component::isShowing).filter(candidate -> {
                        var host = SwingUtilities.getWindowAncestor(candidate);
                        return host == owner || host != null && host.getOwner() == owner;
                    }).orElse(workspacePanel);
            return displayAppearance.watchDisplay(pane, changed)::close;
        };
    }
    private McpDesktopControls mcpDesktopControls() {
        if (mcpDesktopControls == null) {
            mcpDesktopControls = new McpDesktopControls(mcpRuntime, () -> desktopSettings().settings().mcpSettings(),
                    () -> shutdown.acceptsSessions(), this::updateMcpStatus, log);
        }
        return mcpDesktopControls;
    }

    Optional<ServerNode> profileFor(Object target) { return connections.profileFor(target); }
    Optional<UserDiagnostic> sessionSftpBlocker(ActiveSessionNode session) { return transfers.sessionSftpBlocker(session); }

    private void openInspectorSftp(Window owner, ActiveSessionNode session, SessionCurrentDirectory directory) {
        transfers.openInspectorSftp(owner, session, directory);
    }

    private void showSessionDiagnostics(JFrame frame) { operatorTools.showSessionDiagnostics(frame); }
    private void showSessionDiagnostics(Window owner, ActiveSessionNode session) { operatorTools.showSessionDiagnostics(owner, session); }
    private void showSessionFailure(Window owner, ActiveSessionNode session, UserDiagnostic diagnostic) {
        operatorTools.showSessionFailure(owner, session, diagnostic);
    }
    private void showServerSnippet(JFrame frame, ActiveSessionNode session, ServerSnippets.Task initial) {
        operatorTools.showServerSnippet(frame, session, initial);
    }
    void refreshActionState() {
        if (connectionTreeDesktop != null && connectionTree != null) connectionTreeDesktop.displayedSession(selectedSession().orElse(null));
        commands.refreshActionState();
    }
    private void refreshConnectionEditingActions() { commands.refreshConnectionEditingActions(); }
    private Action action(String label, Runnable run) { return commands.action(label, run); }
    private ExecutionContext.Environment displayedEnvironment(ServerNode server) { return connections.displayedEnvironment(server); }

    private Optional<Object> selectedUserObject() {
        return connections.selectedTreeNode().map(DefaultMutableTreeNode::getUserObject);
    }

    private List<cz.auderis.audatty.settings.TagDefinition> tagsForTreeNode(DefaultMutableTreeNode node) { return connections.organizationDesktop().tagsForTreeNode(node); }
    private void editSelectedConnectionTags(JFrame frame) { connections.organizationDesktop().editSelectedConnectionTags(frame); }
    private void copyTimeoutToTag(JFrame frame) { connections.organizationDesktop().copyTimeoutToTag(frame); }

    static <T> T runWithProgress(Component owner, String title, String message, java.util.concurrent.Callable<T> operation)
            throws InterruptedException, java.util.concurrent.ExecutionException {
        return ConnectionSettingsWriter.runWithProgress(owner, title, message, operation);
    }

    private static void configurationProblem(Component owner, String operation, String reason, String recovery) {
        DesktopConnectionBindings.showProblem(log, owner, operation, reason, recovery);
    }

    private Optional<ConfigurationSourceSettings> configuredFileInventory() { return connections.fileInventory().configured(); }
    private void showFileInventory(JFrame frame) { connections.fileInventory().show(frame); }
    private void chooseFileInventory(JFrame frame) { connections.fileInventory().choose(frame); }
    private void refreshFileInventory(JFrame frame, ConfigurationSourceSettings source) { connections.fileInventory().refresh(frame, source); }
    private boolean inventoryCurrent(ServerNode server) { return connections.fileInventory().current(server); }
    private boolean inventoryAdmission(Window owner, ServerNode server) { return connections.fileInventory().admit(owner, server); }

    private JComponent fileInventoryProfilePanel(JFrame frame, ServerNode server) {
        var panel = new javax.swing.JPanel(new net.miginfocom.swing.MigLayout("insets 12, fill", "[grow,fill]", "[][grow,fill]"));
        var open = new javax.swing.JButton("Open Session");
        open.addActionListener(event -> connections.savedConnections().open(frame, new ConnectionOpenIntent(connections.connectionNodeKey(server))));
        open.setEnabled(inventoryCurrent(server));
        if (open.isEnabled()) {
            panel.add(open, "left, wrap");
        } else {
            open.setToolTipText("Refresh this inventory before connecting.");
            panel.add(open, "left, split 2");
            panel.add(new javax.swing.JButton(action("Choose File…", () -> chooseFileInventory(frame))), "left, wrap");
        }
        panel.add(new cz.auderis.audatty.app.gui.config.EffectiveSettingsPanel(() -> explainEffectiveSettings(server)));
        return panel;
    }

    void reviewExternalConnection(JFrame frame, ConnectionOpenIntent intent) {
        connections.savedConnections().review(frame, intent, true);
    }

    private void initializeWorkspaceStores(JFrame frame, Supplier<DisplaySetup> sampler) {
        workspaceLayouts = new DesktopWorkspaceLayouts(ApplicationPaths.audattyHome(), frame, sampler,
                desktopSettings().settings().uiLayoutSettings(), new DesktopWorkspaceLayouts.Desktop() {
            @Override public SessionWorkspace sessions() { return sessionWorkspace; }
            @Override public UiLayoutSettings storedLayout() { return desktopSettings().settings().uiLayoutSettings(); }
            @Override public java.util.Set<DisplayId> positionDisplays() {
                return desktopSettings().settings().configurationTree().displayPositionPreferences().stream()
                        .map(DisplayPositionPreference::display).collect(java.util.stream.Collectors.toUnmodifiableSet());
            }
            @Override public List<DisplayObservation> observedDisplays() { return displayAppearance.inventory(); }
            @Override public java.util.concurrent.CompletableFuture<List<DisplayObservation>> sampleDisplays(boolean fresh) {
                return fresh ? displayAppearance.resampleInventory() : displayAppearance.sample();
            }
            @Override public MainWindowShellPanel shellPanel() { return shellPanel; }
            @Override public DesktopChrome chrome() { return chrome; }
            @Override public SessionOverviewWindow overview() { return interaction.overview(); }
            @Override public Optional<ActiveSessionNode> selectedSession() { return MainWindowFactory.this.selectedSession(); }
            @Override public Optional<String> savedReference(ActiveSessionNode session) {
                return profileFor(session).map(profile -> connections.connectionNodeKey(profile).externalForm());
            }
            @Override public SavedConnectionAdmission admission() { return connections.admission(); }
            @Override public Optional<ActiveSessionNode> review(JFrame owner, SavedConnectionAdmission.Target target) {
                return connections.savedConnections().review(owner, target, false);
            }
            @Override public void sessionRoleChanged(ActiveSessionNode session) {
                var row = findNode(session);
                if (row != null) treeModel.nodeChanged(row);
                refreshActionState();
            }
            @Override public void activate(ActiveSessionNode session) { activateSession(session, false); }
            @Override public boolean canDock(ActiveSessionNode session, DetachedSessionWindow window) {
                return sessionLifecycle.canDock(session, window);
            }
            @Override public void detach(ActiveSessionNode session, WindowPlacement placement) {
                detachSession(session, placement, false);
            }
            @Override public boolean canShowMain() { return navigation.currentEditor() == null; }
            @Override public boolean acceptsSessions() { return shutdown.acceptsSessions(); }
            @Override public void exitFullScreen() { interaction.fullScreen().exit(false); }
            @Override public void refreshActions() { refreshActionState(); }
            @Override public void recentsChanged(JFrame owner) {
                if (workspacePanel.getComponentCount() > 0 && workspacePanel.getComponent(0) instanceof ApplicationOverviewPanel panel)
                    updateRecentWorkspaces(owner, panel);
            }
            @Override public void status(String text) { statusBarPanel.setStatusText(text); }
            @Override public List<String> expandedConnectionKeys(UiLayoutSettings fallback) {
                return connectionTreeDesktop.manager() == null || connectionTree == null
                        ? fallback.expandedConnectionNodeKeys() : connectionTreeDesktop.manager().expandedKeys(connectionTree);
            }
            @Override public String selectedConnectionKey() { return connections.selectedConnectionNodeKey(); }
            @Override public void problem(Component owner, String operation, String reason, String recovery) {
                configurationProblem(owner, operation, reason, recovery);
            }
            @Override public <T> T progress(JFrame owner, String operation, java.util.concurrent.Callable<T> work)
                    throws InterruptedException, java.util.concurrent.ExecutionException {
                return runWithProgress(owner, operation, "Working with saved workspace profiles…", work);
            }
        }, log);
    }

    private void updateRecentWorkspaces(JFrame frame, ApplicationOverviewPanel panel) {
        panel.setRecentWorkspaces(workspaceLayouts.recentActions(frame, this::action));
    }

    void reviewSavedWorkspace(JFrame frame, String name) {
        workspaceLayouts.reviewSavedWorkspace(frame, name);
    }

    void openWorkspace(JFrame frame, WorkspaceProfile profile, boolean recordRecent) {
        workspaceLayouts.openWorkspace(frame, profile, recordRecent);
    }

    DefaultMutableTreeNode findNode(Object value) { return connectionTreeDesktop.lookup().findNode(value); }
    private EffectiveConnectionSettings effectiveSettings(ServerNode server) { return connections.effectiveSettings(server); }
    private EffectiveConnectionExplanation explainEffectiveSettings(ServerNode server) { return connections.explainEffectiveSettings(server); }
    private TerminalPreferences ancestorTerminalPreferences(ServerNode server) { return connections.ancestorTerminalPreferences(server); }
    private TerminalPreferences ancestorTerminalPreferences(GroupNode group) { return connections.ancestorTerminalPreferences(group); }

    private Optional<ActiveSessionNode> selectedSession() {
        return sessionWorkspace == null ? Optional.empty() : sessionWorkspace.selectedSession();
    }

    Optional<ServerNode> findServerById(String profileId) {
        return findServerById(connectionTreeDesktop.root(), profileId == null ? "" : profileId.trim());
    }

    private Optional<ServerNode> findServerById(DefaultMutableTreeNode node, String profileId) {
        Object userObject = node.getUserObject();
        if (userObject instanceof ServerNode serverNode && connections.isMcpProfile(serverNode) && serverNode.profile().id()
                                                                             .equals(profileId)) {
            return Optional.of(serverNode);
        }
        for (int index = 0; index < node.getChildCount(); index++) {
            Optional<ServerNode> found = findServerById((DefaultMutableTreeNode) node.getChildAt(index), profileId);
            if (found.isPresent()) {
                return found;
            }
        }
        return Optional.empty();
    }

    private void reviewAgentCommand(cz.auderis.audatty.mcp.api.McpStagedCommand.Request request,
                                    cz.auderis.audatty.mcp.api.McpStagedCommand.Result proposal) {
        var session = findSessionById(request.sessionId());
        if (session.isEmpty()) {
            mcpSessionRegistry.declineStagedCommand(proposal.proposalId());
            return;
        }
        var review = new CommandEditorDialog(windowFor(session.get()), new InputTargetControl(() -> session, false),
                text -> mcpSessionRegistry.submitStagedCommand(proposal.proposalId(), text),
                () -> mcpSessionRegistry.stagedCommandDelivery(proposal.proposalId()));
        review.setDefaultCloseOperation(javax.swing.WindowConstants.DISPOSE_ON_CLOSE);
        review.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowClosed(java.awt.event.WindowEvent event) {
                mcpSessionRegistry.declineStagedCommand(proposal.proposalId());
                session.get().untrackDialog(review);
            }
        });
        session.get().trackDialog(review);
        review.setFixedWidthFont(fixedWidthFont());
        review.replaceTextAndShow(request.command());
    }

    Optional<ActiveSessionNode> findSessionById(String sessionId) {
        return sessionWorkspace.findSession(sessionId);
    }

    static EffectiveConnectionExplanation explainEffectiveSettings(ApplicationSettings settings, List<ConnectionGroup> ancestors,
                                                                    ServerNode server, List<ServerNode> candidates) {
        return ConnectionTreeSnapshot.explainEffectiveSettings(settings, ancestors, server, candidates);
    }

    private DefaultMutableTreeNode addSshConfigVirtualGroup(DefaultMutableTreeNode parent) { return connections.openSshSourceDesktop().addSource(parent); }
    private boolean saveOpenSshAliasView(JFrame frame, boolean firstOnly) { return connections.openSshSourceDesktop().saveView(frame, firstOnly); }
    private void applyOpenSshAliasDisplay(boolean firstOnly) { connections.openSshSourceDesktop().applyView(firstOnly); }
    private void saveSettings(JFrame frame) { desktopSettings().saveSettings(frame); }
    private void persistMainWindowLayout(ApplicationSettings finalSettings) { desktopSettings().persistMainWindowLayout(finalSettings); }

    private UiLayoutSettings currentUiLayoutSettings(JFrame frame) {
        return workspaceLayouts.currentUiLayoutSettings(frame);
    }

    private ApplicationSettings loadSettings(JFrame frame) { return desktopSettings().loadSettings(frame); }

    private Font fixedWidthFont() {
        return FixedWidthFonts.resolve(FontChoice.terminal(desktopSettings().settings().terminalPreferences())).font();
    }

}
