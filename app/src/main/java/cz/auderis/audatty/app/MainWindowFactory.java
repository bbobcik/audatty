package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.diagnostics.DiagnosticsDialog;
import cz.auderis.audatty.app.gui.presentation.PresentationWindow;
import cz.auderis.audatty.app.gui.mcp.PermanentMcpTokenDialog;
import cz.auderis.audatty.app.gui.forwarding.NamedForwarding;
import cz.auderis.audatty.app.gui.forwarding.NamedForwardingDialog;
import cz.auderis.audatty.app.gui.probe.CanaryProbeDialog;
import cz.auderis.audatty.app.gui.probe.CanaryProbeRun;
import cz.auderis.audatty.app.gui.probe.HumanProbeDialog;

import cz.auderis.audatty.app.gui.connection.ApplicationNode;
import cz.auderis.audatty.app.gui.connection.ConnectDialog;
import cz.auderis.audatty.app.gui.connection.ConnectionGroupChange;
import cz.auderis.audatty.app.gui.connection.ConnectionInventory;
import cz.auderis.audatty.app.gui.connection.ConnectionInventoryDialog;
import cz.auderis.audatty.app.gui.connection.ConnectionTreeCellRenderer;
import cz.auderis.audatty.app.gui.connection.FileInventoryPanel;
import cz.auderis.audatty.app.gui.connection.FileInventorySources;
import cz.auderis.audatty.app.gui.connection.GroupNode;
import cz.auderis.audatty.app.gui.connection.OpenSshAliasTreeModel;
import cz.auderis.audatty.app.gui.connection.SavedConnectionAdmission;
import cz.auderis.audatty.app.gui.connection.ServerNode;
import cz.auderis.audatty.app.gui.connection.SwingSshAuthPrompt;
import cz.auderis.audatty.app.gui.connection.ReviewedSshRouteDialog;
import cz.auderis.audatty.app.gui.connection.ConnectionTagDialog;
import cz.auderis.audatty.app.gui.connection.InventoryViewDialog;
import cz.auderis.audatty.app.gui.connection.TagRelationshipsDialog;
import cz.auderis.audatty.app.gui.config.PreferencesDialog;
import cz.auderis.audatty.app.gui.dialog.SensitiveTextDialog;

import cz.auderis.audatty.app.gui.session.ActiveSessionNode;
import cz.auderis.audatty.app.gui.session.SessionTreePresentation;
import cz.auderis.audatty.app.gui.session.SessionWorkspace;
import cz.auderis.audatty.app.gui.session.InputTargetControl;
import cz.auderis.audatty.app.gui.session.CommandEditorDialog;
import cz.auderis.audatty.app.gui.session.SessionSearchDialog;
import cz.auderis.audatty.app.gui.session.SwingSessionLifecycleDelegate;
import cz.auderis.audatty.app.gui.sftp.SftpAppearances;
import cz.auderis.audatty.app.gui.workspace.WorkspaceArrangementController;

import cz.auderis.audatty.app.gui.session.SessionInspector;
import cz.auderis.audatty.app.gui.session.TimeoutWarningSound;
import cz.auderis.audatty.app.gui.session.TerminalFullScreen;

import cz.auderis.audatty.app.gui.editor.ServerSnippets;
import cz.auderis.audatty.app.gui.editor.ServerSnippetDialog;

import cz.auderis.audatty.app.mcp.AppMcpProfileAuthority;
import cz.auderis.audatty.app.mcp.AppMcpSessionLifecycleService;
import cz.auderis.audatty.app.mcp.AppMcpSessionRegistry;
import cz.auderis.audatty.app.session.SystemSleepCoordinator;
import cz.auderis.audatty.app.session.TerminalClipboardRequest;
import cz.auderis.audatty.app.session.ExecutionContext;
import cz.auderis.audatty.app.session.ShellTimeout;
import cz.auderis.audatty.app.session.TerminalSessionCoordinator;
import cz.auderis.audatty.app.sftp.SftpInitialDirectory;
import cz.auderis.audatty.app.sftp.SftpTransferActivity;
import cz.auderis.audatty.app.diagnostics.UserDiagnostic;
import cz.auderis.audatty.app.workspace.WorkspaceArrangement;
import cz.auderis.audatty.app.workspace.WorkspaceProfile;
import cz.auderis.audatty.app.workspace.WorkspaceProfiles;
import cz.auderis.audatty.app.workspace.WorkspaceProfileMigration;
import cz.auderis.audatty.app.workspace.WorkspaceLayout;
import cz.auderis.audatty.app.launch.LaunchIntent;
import cz.auderis.audatty.app.workspace.AnonymousWorkspaceLayouts;
import cz.auderis.audatty.app.workspace.DialogPlacementPreferences;
import cz.auderis.audatty.app.gui.workspace.WorkspaceLayoutDialog;
import cz.auderis.audatty.app.gui.workspace.WorkspaceProfileManagerDialog;
import cz.auderis.audatty.app.launch.ConnectionOpenIntent;
import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;
import cz.auderis.audatty.app.gui.sftp.SftpPaneAppearance;
import cz.auderis.audatty.app.gui.sftp.SftpSessionTarget;
import cz.auderis.audatty.app.gui.sftp.SftpTransferDialog;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.app.gui.dialog.FontChoice;
import cz.auderis.audatty.app.gui.dialog.FixedWidthFonts;
import cz.auderis.audatty.app.gui.dialog.TerminalFindDialog;

import com.google.inject.Inject;
import com.google.inject.Provider;
import cz.auderis.audatty.app.config.ConfigurationPanelAssembler;
import cz.auderis.audatty.app.config.ConfigurationEditorPanel;
import cz.auderis.audatty.app.config.ConfigurationTarget;
import cz.auderis.audatty.app.gui.config.ConfigurationDraft;
import cz.auderis.audatty.app.gui.config.GroupConfigurationModel;
import cz.auderis.audatty.app.gui.config.MainWindowConfigurationController;
import cz.auderis.audatty.app.gui.config.MainWindowConfigurationPanelFactory;
import cz.auderis.audatty.app.gui.config.ServerConfigurationModel;
import cz.auderis.audatty.app.gui.config.TemporaryConnectionPanel;
import cz.auderis.audatty.app.gui.connection.ConnectionManagerModel;
import cz.auderis.audatty.app.gui.connection.ConnectionNodeKey;
import cz.auderis.audatty.app.gui.connection.ConnectionTreeActions;
import cz.auderis.audatty.app.gui.presentation.SessionOverviewWindow;
import cz.auderis.audatty.app.gui.diagnostics.LiveCommunicationDialog;
import cz.auderis.audatty.app.diagnostics.RawCommunicationCaptureBuffer;
import cz.auderis.audatty.app.gui.shell.ApplicationOverviewPanel;
import cz.auderis.audatty.app.gui.shell.ConnectionManagerPanel;
import cz.auderis.audatty.app.gui.shell.PresentationKeystrokeControls;
import cz.auderis.audatty.app.gui.shell.MainMenuFactory;
import cz.auderis.audatty.app.gui.shell.MainWindowActionSet;
import cz.auderis.audatty.app.gui.shell.MainWindowKeyBindings;
import cz.auderis.audatty.app.gui.shell.MainWindowShellPanel;
import cz.auderis.audatty.app.gui.shell.SessionTerminalView;
import cz.auderis.audatty.app.gui.WorkspaceIcon;
import cz.auderis.audatty.app.gui.shell.StatusBarPanel;
import cz.auderis.audatty.app.gui.shell.WorkspacePanel;
import cz.auderis.audatty.app.gui.shell.DetachedSessionWindow;
import cz.auderis.audatty.app.gui.shell.WindowPlacementSupport;
import cz.auderis.audatty.app.gui.shell.DisplaySetup;
import cz.auderis.audatty.app.gui.shell.DisplaySetupMonitor;
import cz.auderis.audatty.app.logging.AudattyLogging;
import cz.auderis.audatty.app.policy.TerminalFeaturePolicyService;
import cz.auderis.audatty.app.semantic.SessionCurrentDirectory;
import cz.auderis.audatty.app.semantic.SessionFeaturePolicyState;
import cz.auderis.audatty.app.semantic.SessionIdentity;
import cz.auderis.audatty.mcp.api.McpAccessControl;
import cz.auderis.audatty.mcp.api.McpRuntime;
import cz.auderis.audatty.mcp.api.McpRuntimeStatus;
import cz.auderis.audatty.settings.AntiIdleSettings;
import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.settings.ApplicationSettingsStore;
import cz.auderis.audatty.settings.ConfigurationSourceType;
import cz.auderis.audatty.settings.ConfigurationSourceSettings;
import cz.auderis.audatty.settings.ConnectionGroup;
import cz.auderis.audatty.settings.ConfigurationTree;
import cz.auderis.audatty.settings.GroupEdits;
import cz.auderis.audatty.settings.GroupIdentity;
import cz.auderis.audatty.settings.InventoryFacet;
import cz.auderis.audatty.settings.InventoryFacets;
import cz.auderis.audatty.settings.ViewOrganization;
import cz.auderis.audatty.settings.OrganizationSettings;
import cz.auderis.audatty.settings.TagReference;
import cz.auderis.audatty.settings.CursorStyle;
import cz.auderis.audatty.settings.EffectiveConnectionSettings;
import cz.auderis.audatty.settings.EffectiveConnectionExplanation;
import cz.auderis.audatty.settings.EffectiveConnectionExplainer;
import cz.auderis.audatty.settings.FontRenderingMode;
import cz.auderis.audatty.settings.InheritableAuthenticationSettings;
import cz.auderis.audatty.settings.InheritableTerminalPreferences;
import cz.auderis.audatty.settings.ScopedInputSequences;
import cz.auderis.audatty.settings.McpAccessPreset;
import cz.auderis.audatty.settings.PastePolicy;
import cz.auderis.audatty.settings.PortForwardingKind;
import cz.auderis.audatty.settings.PortForwardingRule;
import cz.auderis.audatty.settings.SavedServerAuthentication;
import cz.auderis.audatty.settings.SavedServerProfile;
import cz.auderis.audatty.settings.SshConfigHost;
import cz.auderis.audatty.settings.SshConfigVirtualSource;
import cz.auderis.audatty.settings.SshKeepaliveSettings;
import cz.auderis.audatty.settings.TerminalPreferences;
import cz.auderis.audatty.settings.TerminalThemeName;
import cz.auderis.audatty.settings.UiLayoutSettings;
import cz.auderis.audatty.settings.WindowPlacement;
import cz.auderis.audatty.settings.SettingsJsonMapper;
import cz.auderis.audatty.settings.VirtualServerOverlay;
import cz.auderis.audatty.ssh.ApacheMinaSshConnectionSetup;
import cz.auderis.audatty.ssh.SshAntiIdlePolicy;
import cz.auderis.audatty.ssh.SshAuthentication;
import cz.auderis.audatty.ssh.SshClientFactory;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import cz.auderis.audatty.ssh.SshKeyEnrollmentService;
import cz.auderis.audatty.ssh.SshKeepalivePolicy;
import cz.auderis.audatty.ssh.SshPortForwardingKind;
import cz.auderis.audatty.ssh.SshShellSessionConnector;
import cz.auderis.audatty.ssh.SshTerminalIdentity;
import cz.auderis.audatty.ssh.hostkey.HostKeyPolicy;
import cz.auderis.audatty.ssh.SftpTransferService;
import cz.auderis.audatty.ssh.SftpEndpoint;
import cz.auderis.audatty.terminal.core.TerminalScreen;
import cz.auderis.audatty.terminal.core.TerminalSize;
import cz.auderis.audatty.terminal.core.TerminalParserPlugin;
import cz.auderis.audatty.terminal.core.TerminalParserPluginRegistry;
import cz.auderis.audatty.terminal.core.paste.PasteInspectionAction;
import cz.auderis.audatty.terminal.swing.TerminalCursorStyle;
import cz.auderis.audatty.terminal.swing.TerminalFontRendering;
import cz.auderis.audatty.terminal.swing.TerminalHyperlinkActivation;
import cz.auderis.audatty.terminal.swing.PresentationKeystrokeMode;
import cz.auderis.audatty.terminal.swing.TerminalPanel;
import cz.auderis.audatty.terminal.swing.TerminalPanelPreferences;
import cz.auderis.audatty.terminal.swing.TerminalPastePolicy;
import cz.auderis.audatty.terminal.swing.TerminalPasteReviewRequest;
import cz.auderis.audatty.terminal.swing.TerminalTheme;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import javax.swing.AbstractAction;
import javax.swing.Action;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JMenuBar;
import javax.swing.JMenu;
import javax.swing.MenuSelectionManager;
import javax.swing.JOptionPane;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTree;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.WindowConstants;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import java.awt.Color;
import java.awt.Desktop;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.KeyboardFocusManager;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Provides main window factory behavior for desktop application code.
 */

@Slf4j
@RequiredArgsConstructor(onConstructor_ = @Inject)
public final class MainWindowFactory {

    private static final TerminalSize DEFAULT_TERMINAL_SIZE = new TerminalSize(80, 24);

    private final SshShellSessionConnector connector;
    private final SftpTransferService sftpTransferService;
    private final NamedForwarding namedForwarding;
    private final cz.auderis.audatty.ssh.SshForwardingRegistry forwardingRegistry;
    private final cz.auderis.audatty.ssh.probe.SshProbeExecutor probeExecutor;
    private final ApplicationSettingsStore settingsStore;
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

    private Action connectAction;
    private Action openProfileAction;
    private Action editProfileAction;
    private Action removeProfileAction;
    private Action sftpAction;
    private Action detachSessionAction;
    private Action disconnectAction;
    private Action reconnectAction;
    private Action closeSessionAction;
    private Action sessionAttentionAction;
    private Action sessionAttentionSettingsAction;
    private Action desktopSudoSetup;
    private Action desktopSudoReview;
    private Action desktopSudoStop;
    private JDialog tunnelOverview;
    private final cz.auderis.audatty.app.gui.session.SessionAttentionSound sessionAttentionSound =
            new cz.auderis.audatty.app.gui.session.SessionAttentionSound();
    private Action copyAction;
    private Action captureAction;
    private Action commandHistoryAction;
    private Action pasteAction;
    private Action findAction;
    private Action commandEditorAction;
    private Action inputSequencesAction;
    private Action sessionDiagnosticsAction;
    private Action incidentEvidenceAction;
    private Action specialKeyModeAction;
    private Action presentationModeAction;
    private final Map<PresentationKeystrokeMode, Action> presentationModeActions =
            new java.util.EnumMap<>(PresentationKeystrokeMode.class);
    private Action addGroupAction;
    private Action addServerAction;
    private Action duplicateNodeAction;
    private Action moveUpAction;
    private Action moveDownAction;
    private Action deleteNodeAction;
    private Action liveCommunicationAction;
    private MainWindowActionSet actionSet;
    private StatusBarPanel statusBarPanel;
    private WorkspacePanel workspacePanel;
    private SessionWorkspace sessionWorkspace;
    private long nextSessionOrdinal;
    private MainWindowShellPanel shellPanel;
    private SessionOverviewWindow sessionOverview;
    private JFrame mainFrame;
    private WindowPlacementSupport mainWindowPlacement;
    private WorkspaceProfiles workspaceProfiles;
    private WorkspaceProfiles.Document workspaceProfileDocument = new WorkspaceProfiles.Document(1, List.of(), List.of());
    private AnonymousWorkspaceLayouts anonymousLayouts;
    private DialogPlacementPreferences dialogPlacements;
    private final Map<DisplaySetup, WorkspaceArrangement.Shell> anonymousShells = new HashMap<>();
    private WorkspaceArrangement.Shell anonymousFallback;
    private CompletableFuture<Void> anonymousLayoutWrites = CompletableFuture.completedFuture(null);
    private final WorkspaceArrangementController arrangements = new WorkspaceArrangementController(new WorkspaceArrangementController.Effects() {
        @Override public DisplaySetup sample() { return displaySampler.get(); }
        @Override public WorkspaceArrangement capture() { return captureWorkspaceArrangement(); }
        @Override public void apply(WorkspaceArrangement arrangement, boolean showMain, boolean selectMain) {
            terminalFullScreen.exit(false);
            applyWorkspaceShell(mainFrame, arrangement.shell());
        }
        @Override public void captureDialogs(DisplaySetup setup, boolean immediate) { dialogPlacements.captureStable(setup, immediate); }
        @Override public void changeDialogs(DisplaySetup setup) { dialogPlacements.changeSetup(setup); }
        @Override public void recoverDialogs() { dialogPlacements.recoverStableSetup(); }
        @Override public void saveAnonymous(DisplaySetup setup, WorkspaceArrangement.Shell shell) { saveAnonymousLayout(setup, shell); }
        @Override public WorkspaceArrangement.Shell anonymousShell(DisplaySetup setup, WorkspaceArrangement.Shell fallback) {
            return anonymousShells.getOrDefault(setup, fallback == null ? anonymousFallback : fallback);
        }
        @Override public boolean acceptsSaves() { return shutdown.acceptsSessions(); }
        @Override public boolean resetWindows() { return recoverWindowPositions(); }
        @Override public DisplaySetup stableSetupForCapture() {
            return mainFrame.isShowing() && displaySetupMonitor.settled() ? displaySetupMonitor.stableSetup().orElse(null) : null;
        }
        @Override public Map<UUID, ActiveSessionNode> liveSlots() { return liveWorkspaceSlots(); }
        @Override public List<ActiveSessionNode> sessions() { return List.copyOf(sessionWorkspace.sessions()); }
        @Override public boolean live(ActiveSessionNode session) { return sessionWorkspace.contains(session) && !session.isRetiring(); }
        @Override public DetachedSessionWindow detached(ActiveSessionNode session) { return sessionWorkspace.detachedWindow(session).orElse(null); }
        @Override public boolean canDock(ActiveSessionNode session, DetachedSessionWindow window) { return canDockWorkspaceSession(session, window); }
        @Override public void recover(DetachedSessionWindow window) { WindowPlacementSupport.recover(window); }
        @Override public void restore(DetachedSessionWindow window, WindowPlacement placement) { window.restore(placement); }
        @Override public void detach(ActiveSessionNode session, WindowPlacement placement) { detachSession(session, placement, false); }
        @Override public void park(ActiveSessionNode session, DetachedSessionWindow window) { sessionWorkspace.park(session, window); }
        @Override public boolean canShowMain() { return currentEditor() == null; }
        @Override public void showMain(ActiveSessionNode session, boolean select) {
            if (select) activateSession(session, false); else sessionWorkspace.mount(session, false);
        }
        @Override public void refresh() { refreshActionState(); }
    });
    private Map<UUID, ActiveSessionNode> workspaceSlots = Map.of();
    private DisplaySetupMonitor displaySetupMonitor;
    private java.util.function.Supplier<DisplaySetup> displaySampler;
    private WindowPlacement overviewPlacement;
    private Component focusBeforeOverview;
    private ActiveSessionNode sessionBeforeOverview;
    private UiLayoutSettings.ChromeVisibility chromeBeforeCompact;
    private Action managerVisibilityAction;
    private Action detailedStatusVisibilityAction;
    private Action sessionToolbarVisibilityAction;
    private Action serverSnippetsAction;
    private Action holdShellAction;
    private boolean displayAsleep;
    private Action compactModeAction;
    private Action terminalFullScreenAction;
    private final TerminalFullScreen terminalFullScreen = new TerminalFullScreen(this::reportTerminalFullScreenFailure);
    private Action settingsAction;
    private Action overviewAction;
    private Action findProfilesAction;
    private PresentationKeystrokeControls presentationKeystrokeControls;
    JTree connectionTree;
    DefaultTreeModel treeModel;
    private OpenSshAliasTreeModel aliasTreeModel;
    private OrganizationSettings indexedOrganization;
    private OrganizationSettings.MembershipIndex tagMembership;
    static final String FILE_INVENTORY_ID = "file-inventory";
    private FileInventorySources fileSources;
    private DefaultMutableTreeNode fileInventoryNode;
    private ConnectionManagerModel connectionManagerModel;
    private DefaultMutableTreeNode rootTreeNode;
    private DefaultMutableTreeNode internalRootTreeNode;
    private volatile ApplicationSettings settings;
    private SensitiveTextVault sensitiveTextVault;
    private CompletableFuture<Void> connectionSettingsWrite;
    private boolean connectionSettingsRecoveryFailed;
    private CommandEditorDialog commandEditorDialog;
    private InputSequenceDialog inputSequenceDialog;
    private TerminalFindDialog terminalFindDialog;
    private ActiveSessionNode searchSession;
    private ActiveSessionNode presentingSession;
    private final Set<SftpTransferDialog> sftpDialogs = new HashSet<>();
    private final HumanProbeDialog.History probeHistory = new HumanProbeDialog.History();
    private final Set<ServerNode> pendingProfileRemovals = new HashSet<>();
    private DefaultMutableTreeNode closingSessionGroup;
    private boolean checkingEditorNavigation;
    private ApplicationShutdown shutdown;
    private CompletableFuture<Void> tokenStart = CompletableFuture.completedFuture(null);

    /**
     * Creates the create result.
     */
    public JFrame create() {
        return create(() -> DisplaySetup.current().orElse(null));
    }

    JFrame create(java.util.function.Supplier<DisplaySetup> sampler) {
        displaySampler = java.util.Objects.requireNonNull(sampler);
        log.trace("Creating main application window");
        JFrame frame = new JFrame("Audatty");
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
        settings = loadSettings(frame);
        initializeWorkspaceStores(frame);
        shutdown = new ApplicationShutdown(
                () -> sessionWorkspace.sessions().stream().anyMatch(session -> session.coordinator().hasPendingCleanup() || session.pendingConnection())
                        || sessionWorkspace.hasPendingRetirements()
                        || namedForwarding.hasActiveTunnels()
                        || sftpDialogs.stream().anyMatch(SftpTransferDialog::hasPendingWork)
                        || sftpTransferService.hasActiveOperations(),
                () -> confirmApplicationExit(frame),
                () -> beginShutdown(frame),
                SwingUtilities::invokeLater,
                this::startShutdownTimer,
                frame::dispose,
                () -> statusBarPanel.setShutdownStatus("Closing Audatty…", null),
                message -> statusBarPanel.setShutdownStatus(message, shutdown::request),
                message -> statusBarPanel.setShutdownStatus(message, null));
        frame.setJMenuBar(menuBar(frame));
        frame.setContentPane(contentPane(frame));
        mcpSessionLifecycleService.install(sessionLifecycleDelegate(frame));
        applyChrome(frame, settings.uiLayoutSettings().chromeVisibility());
        var timeoutWarningSound = new TimeoutWarningSound(ApplicationPaths.audattyHome());
        var shellTimeoutTimer = new Timer(250, event -> refreshShellTimeouts(timeoutWarningSound));
        shellTimeoutTimer.start();
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent event) {
                requestExit();
            }
            @Override public void windowClosed(WindowEvent event) {
                shellTimeoutTimer.stop();
                if (displaySetupMonitor != null) displaySetupMonitor.stop();
                sensitiveTextVault.lock();
            }
        });
        VaultScreenLock.install(frame, sensitiveTextVault);
        DisplaySleepMonitor.install(frame, asleep -> displayAsleep = asleep);
        SystemSleepCoordinator.install(frame, () -> settings.systemPreferences().wakePolicy(),
                () -> sessionWorkspace.sessions().stream().map(session -> session.coordinator()).toList(),
                shutdown::acceptsSessions, sensitiveTextVault::lock);
        frame.setLocationByPlatform(true);
        frame.pack();
        final UiLayoutSettings layoutSettings = settings.uiLayoutSettings();
        mainWindowPlacement = new WindowPlacementSupport(frame);
        mainWindowPlacement.restore(layoutSettings.mainWindowPlacement(),
                new Dimension(layoutSettings.mainWindowWidth(), layoutSettings.mainWindowHeight()));
        var initialSetup = displaySampler.get();
        var initialArrangement = anonymousShells.getOrDefault(initialSetup, anonymousFallback);
        if (initialArrangement != null) applyWorkspaceShell(frame, initialArrangement);
        displaySetupMonitor = new DisplaySetupMonitor(initialSetup, this::switchDisplaySetup, this::restoreStableDisplaySetup, displaySampler);
        displaySetupMonitor.start(() -> captureStableWorkspace(false));
        installWindowRecoveryShortcut(frame);
        log.info("Main application window created");
        return frame;
    }

    private void requestExit() {
        if (canLeaveEditor() && (inputSequenceDialog == null || inputSequenceDialog.canClose())) shutdown.request();
    }

    private boolean confirmApplicationExit(JFrame frame) {
        Object[] choices = { "Exit Audatty", "Keep Open" };
        return ResizableOptionPane.showOptionDialog(frame,
                "Audatty has open or closing sessions, tunnels, or SFTP operations. Close them and exit?",
                "Exit Audatty", JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE,
                null, choices, choices[1]) == 0;
    }

    private Runnable startShutdownTimer(Runnable onTimeout) {
        Timer timer = new Timer(15_000, _ -> onTimeout.run());
        timer.setRepeats(false);
        timer.start();
        return timer::stop;
    }

    private CompletionStage<Void> beginShutdown(JFrame frame) {
        terminalFullScreen.exit(false);
        sensitiveTextVault.lock();
        if (connectionSettingsWrite != null) {
            return connectionSettingsWrite.thenComposeAsync(ignored -> beginShutdown(frame), SwingUtilities::invokeLater);
        }
        mcpSessionLifecycleService.install(null);
        captureStableWorkspace(true);
        displaySetupMonitor.stop();
        var dialogCleanup = CompletableFuture.allOf(List.copyOf(sftpDialogs).stream()
                .map(SftpTransferDialog::closeAsync).map(CompletionStage::toCompletableFuture)
                .toArray(CompletableFuture<?>[]::new));
        CompletionStage<Void> sftpClosed = sftpTransferService.closeAsync();
        ApplicationSettings finalSettings = connectionSettingsRecoveryFailed ? null
                : settings.withUiLayoutSettings(uiLayoutSettingsForPersistence(frame));
        for (ActiveSessionNode session : List.copyOf(sessionWorkspace.sessions())) {
            retireSession(session);
        }
        for (Window dialog : frame.getOwnedWindows()) {
            dialog.dispose();
        }
        CompletableFuture<Void> cleanup = sessionWorkspace.retirementCompletion();
        CompletableFuture<Void> shutdownComplete = new CompletableFuture<>();
        CompletableFuture<Void> layoutSaved = new CompletableFuture<>();
        Thread.ofVirtual().name("audatty-save-layout").start(() -> {
            try {
                if (finalSettings != null) {
                    persistMainWindowLayout(finalSettings);
                }
                layoutSaved.complete(null);
            } catch (RuntimeException failure) {
                layoutSaved.completeExceptionally(failure);
            }
        });
        CompletableFuture.allOf(cleanup, layoutSaved, anonymousLayoutWrites, dialogPlacements.writes(), dialogCleanup,
                sftpClosed.toCompletableFuture(), tokenStart,
                namedForwarding.shutdown().toCompletableFuture()).whenComplete((_, failure) ->
                Thread.ofVirtual().name("audatty-shutdown").start(() -> stopRuntime(failure, shutdownComplete)));
        refreshActionState();
        return shutdownComplete;
    }

    private void stopRuntime(Throwable failure, CompletableFuture<Void> shutdownComplete) {
        try {
            mcpRuntime.stop();
            if (failure == null) {
                shutdownComplete.complete(null);
            } else {
                shutdownComplete.completeExceptionally(failure);
            }
        } catch (RuntimeException error) {
            log.warn("MCP runtime stop failed type={}", error.getClass().getSimpleName());
            shutdownComplete.completeExceptionally(error);
        }
    }

    boolean acceptsSessionRequests() {
        return shutdown.acceptsSessions();
    }

    SwingSessionLifecycleDelegate sessionLifecycleDelegate(JFrame frame) {
        return new SwingSessionLifecycleDelegate(sessionWorkspace, this::acceptsSessionRequests,
                (profileId, permitted) -> {
                    var candidates = java.util.Collections.list(rootTreeNode.depthFirstEnumeration()).stream()
                            .map(DefaultMutableTreeNode.class::cast)
                            .map(DefaultMutableTreeNode::getUserObject)
                            .filter(ServerNode.class::isInstance).map(ServerNode.class::cast)
                            .filter(server -> isMcpProfile(server) && server.profile().id().equals(profileId))
                            .limit(2).toList();
                    if (candidates.size() == 1) {
                        resolveSavedConnection(frame, new ConnectionOpenIntent(connectionNodeKey(candidates.getFirst())), false, permitted)
                                .ifPresent(target -> openAdmittedSession(frame, target, false));
                    }
                },
                this::reconnectSession, this::refreshActionState);
    }

    /**
     * Coordinates the content pane helper behavior for the surrounding workflow.
     */
    private JComponent contentPane(JFrame frame) {
        statusBarPanel = statusBarPanelProvider.get();
        statusBarPanel.setMcpStatusText(mcpStatusText());
        workspacePanel = workspacePanelProvider.get();
        sessionWorkspace = new SessionWorkspace(workspacePanel, new SessionWorkspace.RetirementEffects() {
            @Override public void withdraw(ActiveSessionNode session) {
                mcpSessionRegistry.remove(session.id());
            }
            @Override public void beforeRetirement(ActiveSessionNode session) {
                terminalFullScreen.exitFor(session.terminalPanel());
            }
            @Override public CompletionStage<Void> close(ActiveSessionNode session) {
                return session.coordinator().closeAsync();
            }
            @Override public void retirementStarted(ActiveSessionNode session) {
                sessionRetirementStarted(session);
            }
            @Override public void retirementCompleted(ActiveSessionNode session, Throwable failure) {
                sessionRetirementCompleted(session, failure);
            }
        }, new SessionWorkspace.WindowEffects() {
            @Override public boolean acceptsSessions() { return shutdown.acceptsSessions(); }
            @Override public boolean canActivateDocked(boolean focus) {
                var editor = currentEditor();
                return editor == null || !editor.isDirty() || (focus && canLeaveEditor());
            }
            @Override public boolean canLeaveEditor() { return MainWindowFactory.this.canLeaveEditor(); }
            @Override public boolean hasRow(ActiveSessionNode session) { return findNode(session) != null; }
            @Override public void prepareMount(ActiveSessionNode session, boolean focus) { prepareDockedSession(session, focus); }
            @Override public void mounted(ActiveSessionNode session) { updateStatus(session); }
            @Override public void reveal(ActiveSessionNode session) { revealSessionActivation(session); }
            @Override public void publish(ActiveSessionNode session) { publishSessionSelection(session); }
            @Override public void focus(ActiveSessionNode session, Window owner) { focusTerminal(owner == null ? windowFor(session) : owner, session); }
            @Override public void refresh() { refreshActionState(); }
            @Override public void exitFullScreen(ActiveSessionNode session) { terminalFullScreen.exitFor(session.terminalPanel()); }
            @Override public DetachedSessionWindow createWindow(ActiveSessionNode session) { return createDetachedWindow(session); }
            @Override public void showPlaceholder(ActiveSessionNode session) { showDetachedPlaceholder(session); }
            @Override public void validateMain() { mainFrame.validate(); }
            @Override public void moveFailed(ActiveSessionNode session, boolean returning) {
                if (returning) configurationProblem(sessionWorkspace.detachedWindow(session).<Window>map(window -> window).orElse(mainFrame), "Return session", "SESSION_RETURN_FAILED",
                        "The session is still in its own window. Try returning it again.");
                else configurationProblem(mainFrame, "Move session", "SESSION_MOVE_FAILED",
                        "The session is still in its previous location. Try moving it again.");
            }
        });
        rootTreeNode = new DefaultMutableTreeNode(new ApplicationNode(settings.applicationName()));
        internalRootTreeNode = toTree(settings.rootGroup());
        rootTreeNode.add(internalRootTreeNode);
        var openSshSource = addSshConfigVirtualGroup(rootTreeNode);
        publishMcpProfileAuthority();
        aliasTreeModel = new OpenSshAliasTreeModel(rootTreeNode, openSshSource,
                settings.uiLayoutSettings().showFirstOpenSshAliasOnly());
        connectionManagerModel = new ConnectionManagerModel(rootTreeNode, this::connectionNodeKey, aliasTreeModel);
        treeModel = connectionManagerModel.treeModel();
        connectionTree = new JTree(treeModel);
        connectionTree.setRootVisible(true);
        connectionTree.setShowsRootHandles(true);
        connectionTree.setCellRenderer(new ConnectionTreeCellRenderer(this::tagsForTreeNode, this::displayedEnvironment,
                SessionTreePresentation::row));
        javax.swing.ToolTipManager.sharedInstance().registerComponent(connectionTree);
        connectionTree.addTreeSelectionListener(event -> {
            if (checkingEditorNavigation) return;
            if (selectedSession().isPresent() || selectedUserObject().orElse(null) instanceof ActiveSessionNode) {
                refreshActionState();
            } else {
                showSelectedNode(frame);
            }
        });
        ConnectionTreeActions.install(connectionTree, path -> activateTreeRow(frame, path), path -> treeRowMenu(frame, path));
        observeInputFocus(frame);
        installWindowGestures(frame, () -> selectedSession().orElse(null));

        presentationKeystrokeControls = new PresentationKeystrokeControls(presentationModeActions);
        var managerPanel = new ConnectionManagerPanel(connectionTree);
        final UiLayoutSettings layoutSettings = settings.uiLayoutSettings();
        chromeBeforeCompact = layoutSettings.chromeBeforeCompact();
        overviewPlacement = layoutSettings.overviewWindowPlacement();
        shellPanel = new MainWindowShellPanel(managerPanel, workspacePanel, statusBarPanel, layoutSettings,
                managerVisibilityAction, overviewAction, compactModeAction, actionSet, findProfilesAction);
        connectionManagerModel.restoreExpansion(
                connectionTree,
                layoutSettings.rememberConnectionTreeExpansion(),
                layoutSettings.expandedConnectionNodeKeys());
        try {
            connectionManagerModel.findNode(ConnectionNodeKey.parse(layoutSettings.selectedConnectionNodeKey()))
                    .ifPresent(aliasTreeModel::reveal);
        } catch (IllegalArgumentException ignored) {
            // Selection restore falls back to the application root for unknown keys.
        }
        connectionManagerModel.restoreSelection(connectionTree, layoutSettings.selectedConnectionNodeKey());
        if (!(workspacePanel.getComponentCount() > 0 && workspacePanel.getComponent(0) instanceof ApplicationOverviewPanel)) {
            var application = (ApplicationNode) rootTreeNode.getUserObject();
            sessionWorkspace.owner(application);
            sessionWorkspace.showConfiguration(applicationPanel(frame, application));
        }
        fileSources = new FileInventorySources(ApplicationPaths.audattyHome().resolve("inventory-cache"));
        configuredFileInventory().ifPresent(source -> refreshFileInventory(frame, source));
        refreshActionState();
        return shellPanel;
    }

    private void activateTreeRow(JFrame frame, TreePath path) {
        var row = (DefaultMutableTreeNode) path.getLastPathComponent();
        switch (row.getUserObject()) {
            case ActiveSessionNode session -> activateSession(session, true);
            case ServerNode server when !server.isTemporary() -> openSavedConnection(frame, new ConnectionOpenIntent(connectionNodeKey(server)));
            default -> showEditor(frame, row);
        }
    }

    private JPopupMenu treeRowMenu(JFrame frame, TreePath path) {
        var row = (DefaultMutableTreeNode) path.getLastPathComponent();
        var menu = new JPopupMenu();
        var key = connectionNodeKey(row.getUserObject());
        switch (row.getUserObject()) {
            case ActiveSessionNode session when !session.isRetiring() -> {
                menu.add(workspaceAction("Focus Terminal", () -> activateSession(session, true)));
                profileFor(session).map(this::connectionNodeKey).ifPresent(profile ->
                        menu.add(action("Open Another Session", () -> openSavedConnection(frame, new ConnectionOpenIntent(profile)))));
                if (session.coordinator().canReconnect()) {
                    menu.add(action("Reconnect", () -> reconnectSession(session, () -> true)));
                }
                if (session.coordinator().canDisconnect()) {
                    menu.add(action("Disconnect", session.coordinator()::disconnect));
                }
                if (sessionSftpBlocker(session).isEmpty()) {
                    menu.add(action("Open SFTP…", () -> openInspectorSftp(windowFor(session), session, null)));
                }
                menu.addSeparator();
                if (sessionWorkspace.detachedWindow(session).isPresent()) {
                    menu.add(action("Return Session to Main Window", () -> reattachSession(session, true)));
                } else {
                    menu.add(action("Move Session to Separate Window", () -> detachSession(session, null, true)));
                }
                menu.add(action("Close Session…", () -> findSessionById(session.id()).ifPresent(current -> requestCloseSession(windowFor(current), current))));
            }
            case ServerNode server when server.isTemporary() -> {
                menu.add(action("Save as Profile…", () -> saveTemporaryAsProfile(frame, server)));
            }
            case ServerNode server -> {
                if (profileFor(server).isPresent() && !pendingProfileRemovals.contains(server)) {
                    var open = action("Open Session", () -> openSavedConnection(frame, new ConnectionOpenIntent(key)));
                    open.putValue(Action.SMALL_ICON, cz.auderis.audatty.app.gui.WorkspaceIcon.CONNECT);
                    menu.add(open);
                } else if (!inventoryCurrent(server)) {
                    menu.add(action("Refresh Inventory", () -> configuredFileInventory().ifPresent(source -> refreshFileInventory(frame, source))));
                }
                if (uniqueProfileRow(key).isPresent()) menu.add(action(server.inventoryTarget() != null ? "Connection Details" : "Edit Profile…",
                        () -> editSavedConnection(frame, key)));
                if (canCopyVirtualProfile(server) && uniqueProfileRow(key).isPresent()) {
                    menu.add(action("Copy to Local Profile…", () -> copyVirtualProfile(frame, server)));
                }
                if (server.persisted() && uniqueProfileRow(key).isPresent()) menu.add(action("Remove Profile…",
                        () -> uniqueProfileRow(key).ifPresent(current -> removeProfile(frame, current, (ServerNode) current.getUserObject()))));
            }
            case GroupNode group -> {
                if (!treeModel.isLeaf(row)) {
                    boolean expanded = connectionTree.isExpanded(path);
                    menu.add(action(expanded ? "Collapse Group" : "Expand Group", () -> {
                        if (expanded) connectionTree.collapsePath(path);
                        else connectionTree.expandPath(path);
                    }));
                }
                if (!group.persisted() || uniqueGroupNode(groupIdentity(group)) != null) {
                    menu.add(action(group.persisted() ? "Edit Group" : "Source Details", () -> showEditor(frame, row)));
                }
            }
            default -> { }
        }
        return menu;
    }

    private boolean showEditor(JFrame frame, DefaultMutableTreeNode row) {
        if (row.getRoot() != rootTreeNode) return false;
        var editor = currentEditor();
        if (sessionWorkspace.owner() == row.getUserObject() && editor != null) {
            editor.focusCategory();
            return true;
        }
        if (sessionWorkspace.owner() != row.getUserObject() && !canLeaveEditor()) return false;
        revealConnectionNode(row);
        showSelectedNode(frame);
        editor = currentEditor();
        if (editor != null && sessionWorkspace.owner() == row.getUserObject()) editor.focusCategory();
        return true;
    }

    private void editSavedConnection(JFrame frame, ConnectionNodeKey key) {
        var row = uniqueProfileRow(key).orElse(null);
        if (row != null) showEditor(frame, row);
        else configurationProblem(frame, "Edit profile", "PROFILE_REFERENCE_UNAVAILABLE",
                "The profile is unavailable or ambiguous. Choose it again from Connections.");
    }

    private void observeInputFocus(JFrame frame) {
        var focus = KeyboardFocusManager.getCurrentKeyboardFocusManager();
        var menus = MenuSelectionManager.defaultManager();
        java.beans.PropertyChangeListener focusListener = ignored -> refreshKeyboardCue();
        javax.swing.event.ChangeListener menuListener = ignored -> refreshKeyboardCue();
        focus.addPropertyChangeListener("focusOwner", focusListener);
        focus.addPropertyChangeListener("focusedWindow", focusListener);
        menus.addChangeListener(menuListener);
        frame.addWindowListener(new WindowAdapter() {
            @Override public void windowClosed(WindowEvent event) {
                focus.removePropertyChangeListener("focusOwner", focusListener);
                focus.removePropertyChangeListener("focusedWindow", focusListener);
                menus.removeChangeListener(menuListener);
            }
        });
    }

    private void refreshKeyboardCue() {
        if (sessionWorkspace == null) return;
        for (var session : sessionWorkspace.sessions()) {
            if (session.view().isShowing()) updateKeyboardCue(session);
        }
    }

    private void installWindowGestures(JFrame owner, Supplier<ActiveSessionNode> target) {
        TerminalFullScreen.installShortcut(owner, () -> canToggleTerminalFullScreen(owner, target.get()),
                () -> toggleTerminalFullScreen(owner, target.get()));
        WindowKeyGestures.install(owner, () -> {
            var session = target.get();
            return terminalVisibleIn(owner, session) ? session.terminalPanel() : null;
        }, () -> showOmniCommand(owner, target.get()), () -> settings.systemPreferences().gestureIntervalMillis());
    }

    private void toggleTerminalFullScreen(JFrame owner, ActiveSessionNode target) {
        if (canToggleTerminalFullScreen(owner, target)) terminalFullScreen.toggle(owner, target.terminalPanel());
    }

    private boolean canToggleTerminalFullScreen(JFrame owner, ActiveSessionNode target) {
        return shutdown.acceptsSessions() && isLiveSession(target)
                && (terminalFullScreen.isRequested(owner, target.terminalPanel()) || terminalShowingIn(owner, target));
    }

    private void reportTerminalFullScreenFailure(JFrame owner) {
        configurationProblem(owner, "Terminal Full Screen", "TERMINAL_FULL_SCREEN_FAILED",
                "The monitor could not show this terminal full screen. Try again from the terminal window.");
    }

    private Action terminalFullScreenContextAction(ActiveSessionNode session) {
        var owner = sessionWindow(session);
        var label = terminalFullScreen.isRequested(owner, session.terminalPanel()) ? "Exit Full Screen" : "Enter Full Screen";
        var toggle = workspaceAction(label, () -> toggleTerminalFullScreen(owner, session));
        toggle.setEnabled(canToggleTerminalFullScreen(owner, session));
        return toggle;
    }

    private boolean terminalVisibleIn(JFrame owner, ActiveSessionNode session) {
        return isLiveSession(session) && terminalShowingIn(owner, session);
    }

    private boolean isLiveSession(ActiveSessionNode session) {
        return session != null && sessionWorkspace.contains(session) && !session.isRetiring();
    }

    private static boolean terminalShowingIn(JFrame owner, ActiveSessionNode session) {
        return session.terminalPanel().isShowing() && SwingUtilities.getWindowAncestor(session.terminalPanel()) == owner;
    }

    private void showOmniCommand(JFrame owner, ActiveSessionNode target) {
        if (!shutdown.acceptsSessions()) return;
        BooleanSupplier attempt = terminalVisibleIn(owner, target) ? target.coordinator().captureInputTarget() : () -> false;
        boolean bound = attempt.getAsBoolean();
        BooleanSupplier current = () -> bound && sessionWorkspace.contains(target) && !target.isRetiring() && attempt.getAsBoolean();
        String destination = bound ? target.targetLabel() : "";
        var handlers = Map.<Character, Supplier<List<OmniCommandDialog.Item>>>of(
                '.', this::omniSessions, '+', () -> omniSnippets(owner, target, current));
        var dialog = new OmniCommandDialog(owner, handlers,
                () -> bound ? Optional.of(destination) : Optional.empty());
        dialog.setVisible(true);
    }

    private List<OmniCommandDialog.Item> omniSessions() {
        return sessionWorkspace.sessions().stream().filter(session -> !session.isRetiring())
                .sorted(java.util.Comparator.comparingLong(ActiveSessionNode::ordinal))
                .map(session -> {
                    String destination = session.destinationLabel();
                    String title = session.remoteTitle();
                    String detail = "#" + session.ordinal() + " · " + session.stateLabel()
                            + (destination.isBlank() ? "" : " · " + destination)
                            + (title.isBlank() ? "" : " · " + title);
                    return new OmniCommandDialog.Item(session.title(), title + " " + destination, detail, (dialog, _) -> {
                        if (!sessionWorkspace.contains(session) || session.isRetiring()) {
                            dialog.guidance(OperationDiagnostics.report(log, "Switch session", "SESSION_UNAVAILABLE",
                                    "This session is no longer available. Search again to choose an open session."));
                            return;
                        }
                        dialog.dispose();
                        SwingUtilities.invokeLater(() -> {
                            if (session.isRetiring() || !activateSession(session, true)) dialog.restoreFocus();
                        });
                    });
                }).toList();
    }

    private List<OmniCommandDialog.Item> omniSnippets(JFrame owner, ActiveSessionNode target, BooleanSupplier current) {
        if (!current.getAsBoolean()) return List.of();
        return effectiveSequences(target).stream().filter(choice -> choice.entry().sensitive())
                .map(choice -> new OmniCommandDialog.Item(choice.entry().name(), choice.origin(), choice.origin(),
                        (dialog, enter) -> sendOmniSnippet(owner, dialog, target, choice, current, enter))).toList();
    }

    private void sendOmniSnippet(JFrame owner, OmniCommandDialog dialog, ActiveSessionNode target,
                                 InputSequenceDialog.Choice choice, BooleanSupplier current, boolean enter) {
        BooleanSupplier valid = () -> current.getAsBoolean() && choice.remainsIn(effectiveSequences(target));
        var failure = SavedSensitiveSequenceSend.send(dialog, sensitiveTextVault, choice, valid, value -> {
            // The worker reads only the immutable catalog snapshot and the dialog's cancellation flag.
            var catalog = settings.configurationTree();
            var pending = dialog.beginSend();
            return target.coordinator().sendSensitiveText(value, enter, valid,
                    () -> pending.getAsBoolean() && catalog == settings.configurationTree(),
                    written -> SwingUtilities.invokeLater(() -> {
                        if (!written) {
                            var problem = SavedSensitiveSequenceSend.Failure.WRITE_NOT_COMPLETED.report();
                            if (dialog.isShowing()) dialog.sendFailed(problem.guidance());
                            return;
                        }
                        target.disposeCommunicationDialog();
                        if (!dialog.isShowing()) return;
                        dialog.dispose();
                        if (terminalVisibleIn(owner, target)) focusTerminal(owner, target);
                        else dialog.restoreFocus();
                    }));
        });
        if (failure != null) dialog.sendFailed(failure.guidance());
    }

    private void updateKeyboardCue(ActiveSessionNode session) {
        var focus = KeyboardFocusManager.getCurrentKeyboardFocusManager();
        boolean owner = focus.getFocusOwner() == session.terminalPanel()
                && focus.getFocusedWindow() == SwingUtilities.getWindowAncestor(session.terminalPanel())
                && MenuSelectionManager.defaultManager().getSelectedPath().length == 0;
        session.view().setInputState(owner, session.stateLabel(), session.coordinator().captureInputTarget().getAsBoolean());
    }

    private void showSessionOverview(JFrame frame) {
        if (sessionOverview == null) {
            sessionOverview = new SessionOverviewWindow(frame, () -> sessionWorkspace.sessions().stream()
                    .sorted(java.util.Comparator.comparingLong(ActiveSessionNode::ordinal))
                    .map(session -> new SessionOverviewWindow.Entry(session.id(), session.displayLabel(), session.appearance(),
                            session.stateLabel(), session.terminalPanel(), sessionWorkspace.committedSession().orElse(null) == session)).toList(),
                    id -> findSessionById(id).filter(session -> activateSession(session, true)).isPresent(),
                    this::restoreOverviewFocus);
            sessionOverview.setPlacement(overviewPlacement);
        }
        if (!sessionOverview.isShowing()) {
            focusBeforeOverview = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
            sessionBeforeOverview = sessionWorkspace.committedSession().orElse(null);
        }
        sessionOverview.open();
    }

    private void restoreOverviewFocus() {
        var previous = focusBeforeOverview;
        var originalSession = sessionBeforeOverview;
        focusBeforeOverview = null;
        sessionBeforeOverview = null;
        if (previous != null) {
            SwingUtilities.invokeLater(() -> {
                if (!previous.isShowing() || sessionWorkspace.committedSession().orElse(null) != originalSession) return;
                var owner = SwingUtilities.getWindowAncestor(previous);
                if (owner != null && !owner.isFocused()) owner.toFront();
                previous.requestFocusInWindow();
            });
        }
    }

    private void toggleCompactMode(JFrame frame) {
        var previous = chromeBeforeCompact;
        chromeBeforeCompact = previous == null ? shellPanel.chromeVisibility() : null;
        applyChrome(frame, previous == null ? new UiLayoutSettings.ChromeVisibility(false, false, false) : previous);
    }

    private void changeChrome(JFrame frame, java.util.function.UnaryOperator<UiLayoutSettings.ChromeVisibility> edit) {
        var previous = chromeBeforeCompact == null ? shellPanel.chromeVisibility() : chromeBeforeCompact;
        chromeBeforeCompact = null;
        applyChrome(frame, edit.apply(previous));
    }

    private void applyChrome(JFrame frame, UiLayoutSettings.ChromeVisibility visibility) {
        shellPanel.setChromeVisibility(visibility);
        boolean compact = chromeBeforeCompact != null;
        shellPanel.setCompactMode(compact);
        frame.setMinimumSize(compact ? new Dimension(640, 420) : new Dimension(920, 560));
        managerVisibilityAction.putValue(Action.SELECTED_KEY, visibility.manager());
        detailedStatusVisibilityAction.putValue(Action.SELECTED_KEY, visibility.detailedStatus());
        sessionToolbarVisibilityAction.putValue(Action.SELECTED_KEY, visibility.sessionToolbar());
        sessionWorkspace.sessions().forEach(session -> session.view().setToolsVisible(visibility.sessionToolbar()));
        compactModeAction.putValue(Action.SELECTED_KEY, compact);
        refreshConnectionEditingActions();
    }

    private void focusConnectionTree(JFrame frame) {
        if (!shellPanel.chromeVisibility().manager()) {
            changeChrome(frame, prior -> new UiLayoutSettings.ChromeVisibility(true, prior.detailedStatus(), prior.sessionToolbar()));
        }
        frame.setExtendedState(frame.getExtendedState() & ~java.awt.Frame.ICONIFIED);
        if (!frame.isFocused()) frame.toFront();
        connectionTree.requestFocusInWindow();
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

    /**
     * Coordinates the menu bar helper behavior for the surrounding workflow.
     */
    private JMenuBar menuBar(JFrame frame) {
        ensureActions(frame);
        settingsAction = action("Settings…", () -> showPreferencesDialog(frame));
        final Action focusTreeAction = workspaceAction("Focus Connection Tree", () -> focusConnectionTree(frame));
        overviewAction = workspaceAction("Session Overview…", () -> showSessionOverview(frame));
        managerVisibilityAction = workspaceToggle("Connection Manager", () -> changeChrome(frame, prior ->
                new UiLayoutSettings.ChromeVisibility(!shellPanel.chromeVisibility().manager(), prior.detailedStatus(), prior.sessionToolbar())));
        detailedStatusVisibilityAction = workspaceToggle("Detailed Status", () -> changeChrome(frame, prior ->
                new UiLayoutSettings.ChromeVisibility(prior.manager(), !shellPanel.chromeVisibility().detailedStatus(), prior.sessionToolbar())));
        sessionToolbarVisibilityAction = workspaceToggle("Session Toolbar", () -> changeChrome(frame, prior ->
                new UiLayoutSettings.ChromeVisibility(prior.manager(), prior.detailedStatus(), !shellPanel.chromeVisibility().sessionToolbar())));
        compactModeAction = workspaceToggle("Compact Mode", () -> toggleCompactMode(frame));
        terminalFullScreenAction = workspaceAction("Terminal Full Screen",
                () -> toggleTerminalFullScreen(frame, selectedSession().orElse(null)));
        findProfilesAction = action("Find Saved Connections…", () -> showConnectionInventory(frame));
        settingsAction.putValue(Action.SMALL_ICON, cz.auderis.audatty.app.gui.WorkspaceIcon.SETTINGS);
        overviewAction.putValue(Action.SMALL_ICON, cz.auderis.audatty.app.gui.WorkspaceIcon.OVERVIEW);
        managerVisibilityAction.putValue(Action.SMALL_ICON, cz.auderis.audatty.app.gui.WorkspaceIcon.CONNECTIONS);
        compactModeAction.putValue(Action.SMALL_ICON, cz.auderis.audatty.app.gui.WorkspaceIcon.FOCUS);
        findProfilesAction.putValue(Action.SMALL_ICON, cz.auderis.audatty.app.gui.WorkspaceIcon.FIND);
        final Action manageTagsAction = action("Manage Connection Tags…", () -> manageConnectionTags(frame, frame));
        final Action editTagsAction = action("Edit Selected Tags…", () -> editSelectedConnectionTags(frame));
        final Action tagRelationshipsAction = action("Tag Relationships…", () -> manageTagRelationships(frame));
        final Action tagTimeoutAction = action("Copy Shell Timeout to Tagged Profiles…", () -> copyTimeoutToTag(frame));
        final Action renameGroupAction = action("Rename Group…", () -> renameConnectionGroup(frame));
        final Action moveGroupAction = action("Move to Group…", () -> moveConnectionItem(frame));
        final Action removeGroupAction = action("Remove Group…", () -> removeConnectionGroup(frame));
        final Action fileInventoryAction = action("File Inventory…", () -> showFileInventory(frame));
        findProfilesAction.putValue(Action.ACCELERATOR_KEY,
                javax.swing.KeyStroke.getKeyStroke(KeyEvent.VK_P, InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK));
        final Action environmentAction = action("Set Profile Environment…", () -> chooseEnvironment(frame));
        final Action probesAction = action("Connection Probes…", () -> showConnectionProbes(frame));
        final Action canaryProbesAction = action("Canary Probes…", () -> showCanaryProbes(frame));
        final Action tunnelAction = action("Named Tunnels…", () -> showNamedTunnels(frame));
        final Action searchSessionsAction = action("Find Across Sessions…", () -> SessionSearchDialog.show(
                frame, () -> sessionWorkspace.sessions(), session -> activateSession(session, true)));
        final Action saveWorkspaceAction = action("Save Workspace…", () -> saveWorkspace(frame));
        final Action restoreWorkspaceAction = action("Open Workspace…", () -> chooseWorkspace(frame, false));
        final Action manageWorkspaceAction = action("Manage Workspace Profiles…", () -> chooseWorkspace(frame, true));
        final Action saveWorkspaceAsAction = action("Save Workspace As…", () -> saveWorkspaceAs(frame));
        final Action resetPositions = action("Reset Window Positions", this::resetWindowPositions);
        resetPositions.putValue(Action.ACCELERATOR_KEY, javax.swing.KeyStroke.getKeyStroke(KeyEvent.VK_F12,
                InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK));
        final Action diagnosticsAction = action("Application log", () -> showDiagnostics(frame));
        liveCommunicationAction = action("Live communication", () -> showLiveCommunication(frame));
        final Action mcpStatusAction = action("MCP Status", () -> showMcpStatus(frame));
        final Action resetAccessAction = action("Reset AI access", () -> resetMcpAccess(frame));
        final Action aboutAction = action("About Audatty", () -> ResizableOptionPane.showMessageDialog(
                frame, AudattyVersion.displayName(), "About", JOptionPane.INFORMATION_MESSAGE));
        final Action exitAction = action("Exit", this::requestExit);
        MainWindowKeyBindings.installDefaults(frame, actionSet, settingsAction, focusTreeAction, exitAction);
        MainWindowKeyBindings.bindWorkspaceCommand(frame, "session.overview", KeyEvent.VK_O, overviewAction);
        MainWindowKeyBindings.bindWorkspaceCommand(frame, "workspace.compact", KeyEvent.VK_M, compactModeAction);
        var menuBar = mainMenuFactory.create(
                actionSet,
                findProfilesAction,
                manageTagsAction,
                editTagsAction,
                tagRelationshipsAction,
                tagTimeoutAction,
                renameGroupAction,
                moveGroupAction,
                removeGroupAction,
                fileInventoryAction,
                findAction,
                captureAction,
                terminalSelectionMenu(frame),
                commandHistoryAction,
                environmentAction,
                probesAction,
                canaryProbesAction,
                tunnelAction,
                workspaceAction("Omni-command…", () -> showOmniCommand(frame, selectedSession().orElse(null))),
                searchSessionsAction,
                saveWorkspaceAction,
                restoreWorkspaceAction,
                settingsAction,
                focusTreeAction,
                diagnosticsAction,
                liveCommunicationAction,
                incidentEvidenceAction,
                mcpStatusAction,
                resetAccessAction,
                action("Credential Migration", () -> CredentialMigrationDialog.show(frame, settingsStore, shutdown::acceptsSessions)),
                action("SSH Host Pins…", () -> HostPinsDialog.show(frame, knownHosts)),
                aboutAction,
                exitAction,
                workspaceAction("Keyboard Shortcuts…", () -> ResizableOptionPane.showMessageDialog(frame,
                        "Ctrl+Shift+L   Focus the connection tree\nCtrl+Shift+P   Find saved connections\n"
                                + "Ctrl+Shift+O   Session overview\nCtrl+Shift+M   Compact mode\n"
                                + "Ctrl+Shift+F   Find in terminal\nEnter   Open the focused tree row\n"
                                + "Shift+F10   Show actions for the focused row\n"
                                + "Esc, Esc   Focus the visible terminal\nShift, Shift   Omni-command",
                        "Keyboard Shortcuts", JOptionPane.PLAIN_MESSAGE)),
                List.copyOf(presentationModeActions.values()),
                serverSnippetsAction,
                holdShellAction,
                new MainMenuFactory.WorkspaceActions(overviewAction, managerVisibilityAction,
                        detailedStatusVisibilityAction, compactModeAction, manageWorkspaceAction,
                        saveWorkspaceAsAction, sessionToolbarVisibilityAction, terminalFullScreenAction, resetPositions));
        sessionAttentionAction = action("Notify me", () -> selectedSession().ifPresent(this::toggleSessionAttention));
        sessionAttentionSettingsAction = action("Notification Settings…",
                () -> selectedSession().ifPresent(this::editSessionAttention));
        mainMenuFactory.installNotificationActions(menuBar, sessionAttentionAction, sessionAttentionSettingsAction,
                action("Notification Defaults…", () -> editAttentionDefaults(frame)));
        desktopSudoSetup = action("Set Up Desktop Sudo…", () -> selectedSession().ifPresent(this::setUpDesktopSudo));
        desktopSudoReview = action("Review Sudo Request…", () -> selectedSession().ifPresent(this::reviewDesktopSudo));
        desktopSudoStop = action("Stop Desktop Sudo", () -> selectedSession().ifPresent(session -> {
            session.coordinator().desktopSudo().ifPresent(cz.auderis.audatty.app.session.SessionSudoApproval::close);
            refreshSudoAttention(session);
        }));
        mainMenuFactory.installDesktopSudoActions(menuBar, desktopSudoSetup, desktopSudoReview, desktopSudoStop);
        mainMenuFactory.installTunnelOverview(menuBar, action("Tunnel Overview…", () -> showTunnelOverview(frame)));
        refreshAttentionActions();
        return menuBar;
    }

    private void showTunnelOverview(JFrame owner) {
        if (tunnelOverview != null && tunnelOverview.isDisplayable()) {
            tunnelOverview.toFront();
            return;
        }
        tunnelOverview = cz.auderis.audatty.app.gui.diagnostics.TunnelOverviewDialog.show(owner,
                new cz.auderis.audatty.app.gui.diagnostics.TunnelOverviewDialog.Actions(
                forwardingRegistry::snapshot, forwardingRegistry::setEnabled,
                row -> tunnelSession(row).isPresent(), row -> {
                    boolean live = forwardingRegistry.snapshot().stream().anyMatch(current -> current.id().equals(row.id()));
                    return live && tunnelSession(row).filter(session -> activateSession(session, true)).isPresent();
                }));
    }

    private Optional<ActiveSessionNode> tunnelSession(cz.auderis.audatty.ssh.SshForwardingRegistry.Snapshot row) {
        return sessionWorkspace.sessions().stream().filter(session -> !session.isRetiring())
                .filter(session -> session.coordinator().executionContext().binding()
                        .filter(binding -> binding.attemptId().equals(row.ownerAttempt())).isPresent()).findFirst();
    }

    /**
     * Ensures the actions exist before it is used.
     */
    private void ensureActions(JFrame frame) {
        if (connectAction != null) {
            return;
        }
        connectAction = action("New Connection…", () -> showConnectFlow(frame));
        openProfileAction = action("Open Session", () -> selectedUserObject().filter(ServerNode.class::isInstance)
                .map(this::connectionNodeKey).ifPresent(key -> openSavedConnection(frame, new ConnectionOpenIntent(key))));
        editProfileAction = action("Edit Profile…", () -> selectedUserObject().filter(ServerNode.class::isInstance)
                .map(this::connectionNodeKey).ifPresent(key -> editSavedConnection(frame, key)));
        removeProfileAction = action("Remove Profile…", () -> selectedTreeNode().ifPresent(row -> {
            if (row.getUserObject() instanceof ServerNode server && server.persisted()) removeProfile(frame, row, server);
        }));
        sftpAction = action("Open SFTP…", () -> selectedSession().ifPresent(session -> openInspectorSftp(frame, session, null)));
        connectAction.putValue(Action.SMALL_ICON, cz.auderis.audatty.app.gui.WorkspaceIcon.NEW_CONNECTION);
        openProfileAction.putValue(Action.SMALL_ICON, cz.auderis.audatty.app.gui.WorkspaceIcon.CONNECT);
        sftpAction.putValue(Action.SMALL_ICON, cz.auderis.audatty.app.gui.WorkspaceIcon.FILES);
        detachSessionAction = workspaceAction("Move Session to Separate Window",
                () -> selectedSession().ifPresent(session -> detachSession(session, null, true)));
        disconnectAction = action("Disconnect Selected Session", this::disconnectSelectedSession);
        reconnectAction = action("Reconnect Selected Session", this::reconnectSelectedSession);
        closeSessionAction = action("Close Selected Session", () -> closeSelectedSession(frame));
        copyAction = action("Copy", () -> selectedSession().ifPresent(session -> session.terminalPanel().copyVisibleTextToClipboard()));
        captureAction = action("Capture Terminal…", () -> selectedSession().ifPresent(this::showTerminalCapture));
        commandHistoryAction = action("Command History…", () -> selectedSession().ifPresent(session ->
                CommandNavigationDialog.show(frame, session, settings.systemPreferences().commandHistory(),
                        fixedWidthFont(), mcpSessionRegistry)));
        pasteAction = action("Paste", () -> selectedSession().ifPresent(session -> session.terminalPanel().pasteClipboardText()));
        findAction = new AbstractAction("Find in Terminal") {
            @Override
            public void actionPerformed(ActionEvent event) {
                selectedSession().ifPresent(session -> showTerminalFindDialog(frame, session));
            }
        };
        findAction.putValue(Action.ACCELERATOR_KEY,
                javax.swing.KeyStroke.getKeyStroke(KeyEvent.VK_F, InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK));
        commandEditorAction = action("Command Editor", () -> showCommandEditor(frame));
        inputSequencesAction = action("Input Sequences", () -> showInputSequences(frame));
        serverSnippetsAction = action("Target Server Snippets…",
                () -> selectedSession().ifPresent(session -> showServerSnippet(frame, session, ServerSnippets.Task.SHELL_INTEGRATION)));
        holdShellAction = action("Hold Shell", () -> selectedSession().ifPresent(session -> session.coordinator().holdShell()));
        sessionDiagnosticsAction = action("Session Inspector", () -> showSessionDiagnostics(frame));
        incidentEvidenceAction = action("Export Incident Evidence…", () -> showIncidentEvidence(frame));
        presentationModeAction = action("Presentation Mode", this::togglePresentationMode);
        for (var mode : PresentationKeystrokeMode.values()) {
            String caption = switch (mode) {
                case NONE -> "Hide keystrokes";
                case SPECIAL_ONLY -> "Show special keystrokes";
                case SPECIAL_AND_FOLLOWING -> "Show special and following keystrokes";
            };
            var choice = workspaceToggle(caption, () -> setPresentationKeystrokeMode(mode));
            choice.setEnabled(false);
            presentationModeActions.put(mode, choice);
        }
        addGroupAction = action("Add Group", () -> addGroup(frame));
        addServerAction = action("Add Server", () -> addServer(frame));
        duplicateNodeAction = action("Duplicate", () -> duplicateSelectedNode(frame));
        moveUpAction = action("Move Up", () -> moveSelectedNode(frame, -1));
        moveDownAction = action("Move Down", () -> moveSelectedNode(frame, 1));
        deleteNodeAction = action("Delete", () -> deleteSelectedNode(frame));
        specialKeyModeAction = action("Send Special Keys To Server", () -> selectedSession().ifPresent(session -> {
            session.terminalPanel().setSpecialKeysSentToServer(!session.terminalPanel().specialKeysSentToServer());
            specialKeyModeAction.putValue(Action.SELECTED_KEY, session.terminalPanel().specialKeysSentToServer());
            updateStatus(session);
        }));
        actionSet = new MainWindowActionSet(
                connectAction,
                disconnectAction,
                reconnectAction,
                closeSessionAction,
                copyAction,
                pasteAction,
                commandEditorAction,
                inputSequencesAction,
                sessionDiagnosticsAction,
                specialKeyModeAction,
                presentationModeAction,
                addGroupAction,
                addServerAction,
                duplicateNodeAction,
                moveUpAction,
                moveDownAction,
                deleteNodeAction,
                openProfileAction,
                editProfileAction,
                sftpAction,
                removeProfileAction,
                detachSessionAction);
    }

    /**
     * Coordinates the action helper behavior for the surrounding workflow.
     */
    private Action action(String name, Runnable runnable) {
        return action(name, runnable, false);
    }

    private Action workspaceAction(String name, Runnable runnable) {
        return action(name, runnable, true);
    }

    private Action workspaceToggle(String name, Runnable runnable) {
        var toggle = workspaceAction(name, runnable);
        toggle.putValue(Action.SELECTED_KEY, false);
        return toggle;
    }

    private Action action(String name, Runnable runnable, boolean workspaceCommand) {
        AbstractAction action = new AbstractAction(name) {

            /**
             * {@inheritDoc}
             */
            @Override
            public void actionPerformed(java.awt.event.ActionEvent event) {
                if (!workspaceCommand && isAcceleratorEvent(event) && shouldReserveAcceleratorForTerminal()) {
                    return;
                }
                runnable.run();
            }
        };
        return action;
    }

    private boolean isAcceleratorEvent(java.awt.event.ActionEvent event) {
        return event.getModifiers() != 0;
    }

    /**
     * Returns whether should reserve accelerator for terminal is true for the current state.
     */
    private boolean shouldReserveAcceleratorForTerminal() {
        Component focusOwner = KeyboardFocusManager.getCurrentKeyboardFocusManager()
                                                   .getFocusOwner();
        if (focusOwner == null) {
            return false;
        }
        return selectedSession().filter(session -> session.terminalPanel().specialKeysSentToServer())
                                .filter(session -> SwingUtilities.isDescendingFrom(focusOwner, session.terminalPanel()) || focusOwner == session.terminalPanel())
                                .isPresent();
    }

    /**
     * Shows the show command editor UI or diagnostic view.
     */
    private void showCommandEditor(JFrame frame) {
        log.info("Command editor requested");
        var sessionEditor = selectedSession().map(session -> session.commandEditor());
        if (sessionEditor.isPresent()) {
            sessionEditor.get().setFixedWidthFont(fixedWidthFont());
            sessionEditor.get().showDialog();
            return;
        }
        if (commandEditorDialog == null) {
            commandEditorDialog = new CommandEditorDialog(frame, new InputTargetControl(this::selectedSession));
        }
        commandEditorDialog.setFixedWidthFont(fixedWidthFont());
        commandEditorDialog.showDialog();
    }

    private void showSessionCommandEditor(ActiveSessionNode session) {
        if (!sessionWorkspace.contains(session) || !shutdown.acceptsSessions()) return;
        if (session.commandEditor() == null) {
            var target = new InputTargetControl(() -> findSessionById(session.id()));
            session.setCommandEditor(new CommandEditorDialog(mainFrame, target));
            trackSessionDialog(session, session.commandEditor());
        }
        session.commandEditor().setFixedWidthFont(fixedWidthFont());
        session.commandEditor().showDialog();
    }

    /**
     * Shows the show command editor UI or diagnostic view.
     */
    private void showCommandEditor(Window frame, ActiveSessionNode session, BooleanSupplier isCurrent, String text) {
        log.info("Command editor requested with initial text lineCount={} characterCount={}", lineCount(text), text == null ? 0 : text.length());
        if (!isCurrent.getAsBoolean()) {
            return;
        }
        InputTargetControl target = new InputTargetControl(this::selectedSession);
        target.bind(Optional.of(session));
        CommandEditorDialog editor = new CommandEditorDialog(frame, target);
        trackSessionDialog(session, editor);
        editor.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        editor.setFixedWidthFont(fixedWidthFont());
        editor.replaceTextAndShow(text);
    }

    /**
     * Coordinates the review paste helper behavior for the surrounding workflow.
     */
    private Optional<TerminalPasteReviewRequest.Draft> reviewPaste(Window frame, ActiveSessionNode session,
                                                                  TerminalPasteReviewRequest request) {
        BooleanSupplier isCurrent = session.coordinator().captureInputTarget();
        if (!isCurrent.getAsBoolean()) {
            return Optional.empty();
        }
        log.info("Paste inspection review requested findingCount={} characterCount={}", request.inspectionResult()
                                                                                               .findings()
                                                                                               .size(), request.text()
                                                                                                               .length());
        var dialog = new PasteReviewDialog(frame, session.targetLabel(), session.coordinator().executionContext().statusText(),
                request, isCurrent, fixedWidthFont());
        showSessionPrompt(session, dialog);
        if (!isCurrent.getAsBoolean()) {
            return Optional.empty();
        }
        var draft = dialog.result();
        draft.filter(edited -> edited.action() == PasteInspectionAction.OPEN_IN_COMMAND_EDITOR)
                .ifPresent(edited -> showCommandEditor(frame, session, isCurrent, edited.text()));
        log.info("Paste inspection review completed action={}",
                draft.map(TerminalPasteReviewRequest.Draft::action).orElse(PasteInspectionAction.CANCEL));
        return draft;
    }

    /**
     * Shows the show input sequences UI or diagnostic view.
     */
    private void showInputSequences(JFrame frame) {
        showInputSequences(frame, null);
    }

    private void showInputSequences(JFrame frame, ActiveSessionNode detachedTarget) {
        log.info("Input sequences requested");
        if (inputSequenceDialog == null) {
            inputSequenceDialog = new InputSequenceDialog(frame, new InputTargetControl(this::selectedSession),
                    this::effectiveSequences, sensitiveTextVault,
                    (session, choice, current) -> setSequenceValue(frame, session, choice, current));
        }
        inputSequenceDialog.selectFrom(detachedTarget == null ? this::selectedSession
                : () -> sessionWorkspace.contains(detachedTarget) ? Optional.of(detachedTarget) : Optional.empty(), detachedTarget != null);
        inputSequenceDialog.setFixedWidthFont(fixedWidthFont());
        inputSequenceDialog.showDialog();
    }

    private record SequenceLocation(ScopedInputSequences.Scope scope, OverlayAddress overlay, String label,
                                    BooleanSupplier current) {
        List<ScopedInputSequences.Entry> entries(ConfigurationTree tree) {
            return overlay == null ? tree.inputSequenceCatalog().entries(scope)
                    : tree.overlay(overlay.sourceId(), overlay.serverKey()).map(VirtualServerOverlay::sequenceEntries).orElse(List.of());
        }

        ConfigurationTree withEntries(ConfigurationTree tree, List<ScopedInputSequences.Entry> entries) {
            if (overlay == null) return tree.withInputSequenceCatalog(tree.inputSequenceCatalog().with(scope, entries));
            var empty = VirtualServerOverlay.empty(overlay.sourceId(), overlay.serverKey());
            var updated = tree.overlay(overlay.sourceId(), overlay.serverKey()).orElse(empty).withSequenceEntries(entries);
            var overlays = new ArrayList<>(tree.virtualServerOverlays());
            overlays.removeIf(previous -> overlayMatches(previous, overlay.sourceId(), overlay.serverKey()));
            if (!updated.equals(empty)) overlays.add(updated);
            return tree.withVirtualServerOverlays(overlays);
        }
    }

    private static SequenceLocation applicationSequenceLocation() {
        return new SequenceLocation(ScopedInputSequences.Scope.application(), null, "Application", () -> true);
    }

    private SequenceLocation tagSequenceLocation(String id) {
        var tag = settings.configurationTree().organization().tags().stream().filter(item -> item.id().equals(id)).findFirst();
        return new SequenceLocation(ScopedInputSequences.Scope.tag(id), null,
                "Tag · " + tag.map(cz.auderis.audatty.settings.TagDefinition::label).orElse(id),
                () -> settings.configurationTree().organization().tags().stream().anyMatch(item -> item.id().equals(id)));
    }

    private SequenceLocation connectionSequenceLocation(ServerNode server) {
        var key = connectionNodeKey(server);
        var scope = ScopedInputSequences.Scope.connection(new EffectiveConnectionExplanation.ProfileIdentity(key.sourceId(), key.nodeId()));
        var overlay = server.importedHost() == null ? null : new OverlayAddress(key.sourceId(), server.importedHost().pattern());
        return new SequenceLocation(scope, overlay, "Connection · " + server.profile().name(), () -> isEditableVisualProfile(server));
    }

    private Optional<DefaultMutableTreeNode> sequenceProfile(ActiveSessionNode session) {
        return Optional.ofNullable(session.sequenceProfile()).flatMap(this::uniqueProfileRow);
    }

    private List<InputSequenceDialog.Choice> effectiveSequences(ActiveSessionNode session) {
        var tree = settings.configurationTree();
        var organization = tree.organization();
        var row = sequenceProfile(session).orElse(null);
        if (row == null) return tree.inputSequenceCatalog().entries(ScopedInputSequences.Scope.application()).stream()
                .map(entry -> new InputSequenceDialog.Choice(new ScopedInputSequences.Effective(
                        ScopedInputSequences.Scope.application(), entry), "Application")).toList();
        var server = (ServerNode) row.getUserObject();
        var source = session.sequenceProfile().sourceId();
        var identity = new EffectiveConnectionExplanation.ProfileIdentity(source, session.sequenceProfile().nodeId());
        var labels = new HashMap<ScopedInputSequences.Scope, String>();
        labels.put(ScopedInputSequences.Scope.application(), "Application");
        var connection = connectionSequenceLocation(server);
        labels.put(connection.scope(), connection.label());
        var groups = new ArrayList<GroupIdentity>();
        for (var element : row.getPath()) {
            if (((DefaultMutableTreeNode) element).getUserObject() instanceof GroupNode group) {
                var id = new GroupIdentity(source, group.id());
                groups.add(id);
                labels.put(ScopedInputSequences.Scope.group(id), "Group · " + group.name());
            }
        }
        organization.tags().forEach(tag -> labels.put(ScopedInputSequences.Scope.tag(tag.id()), "Tag · " + tag.label()));
        return tree.inputSequenceCatalog().resolve(identity, groups, organization,
                        connection.overlay() == null ? null : connection.entries(tree)).stream()
                .map(value -> new InputSequenceDialog.Choice(value, labels.getOrDefault(value.scope(), value.scope().id())))
                .toList();
    }

    private void setSequenceValue(JFrame frame, ActiveSessionNode session, InputSequenceDialog.Choice choice, BooleanSupplier current) {
        var scope = choice.effective().scope();
        var location = switch (scope.kind()) {
            case APPLICATION -> applicationSequenceLocation();
            case TAG -> tagSequenceLocation(scope.id());
            case CONNECTION -> sequenceProfile(session).map(row -> connectionSequenceLocation((ServerNode) row.getUserObject()))
                    .filter(candidate -> candidate.scope().equals(scope)).orElse(null);
            case GROUP -> {
                var id = new GroupIdentity(scope.source(), scope.id());
                yield new SequenceLocation(scope, null, choice.origin(), () -> uniqueGroupNode(id) != null);
            }
        };
        if (location == null || !location.current().getAsBoolean()) {
            configurationProblem(inputSequenceDialog, "Set sequence value", "INPUT_SEQUENCE_SCOPE_UNAVAILABLE",
                    "The owning configuration is unavailable. Choose a current input sequence.");
            return;
        }
        InputSequenceCatalogEditor.setValue(inputSequenceDialog, sequenceAccess(frame, location, current),
                sensitiveTextVault, choice.entry());
    }

    private InputSequenceCatalogEditor createSequenceEditor(JFrame frame, SequenceLocation location) {
        var catalog = new InputSequenceCatalogEditor(location.label(), sequenceAccess(frame, location, () -> true), sensitiveTextVault);
        catalog.setFixedWidthFont(fixedWidthFont());
        return catalog;
    }

    private InputSequenceCatalogEditor.Access sequenceAccess(JFrame frame, SequenceLocation location, BooleanSupplier reviewed) {
        return sequenceAccess(frame, location, reviewed, () -> {});
    }

    private InputSequenceCatalogEditor.Access sequenceAccess(JFrame frame, SequenceLocation location, BooleanSupplier reviewed,
                                                              Runnable onSaved) {
        return new InputSequenceCatalogEditor.Access() {
            @Override public List<ScopedInputSequences.Entry> entries() {
                return location.entries(settings.configurationTree());
            }

            @Override public boolean references(String vaultId) {
                return sequenceValueStillReferenced(vaultId);
            }

            @Override public long referenceCount(String vaultId) {
                return settings.configurationTree().sequenceReferenceCount(vaultId);
            }

            @Override
            public boolean canSave(Component owner, List<ScopedInputSequences.Entry> baseline) {
                if (!location.current().getAsBoolean() || !reviewed.getAsBoolean() || !entries().equals(baseline)) {
                    configurationProblem(owner, "Save input sequences", "INPUT_SEQUENCE_SCOPE_CHANGED",
                            "This sequence or scope changed. Review the current catalog before saving.");
                    return false;
                }
                return shutdown.acceptsSessions() && connectionSettingsWritable(owner);
            }

            @Override
            public boolean save(Component owner, List<ScopedInputSequences.Entry> baseline, List<ScopedInputSequences.Entry> candidate) {
                if (!canSave(owner, baseline)) return false;
                var base = settings;
                return commitConnectionEdit(frame, owner, base, location.withEntries(base.configurationTree(), candidate), onSaved);
            }
        };
    }

    /**
     * Converts the current state into the toggle presentation mode representation.
     */
    private void togglePresentationMode() {
        if (PresentationWindow.isPresenting()) {
            log.info("Presentation mode toggle requested: stop");
            PresentationWindow.stopPresenting();
            stopPresentationControls();
            return;
        }
        log.info("Presentation mode toggle requested: start");
        selectedSession().ifPresent(session -> {
            stopPresentationControls();
            presentingSession = session;
            PresentationKeystrokeMode initialMode = settings.presentationSettings().showSpecialKeys()
                    ? PresentationKeystrokeMode.SPECIAL_ONLY : PresentationKeystrokeMode.NONE;
            session.terminalPanel().setPresentationKeystrokeMode(initialMode);
            updatePresentationModeActions(initialMode);
            session.view().setPresentationControls(presentationKeystrokeControls);
            PresentationWindow.present(session.displayLabel(), session.presentationTitle(), settings.presentationSettings(),
                    session.terminalPanel(), session.appearance(), () -> {
                if (!PresentationWindow.isPresenting()) stopPresentationControls();
            });
            refreshActionState();
        });
    }

    private void stopPresentationControls() {
        if (presentingSession == null) return;
        presentingSession.view().setPresentationControls(null);
        presentingSession.terminalPanel().setPresentationKeystrokeMode(PresentationKeystrokeMode.NONE);
        presentingSession = null;
        presentationModeAction.putValue(Action.SELECTED_KEY, false);
        updatePresentationModeActions(PresentationKeystrokeMode.NONE);
        log.debug("Presentation controls hidden");
    }

    /**
     * Coordinates the set presentation keystroke mode helper behavior for the surrounding workflow.
     */
    private void setPresentationKeystrokeMode(PresentationKeystrokeMode mode) {
        ActiveSessionNode session = presentingSession;
        if (session == null) {
            return;
        }
        session.terminalPanel().setPresentationKeystrokeMode(mode);
        updatePresentationModeActions(mode);
        log.info("Presentation keystroke mode selected sessionId={} title={} mode={}", session.id(), session.title(), mode);
    }

    private void updatePresentationModeActions(PresentationKeystrokeMode mode) {
        presentationModeActions.forEach((value, action) -> {
            action.putValue(Action.SELECTED_KEY, value == mode);
            action.setEnabled(presentingSession != null);
        });
    }

    /**
     * Shows the show selected node UI or diagnostic view.
     */
    private void showSelectedNode(JFrame frame) {
        if (!shutdown.acceptsSessions() || checkingEditorNavigation) {
            return;
        }
        Object selected = selectedUserObject().orElse(null);
        var editor = currentEditor();
        if (editor != null && editor.isDirty()) {
            if (selected == sessionWorkspace.owner()) return;
            checkingEditorNavigation = true;
            try {
                if (!editor.canLeave()) {
                    var editorNode = findNode(sessionWorkspace.owner());
                    if (editorNode != null) connectionTree.setSelectionPath(new TreePath(editorNode.getPath()));
                    refreshActionState();
                    return;
                }
            } finally {
                checkingEditorNavigation = false;
            }
        }
        if (selected != sessionWorkspace.owner()) terminalFullScreen.exitFrom(frame);
        sessionWorkspace.owner(selected);
        if (terminalFindDialog != null && selected != searchSession) closeFindDialog();
        if (!(selected instanceof ActiveSessionNode)) sessionWorkspace.publishSelection(null);
        if (selected instanceof GroupNode groupNode) {
            log.debug("Connection tree selection changed nodeType=group name={} id={}", groupNode.name(), groupNode.id());
            if (groupNode.sourceType() == ConfigurationSourceType.FILE_INVENTORY) {
                configuredFileInventory().ifPresent(source -> sessionWorkspace.showConfiguration(FileInventoryPanel.overview(
                        fileSources.current(source.id(), Path.of(source.location())),
                        action("Refresh", () -> refreshFileInventory(frame, source)),
                        action("Choose File…", () -> chooseFileInventory(frame)))));
            } else {
                sessionWorkspace.showConfiguration(groupNode.persisted()
                        ? configurationPanelFactory.groupPanel(frame, groupNode, configurationController(groupNode))
                        : configurationPanelFactory.virtualGroupPanel(groupNode, settings.uiLayoutSettings().showFirstOpenSshAliasOnly(),
                                firstOnly -> saveOpenSshAliasView(frame, firstOnly)));
            }
            statusBarPanel.setStatusText("GROUP: " + groupNode.name());
        } else if (selected instanceof ApplicationNode applicationNode) {
            log.debug("Connection tree selection changed nodeType=application name={}", applicationNode.name());
            sessionWorkspace.showConfiguration(applicationPanel(frame, applicationNode));
            statusBarPanel.setStatusText("APPLICATION: " + applicationNode.name());
        } else if (selected instanceof ServerNode serverNode) {
            log.debug("Connection tree selection changed nodeType=server name={} host={} port={}", serverNode.profile().name(), serverNode.profile().host(), serverNode.profile().port());
            if (serverNode.inventoryTarget() != null) {
                sessionWorkspace.showConfiguration(fileInventoryProfilePanel(frame, serverNode));
            } else if (serverNode.isTemporary()) {
                sessionWorkspace.showConfiguration(new TemporaryConnectionPanel(endpoint(serverNode.profile()),
                        action("Save as Profile…", () -> saveTemporaryAsProfile(frame, serverNode))));
            } else {
                sessionWorkspace.showConfiguration(serverNode.persisted()
                        ? configurationPanelFactory.serverPanel(frame, serverNode, configurationController(serverNode))
                        : configurationPanelFactory.virtualServerPanel(frame, serverNode, configurationController(serverNode)));
            }
            statusBarPanel.setStatusText("SERVER: " + serverNode.profile().name());
        } else if (selected instanceof ActiveSessionNode sessionNode) {
            activateSession(sessionNode, true);
        } else {
            sessionWorkspace.clear();
            statusBarPanel.setStatusText("Select a connection");
        }
        refreshActionState();
    }

    boolean activateSession(ActiveSessionNode session, boolean requestKeyboardFocus) {
        return sessionWorkspace.activate(session, requestKeyboardFocus);
    }

    private void prepareDockedSession(ActiveSessionNode session, boolean requestKeyboardFocus) {
        if (sessionWorkspace.owner() != session) terminalFullScreen.exitFrom(mainFrame);
        if (!requestKeyboardFocus && selectedSession().filter(previous -> previous != session && previous.terminalPanel().isFocusOwner()).isPresent()) {
            Component localFocus = connectionTree.isShowing() ? connectionTree : workspacePanel;
            localFocus.requestFocusInWindow();
        }
        if (searchSession != session && searchSession != null && windowFor(searchSession) == mainFrame) closeFindDialog();
    }

    private void revealSessionActivation(ActiveSessionNode session) {
        var node = findNode(session);
        checkingEditorNavigation = true;
        try {
            if (node != null) revealConnectionNode(node);
        } finally {
            checkingEditorNavigation = false;
        }
    }

    private void focusTerminal(Window owner, ActiveSessionNode session) {
        if (owner instanceof JFrame frame) frame.setExtendedState(frame.getExtendedState() & ~java.awt.Frame.ICONIFIED);
        if (!owner.isFocused()) owner.toFront();
        if (!session.terminalPanel().requestFocusInWindow()) {
            SwingUtilities.invokeLater(() -> {
                if (sessionWorkspace.contains(session) && windowFor(session) == owner && session.terminalPanel().isShowing()) {
                    session.terminalPanel().requestFocusInWindow();
                }
            });
        }
    }

    private void publishSessionSelection(ActiveSessionNode session) {
        String sessionId = session == null ? "" : session.id();
        mcpSessionRegistry.select(sessionId);
        recordSelectedSession(sessionId);
    }

    Window windowFor(ActiveSessionNode session) {
        var fullScreen = terminalFullScreen.host(session.terminalPanel());
        return fullScreen != null ? fullScreen : sessionWindow(session);
    }

    private JFrame sessionWindow(ActiveSessionNode session) {
        return sessionWorkspace.detachedWindow(session).map(JFrame.class::cast).orElse(mainFrame);
    }

    boolean detachSession(ActiveSessionNode session, WindowPlacement placement, boolean requestKeyboardFocus) {
        return sessionWorkspace.detach(session, placement, requestKeyboardFocus);
    }

    boolean reattachSession(ActiveSessionNode session, boolean requestKeyboardFocus) {
        return sessionWorkspace.reattach(session, requestKeyboardFocus);
    }

    private DetachedSessionWindow createDetachedWindow(ActiveSessionNode session) {
        var returnToMain = workspaceAction("Return Session to Main Window", () -> reattachSession(session, true));
        var close = workspaceAction("Close Session…", () -> requestCloseSession(windowFor(session), session));
        var window = new DetachedSessionWindow(mainFrame, session.view(), returnToMain, close);
        MainWindowKeyBindings.bindWorkspaceCommand(window, "session.window", KeyEvent.VK_B, returnToMain);
        MainWindowKeyBindings.bindWorkspaceCommand(window, "session.close", KeyEvent.VK_W, close);
        window.setTitle(session.displayLabel());
        addDetachedSessionActions(window, session);
        return window;
    }

    private boolean canMoveSession(ActiveSessionNode session) {
        return sessionWorkspace.canMove(session);
    }

    private boolean canDockWorkspaceSession(ActiveSessionNode session, Window detached) {
        return sessionWorkspace.canDock(session, detached);
    }

    private void showDetachedPlaceholder(ActiveSessionNode session) {
        var panel = new javax.swing.JPanel(new net.miginfocom.swing.MigLayout("insets 12, fillx", "[0,grow,fill]", ""));
        var label = new javax.swing.JLabel(session.locationLabel() + " is in a separate window");
        label.putClientProperty("html.disable", true);
        panel.add(label, "wrap");
        panel.add(new javax.swing.JButton(workspaceAction("Show Session Window", () -> activateSession(session, true))), "left, split 2");
        panel.add(new javax.swing.JButton(workspaceAction("Return Session to Main Window", () -> reattachSession(session, true))), "left");
        sessionWorkspace.showConfiguration(panel);
        statusBarPanel.setStatusText(session.displayLabel() + " · Separate window");
    }

    private void addDetachedSessionActions(DetachedSessionWindow window, ActiveSessionNode session) {
        installWindowGestures(window, () -> session);
        window.addSessionAction(workspaceAction("Terminal Full Screen", () -> toggleTerminalFullScreen(window, session)));
        window.addSessionAction(workspaceAction("Omni-command…", () -> showOmniCommand(window, session)));
        addDetachedShortcut(window, "session.disconnect", KeyEvent.VK_D,
                workspaceAction("Disconnect Session", session.coordinator()::disconnect));
        addDetachedShortcut(window, "session.reconnect", KeyEvent.VK_R,
                workspaceAction("Reconnect Session", () -> reconnectSession(session, () -> true)));
        window.addSessionAction(workspaceAction("Copy", session.terminalPanel()::copyVisibleTextToClipboard));
        window.addSessionAction(workspaceAction("Paste", session.terminalPanel()::pasteClipboardText));
        window.addSessionAction(workspaceAction("Find in Terminal", () -> showTerminalFindDialog(window, session)));
        addDetachedShortcut(window, "session.editor", KeyEvent.VK_E,
                workspaceAction("Command Editor", () -> showSessionCommandEditor(session)));
        addDetachedShortcut(window, "session.inputSequences", KeyEvent.VK_U,
                workspaceAction("Input Sequences", () -> showInputSequences(mainFrame, session)));
        window.addSessionAction(workspaceAction("Target Server Snippets…",
                () -> showServerSnippet(window, session, ServerSnippets.Task.SHELL_INTEGRATION)));
        addDetachedShortcut(window, "session.inspector", KeyEvent.VK_I,
                workspaceAction("Session Inspector", () -> showSessionDiagnostics(window, session)));
        addDetachedShortcut(window, "session.sftp", KeyEvent.VK_S,
                workspaceAction("Open SFTP…", () -> openInspectorSftp(window, session, null)));
        window.addSessionAction(workspaceAction("Command History…",
                () -> CommandNavigationDialog.show(window, session, settings.systemPreferences().commandHistory(),
                        fixedWidthFont(), mcpSessionRegistry)));
        var overview = workspaceAction("Session Overview…", () -> showSessionOverview(mainFrame));
        var focusTree = workspaceAction("Focus Connection Tree", () -> focusConnectionTree(mainFrame));
        MainWindowKeyBindings.bindWorkspaceCommand(window, "session.overview", KeyEvent.VK_O, overview);
        MainWindowKeyBindings.bindWorkspaceCommand(window, "connection.focus-tree", KeyEvent.VK_L, focusTree);
        window.addSessionAction(overview);
        window.addSessionAction(focusTree);
    }

    private static void addDetachedShortcut(DetachedSessionWindow window, String id, int key, Action action) {
        MainWindowKeyBindings.bindWorkspaceCommand(window, id, key, action);
        window.addSessionAction(action);
    }

    private ConfigurationEditorPanel currentEditor() {
        return workspacePanel != null && workspacePanel.getComponentCount() > 0
                && workspacePanel.getComponent(0) instanceof ConfigurationEditorPanel editor ? editor : null;
    }

    private boolean canLeaveEditor() {
        var editor = currentEditor();
        return editor == null || editor.canLeave();
    }

    private void closeFindDialog() {
        if (terminalFindDialog != null) {
            terminalFindDialog.dispose();
            terminalFindDialog = null;
            searchSession = null;
        }
    }

    private void showTerminalFindDialog(JFrame frame, ActiveSessionNode session) {
        if (terminalFindDialog != null && terminalFindDialog.isDisplayable() && searchSession == session) {
            terminalFindDialog.toFront();
            return;
        }
        closeFindDialog();
        searchSession = session;
        terminalFindDialog = new TerminalFindDialog(frame, session.title(), session.terminalPanel());
        terminalFindDialog.setVisible(true);
    }

    private JComponent applicationPanel(JFrame frame, ApplicationNode applicationNode) {
        var panel = new ApplicationOverviewPanel(connectAction, findProfilesAction, settingsAction);
        updateRecentWorkspaces(frame, panel);
        return panel;
    }

    private MainWindowConfigurationController configurationController(Object editorOwner) {
        return new MainWindowConfigurationController() {
            @Override
            public boolean commitDraft(JFrame frame, ConfigurationTarget target, ConfigurationDraft baseline, ConfigurationDraft candidate) {
                return commitConfigurationDraft(frame, editorOwner, target, baseline, candidate);
            }

            @Override
            public ConfigurationEditorPanel.SequenceEditor inputSequences(JFrame frame) {
                if (editorOwner instanceof GroupNode group && isUniqueLocalGroup(group)) {
                    var location = new SequenceLocation(ScopedInputSequences.Scope.group(groupIdentity(group)), null,
                            "Group · " + group.name(), () -> isUniqueLocalGroup(group));
                    return createSequenceEditor(frame, location);
                }
                if (editorOwner instanceof ServerNode server && isEditableVisualProfile(server)) {
                    return createSequenceEditor(frame, connectionSequenceLocation(server));
                }
                return null;
            }

            @Override
            public TerminalPreferences ancestorTerminalPreferences(GroupConfigurationModel group) {
                return MainWindowFactory.this.ancestorTerminalPreferences((GroupNode) group);
            }

            @Override
            public TerminalPreferences ancestorTerminalPreferences(ServerConfigurationModel server) {
                return MainWindowFactory.this.ancestorTerminalPreferences((ServerNode) server);
            }

            @Override
            public EffectiveConnectionSettings ancestorEffectiveSettings(ServerConfigurationModel server) {
                return MainWindowFactory.this.ancestorEffectiveSettings((ServerNode) server);
            }

            @Override
            public EffectiveConnectionExplanation explainEffectiveSettings(ServerConfigurationModel server) {
                return MainWindowFactory.this.explainEffectiveSettings((ServerNode) server);
            }

            @Override
            public boolean canEditTerminalVisual(GroupConfigurationModel group) {
                return isUniqueLocalGroup((GroupNode) group);
            }

            @Override
            public boolean canEditTerminalVisual(ServerConfigurationModel server) {
                return isEditableVisualProfile((ServerNode) server);
            }

            @Override
            public void openSession(JFrame frame, ServerConfigurationModel server) {
                openSavedConnection(frame, new ConnectionOpenIntent(connectionNodeKey(server)));
            }

            @Override
            public void openSftpTransfer(JFrame frame, ServerConfigurationModel server) {
                MainWindowFactory.this.openSftpTransfer(frame, (ServerNode) server);
            }

            @Override
            public void reviewSshRoute(JFrame frame, ServerConfigurationModel selected) {
                if (!canLeaveEditor()) return;
                ServerNode server = (ServerNode) selected;
                var profile = server.profile();
                if (!shutdown.acceptsSessions() || profile.username().isBlank()) {
                    return;
                }
                var effective = effectiveSettings(server);
                if (effective.authentication() != SavedServerAuthentication.PUBLIC_KEY || effective.privateKeyFile().isBlank()) {
                    ResizableOptionPane.showMessageDialog(frame, "Choose a private key for the destination profile first.",
                            "SSH route", JOptionPane.WARNING_MESSAGE);
                    return;
                }
                Path keyFile;
                try {
                    keyFile = Path.of(effective.privateKeyFile());
                } catch (java.nio.file.InvalidPathException invalid) {
                    ResizableOptionPane.showMessageDialog(frame, "The destination private key path is invalid.", "SSH route",
                            JOptionPane.WARNING_MESSAGE);
                    return;
                }
                BooleanSupplier currentProfile = () -> shutdown.acceptsSessions() && findNode(server) != null && server.profile() == profile
                        && effectiveSettings(server).equals(effective);
                var parameters = new SshConnectionParameters(profile.host(), profile.port(), profile.username(),
                        new SshAuthentication.PublicKeyFile(keyFile, SwingSshAuthPrompt.passphrase(frame, currentProfile)),
                        toSshAntiIdlePolicy(profile.antiIdleSettings()), toSshKeepalivePolicy(profile.keepaliveSettings()),
                        toSshPortForwardingRules(profile.portForwardingRules()));
                ReviewedSshRouteDialog.show(frame, parameters, currentProfile)
                        .ifPresent(approved -> MainWindowFactory.this.openSession(frame, server, Optional.of(approved), currentProfile));
            }

            @Override
            public void reviewKeyEnrollment(JFrame frame, ServerConfigurationModel server) {
                var profile = server.profile();
                if (profile.username().isBlank()) {
                    ResizableOptionPane.showMessageDialog(frame, "Set an SSH user on this profile first.", "SSH key enrollment",
                            JOptionPane.WARNING_MESSAGE);
                    return;
                }
                var destination = new SshKeyEnrollmentService.Destination(profile.host(), profile.port(), profile.username());
                var service = new SshKeyEnrollmentService(new ApacheMinaSshConnectionSetup(
                        keyEnrollmentClientFactory, keyEnrollmentHostKeyPolicy));
                new KeyEnrollmentDialog(frame, destination, service).show();
            }
        };
    }

    /**
     * Shows the show connect flow UI or diagnostic view.
     */
    private void showConnectFlow(JFrame frame) {
        if (!canLeaveEditor()) return;
        log.info("Ad-hoc connect flow requested");
        try {
            ApplicationSettings current = settingsStore.load();
            new ConnectDialog().show(frame, current)
                               .ifPresent(parameters -> {
                                   if (!shutdown.acceptsSessions()) {
                                       return;
                                   }
                                   if (!connectionSettingsWritable(frame)) {
                                       return;
                                   }
                                   try {
                                       var latest = settings;
                                       var candidate = new ApplicationSettings(latest.applicationName(), parameters.host(), parameters.port(), parameters.username(), privateKeyFile(parameters), latest.scrollbackSize(), latest.terminalPreferences(), latest.configurationTree()
                                               .withInternalRoot(toConnectionGroup((GroupNode) internalRootTreeNode.getUserObject(), internalRootTreeNode))
                                               .withVirtualServerOverlays(virtualServerOverlays()), latest.mcpSettings(), latest.inputSequences(), latest.presentationSettings(), latest.sensitiveTextEntries())
                                               .withUiLayoutSettings(latest.uiLayoutSettings())
                                               .withSystemPreferences(latest.systemPreferences());
                                       settingsStore.save(candidate);
                                       settings = candidate;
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
                                   internalRootTreeNode.add(treeNode);
                                   treeModel.nodesWereInserted(internalRootTreeNode, new int[] { internalRootTreeNode.getIndex(treeNode) });
                                   openSession(frame, serverNode, Optional.of(parameters));
                               });
        } catch (IOException exception) {
            log.warn("Unable to load settings for ad-hoc connect flow", exception);
            final String errorMessage = exception.getMessage();
            ResizableOptionPane.showMessageDialog(frame, errorMessage, "Settings Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    /**
     * Coordinates the add group helper behavior for the surrounding workflow.
     */
    private void addGroup(JFrame frame) {
        selectedGroupTreeNode().ifPresent(parent -> {
            var base = settings;
            var label = ResizableOptionPane.showInputDialog(frame, "Group name", "Add Group", JOptionPane.PLAIN_MESSAGE);
            if (label == null) {
                return;
            }
            var groupId = UUID.randomUUID().toString();
            try {
                var tree = GroupEdits.create(base.configurationTree(), groupIdentity((GroupNode) parent.getUserObject()),
                        groupId, label);
                var child = new DefaultMutableTreeNode(new GroupNode(groupId, label.strip(),
                        InheritableTerminalPreferences.empty(), InheritableAuthenticationSettings.empty()));
                commitConnectionEdit(frame, frame, base, tree, () -> {
                    treeModel.insertNodeInto(child, parent, groupInsertionIndex(parent));
                    revealConnectionNode(child);
                });
            } catch (IllegalArgumentException failure) {
                configurationProblem(frame, "Add group", "INVALID_GROUP", "Choose a valid local parent group and enter a name.");
            }
        });
    }

    /**
     * Coordinates the add server helper behavior for the surrounding workflow.
     */
    private void addServer(JFrame frame) {
        if (!canLeaveEditor()) return;
        selectedGroupTreeNode().ifPresent(parent -> {
            SavedServerProfile profile = SavedServerProfile.password("New Server", "localhost", 22, "");
            storeNewProfile(frame, parent, profile, true);
        });
    }

    private void saveTemporaryAsProfile(JFrame frame, ServerNode temporary) {
        var row = findNode(temporary);
        if (row == null || !temporary.isTemporary()) return;
        var reviewed = temporary.profile();
        var name = new javax.swing.JTextField(reviewed.name(), 28);
        var naming = new javax.swing.JLabel("Profile name");
        naming.setLabelFor(name);
        var details = new javax.swing.JTextArea(endpoint(reviewed) + "\nAuthentication: "
                + java.util.Objects.toString(reviewed.authentication(), "Inherited"), 2, 34);
        details.setEditable(false);
        Object[] options = {"Save Profile", "Cancel"};
        if (ResizableOptionPane.showOptionDialog(frame, new Object[]{naming, name, details},
                "Save as Profile", JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE,
                null, options, options[1]) != 0 || findNode(temporary) != row || temporary.profile() != reviewed) return;
        try {
            var created = new SavedServerProfile("", name.getText().strip(), reviewed.host(), reviewed.port(), reviewed.username(),
                    reviewed.authentication(), reviewed.privateKeyFile(), "", reviewed.terminalPreferences());
            if (storeNewProfile(frame, internalRootTreeNode, created, false)) {
                statusBarPanel.setStatusText("Saved profile " + created.name() + " for future connections and workspaces.");
            }
        } catch (IllegalArgumentException rejected) {
            configurationProblem(frame, "Save temporary connection", "INVALID_PROFILE",
                    "Enter a profile name and check the connection endpoint.");
        }
    }

    private boolean storeNewProfile(JFrame frame, DefaultMutableTreeNode parent, SavedServerProfile profile, boolean edit) {
        var base = settings;
        var parentGroup = (GroupNode) parent.getUserObject();
        try {
            var tree = GroupEdits.addProfile(base.configurationTree(), groupIdentity(parentGroup), profile);
            var child = new DefaultMutableTreeNode(new ServerNode(profile, true));
            if (!commitConnectionEdit(frame, frame, base, tree, () ->
                    treeModel.insertNodeInto(child, parent, parent.getChildCount()))) return false;
            if (edit) showEditor(frame, child);
            return true;
        } catch (IllegalArgumentException rejected) {
            configurationProblem(frame, "Add profile", "PROFILE_ADD_REJECTED", "Select a unique local group and try again.");
            return false;
        }
    }

    private boolean canCopyVirtualProfile(ServerNode server) {
        return server.importedHost() != null || server.inventoryTarget() != null && inventoryCurrent(server);
    }

    private void copyVirtualProfile(JFrame frame, ServerNode server) {
        if (!canLeaveEditor()) return;
        var key = connectionNodeKey(server);
        var source = uniqueProfileRow(key).filter(row -> row.getUserObject() == server).orElse(null);
        if (source == null || !canCopyVirtualProfile(server)) {
            configurationProblem(frame, "Copy virtual profile", "SOURCE_UNAVAILABLE",
                    "Select a current, unambiguous source profile and try again.");
            return;
        }
        var base = settings;
        var reviewed = server.profile();
        var environment = localEnvironment(server);
        var destinations = groupDestinations(base.rootGroup(), null);
        if (destinations.length == 0) {
            configurationProblem(frame, "Copy virtual profile", "NO_LOCAL_DESTINATIONS", "Create a local destination group and try again.");
            return;
        }

        var name = new javax.swing.JTextField(reviewed.name(), 28);
        var group = new javax.swing.JComboBox<>(destinations);
        selectedGroupTreeNode().map(node -> groupIdentity((GroupNode) node.getUserObject())).ifPresent(selectedGroup ->
            java.util.Arrays.stream(destinations).filter(choice -> choice.destination().group().equals(selectedGroup))
                    .findFirst().ifPresent(group::setSelectedItem));
        var dialog = new javax.swing.JPanel(cz.auderis.audatty.app.gui.GuiLayouts.settingsForm());
        var sourceAddress = new javax.swing.JTextField(endpoint(reviewed), 28);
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
        if (ResizableOptionPane.showOptionDialog(frame, dialog, "Copy to Local Profile",
                JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, options, options[0]) != 0) return;

        var destination = (GroupDestination) group.getSelectedItem();
        var parent = destination == null ? null : uniqueGroupNode(destination.destination().group());
        if (settings != base || findNode(server) != source || uniqueProfileRow(key).orElse(null) != source
                || server.profile() != reviewed || !canCopyVirtualProfile(server) || parent == null
                || localEnvironment(server) != environment) {
            configurationProblem(frame, "Copy virtual profile", "EDIT_STALE",
                    "The source or destination changed. Reopen the copy dialog and review the current configuration.");
            return;
        }
        String label = name.getText().strip();
        if (label.isEmpty()) {
            configurationProblem(frame, "Copy virtual profile", "PROFILE_NAME_REQUIRED", "Enter a name for the local profile and try again.");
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
                    configurationProblem(frame, "Copy profile environment", "ENVIRONMENT_WRITE_FAILED",
                            "The profile was copied. Set its environment under Connections > Set Profile Environment.");
                    return;
                }
            }
            statusBarPanel.setStatusText("Copied " + label + " to " + destination.destination().path());
        }
    }

    /**
     * Coordinates the duplicate selected node helper behavior for the surrounding workflow.
     */
    private void duplicateSelectedNode(JFrame frame) {
        selectedTreeNode().ifPresent(node -> {
            if (node.getUserObject() instanceof ServerNode server && !server.persisted()) {
                if (canCopyVirtualProfile(server)) copyVirtualProfile(frame, server);
                return;
            }
            if (isProtectedRootNode(node) || node.getUserObject() instanceof ActiveSessionNode) {
                return;
            }
            DefaultMutableTreeNode parent = (DefaultMutableTreeNode) node.getParent();
            if (parent == null) {
                return;
            }
            DefaultMutableTreeNode duplicate = duplicatePersistedNode(node);
            parent.insert(duplicate, parent.getIndex(node) + 1);
            treeModel.nodesWereInserted(parent, new int[] { parent.getIndex(duplicate) });
            connectionTree.setSelectionPath(new TreePath(duplicate.getPath()));
            log.info("Connection tree node duplicated sourceType={} targetIndex={}", node.getUserObject()
                                                                                         .getClass()
                                                                                         .getSimpleName(), parent.getIndex(duplicate));
            saveSettings(frame);
        });
    }

    /**
     * Coordinates the duplicate persisted node helper behavior for the surrounding workflow.
     */
    private DefaultMutableTreeNode duplicatePersistedNode(DefaultMutableTreeNode node) {
        Object userObject = node.getUserObject();
        if (userObject instanceof GroupNode groupNode) {
            final String groupId = UUID.randomUUID()
                                       .toString();
            GroupNode copy = new GroupNode(groupId, groupNode.name() + " Copy", groupNode.terminalPreferences(), groupNode.authenticationSettings());
            DefaultMutableTreeNode duplicate = new DefaultMutableTreeNode(copy);
            for (int i = 0; i < node.getChildCount(); i++) {
                DefaultMutableTreeNode child = (DefaultMutableTreeNode) node.getChildAt(i);
                if (!(child.getUserObject() instanceof ActiveSessionNode)) {
                    duplicate.add(duplicatePersistedNode(child));
                }
            }
            return duplicate;
        }
        if (userObject instanceof ServerNode serverNode) {
            SavedServerProfile profile = serverNode.profile();
            final String serverId = UUID.randomUUID()
                                        .toString();
            final SavedServerProfile profileCopy = new SavedServerProfile(serverId, profile.name() + " Copy", profile.host(), profile.port(), profile.username(), profile.authentication(), profile.privateKeyFile(), profile.startupCommand(), profile.presentationTitle(), profile.terminalPreferences(), profile.mcpAccessPreset(), profile.antiIdleSettings(), profile.keepaliveSettings(), profile.portForwardingRules());
            return new DefaultMutableTreeNode(new ServerNode(profileCopy, true));
        }
        throw new IllegalArgumentException("Unsupported node type");
    }

    /**
     * Coordinates the move selected node helper behavior for the surrounding workflow.
     */
    private void moveSelectedNode(JFrame frame, int direction) {
        selectedTreeNode().ifPresent(node -> {
            if (isProtectedRootNode(node) || node.getUserObject() instanceof ActiveSessionNode) {
                return;
            }
            DefaultMutableTreeNode parent = (DefaultMutableTreeNode) node.getParent();
            if (parent == null) {
                return;
            }
            int index = parent.getIndex(node);
            int targetIndex = index + direction;
            if (targetIndex < 0 || targetIndex >= parent.getChildCount()) {
                return;
            }
            treeModel.removeNodeFromParent(node);
            parent.insert(node, targetIndex);
            treeModel.nodesWereInserted(parent, new int[] { targetIndex });
            connectionTree.setSelectionPath(new TreePath(node.getPath()));
            log.info("Connection tree node moved nodeType={} direction={} targetIndex={}", node.getUserObject()
                                                                                               .getClass()
                                                                                               .getSimpleName(), direction, targetIndex);
            saveSettings(frame);
        });
    }

    /**
     * Deletes the selected delete selected node state after validation.
     */
    private void deleteSelectedNode(JFrame frame) {
        selectedTreeNode().ifPresent(node -> {
            if (isProtectedRootNode(node)) {
                return;
            }
            Object userObject = node.getUserObject();
            if (userObject instanceof GroupNode) {
                removeConnectionGroup(frame);
                return;
            }
            if (userObject instanceof ActiveSessionNode session) {
                requestCloseSession(frame, session);
            } else if (userObject instanceof ServerNode server && server.persisted()) {
                removeProfile(frame, node, server);
            }
        });
    }

    private void removeProfile(JFrame frame, DefaultMutableTreeNode node, ServerNode server) {
        var base = settings;
        var reviewed = server.profile();
        var affected = activeSessions(node);
        var names = affected.stream().map(ActiveSessionNode::toString).collect(java.util.stream.Collectors.joining("\n"));
        String detail = affected.isEmpty() ? "" : "\n\nSessions to close:\n" + names;
        var editor = sessionWorkspace.owner() == server ? currentEditor() : null;
        if (editor != null && editor.isDirty()) detail += "\n\nThis also discards unsaved profile changes.";
        Object[] options = { "Remove Profile", "Cancel" };
        if (ResizableOptionPane.showOptionDialog(frame, "Remove " + reviewed.name() + "?" + detail,
                "Remove Profile", JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, options, options[1]) != 0) {
            return;
        }
        if (findNode(server) != node || server.profile() != reviewed || !activeSessions(node).equals(affected)) {
            configurationProblem(frame, "Remove profile", "PROFILE_REMOVAL_STALE",
                    "The profile or its sessions changed. Review the current profile and try again.");
            return;
        }
        try {
            var candidate = GroupEdits.removeProfile(base.configurationTree(),
                    new EffectiveConnectionExplanation.ProfileIdentity(server.sourceId(), reviewed.id()));
            pendingProfileRemovals.add(server);
            try {
                commitConnectionEdit(frame, frame, base, candidate, () -> {
                    if (editor != null) editor.discardDraft();
                    affected.forEach(session -> {
                        var child = findNode(session);
                        if (child != null) moveToClosingGroup(child);
                        closeSession(session);
                    });
                    treeModel.removeNodeFromParent(node);
                });
            } finally {
                pendingProfileRemovals.remove(server);
            }
        } catch (IllegalArgumentException failure) {
            configurationProblem(frame, "Remove profile", "PROFILE_REMOVAL_REJECTED",
                    "Choose an unambiguous Audatty-owned profile and try again.");
        }
    }

    private void moveToClosingGroup(DefaultMutableTreeNode node) {
        if (closingSessionGroup == null) {
            closingSessionGroup = new DefaultMutableTreeNode(new GroupNode("runtime-closing", "Closing sessions",
                    InheritableTerminalPreferences.empty(), InheritableAuthenticationSettings.empty(),
                    ConfigurationSourceType.INTERNAL, false));
            treeModel.insertNodeInto(closingSessionGroup, rootTreeNode, rootTreeNode.getChildCount());
        }
        treeModel.removeNodeFromParent(node);
        treeModel.insertNodeInto(node, closingSessionGroup, closingSessionGroup.getChildCount());
        connectionTree.expandPath(new TreePath(closingSessionGroup.getPath()));
    }

    void openSession(JFrame frame, ServerNode serverNode) {
        if (canLeaveEditor()) openSession(frame, serverNode, () -> true, true);
    }

    private GroupIdentity groupIdentity(GroupNode group) {
        var key = connectionNodeKey(group);
        return new GroupIdentity(key.sourceId(), key.nodeId());
    }

    private void renameConnectionGroup(JFrame frame) {
        var selected = selectedTreeNode().filter(node -> node.getUserObject() instanceof GroupNode group
                && group.persisted() && !isProtectedRootNode(node)).orElse(null);
        if (selected == null) {
            configurationProblem(frame, "Rename group", "GROUP_REQUIRED", "Select a local group below Connections and try again.");
            return;
        }
        var group = (GroupNode) selected.getUserObject();
        var base = settings;
        var label = ResizableOptionPane.showInputDialog(frame, "New group name", "Rename Group", JOptionPane.PLAIN_MESSAGE);
        if (label == null) {
            return;
        }
        try {
            var candidate = GroupEdits.rename(base.configurationTree(), groupIdentity(group), label);
            commitConnectionEdit(frame, frame, base, candidate, () -> {
                group.name(label.strip());
                treeModel.nodeChanged(selected);
                showSelectedNode(frame);
            });
        } catch (IllegalArgumentException failure) {
            configurationProblem(frame, "Rename group", "GROUP_RENAME_REJECTED", "Enter a valid name for a unique local group.");
        }
    }

    private void moveConnectionItem(JFrame frame) {
        var node = selectedTreeNode().filter(candidate -> !isProtectedRootNode(candidate)).orElse(null);
        if (node == null || !(node.getUserObject() instanceof GroupNode group && group.persisted()
                || node.getUserObject() instanceof ServerNode server && server.persisted())) {
            configurationProblem(frame, "Move connection", "LOCAL_TARGET_REQUIRED", "Select a local saved profile or group, then choose Move to Group.");
            return;
        }
        var base = settings;
        var target = node.getUserObject() instanceof GroupNode group ? groupIdentity(group) : null;
        var destination = chooseGroupDestination(frame, base.rootGroup(), target, "Move to Group");
        if (destination == null) {
            return;
        }
        var newParent = uniqueGroupNode(destination);
        if (newParent == null || node.getParent() == newParent) {
            configurationProblem(frame, "Move connection", "CHOOSE_OTHER_GROUP", "Choose a different local destination group.");
            return;
        }
        try {
            var candidate = target != null ? GroupEdits.move(base.configurationTree(), target, destination)
                    : GroupEdits.moveProfile(base.configurationTree(),
                    new EffectiveConnectionExplanation.ProfileIdentity("internal", ((ServerNode) node.getUserObject()).profile().id()), destination);
            if (confirmGroupChange(frame, "Move connection", "Move the selected item and keep its identity?", base, candidate)) {
                commitConnectionEdit(frame, frame, base, candidate, () -> {
                    moveTreeNode(node, newParent);
                    revealConnectionNode(node);
                });
            }
        } catch (IllegalArgumentException failure) {
            configurationProblem(frame, "Move connection", "GROUP_MOVE_REJECTED",
                    "The move could not be reviewed. Check for duplicate profile or group IDs and select the destination again.");
        }
    }

    private void removeConnectionGroup(JFrame frame) {
        var selected = selectedTreeNode().filter(node -> node.getUserObject() instanceof GroupNode group
                && group.persisted() && !isProtectedRootNode(node)).orElse(null);
        if (selected == null) {
            configurationProblem(frame, "Remove group", "GROUP_REQUIRED", "Select an Audatty-owned group below Connections and try again.");
            return;
        }
        var base = settings;
        var target = groupIdentity((GroupNode) selected.getUserObject());
        var children = java.util.Collections.list(selected.children()).stream()
                .map(DefaultMutableTreeNode.class::cast).toList();
        var destination = children.isEmpty() ? null : chooseGroupDestination(frame, base.rootGroup(), target, "Move Group Contents");
        if (!children.isEmpty() && destination == null) {
            return;
        }
        var newParent = destination == null ? (DefaultMutableTreeNode) selected.getParent() : uniqueGroupNode(destination);
        if (newParent == null) {
            return;
        }
        try {
            var candidate = GroupEdits.remove(base.configurationTree(), target, destination);
            String message = children.isEmpty() ? "Remove the empty group and its tag assignments?"
                    : "Remove the group and move its child groups and profiles to the reviewed destination?";
            if (confirmGroupChange(frame, "Remove group", message, base, candidate)) {
                commitConnectionEdit(frame, frame, base, candidate, () -> {
                    children.forEach(child -> moveTreeNode(child, newParent));
                    treeModel.removeNodeFromParent(selected);
                    revealConnectionNode(newParent);
                });
            }
        } catch (IllegalArgumentException failure) {
            configurationProblem(frame, "Remove group", "GROUP_REMOVE_REJECTED",
                    "Check for duplicate group or profile IDs and choose a local destination outside the selected group.");
        }
    }

    private GroupIdentity chooseGroupDestination(JFrame frame, ConnectionGroup root, GroupIdentity excluded, String title) {
        var destinations = groupDestinations(root, excluded);
        if (destinations.length == 0) {
            configurationProblem(frame, title, "NO_LOCAL_DESTINATIONS", "Create a local group outside the selected group and try again.");
            return null;
        }
        var answer = (GroupDestination) ResizableOptionPane.showInputDialog(frame, "Destination group", title,
                JOptionPane.PLAIN_MESSAGE, null, destinations, destinations[0]);
        return answer == null ? null : answer.destination().group();
    }

    private static GroupDestination[] groupDestinations(ConnectionGroup root, GroupIdentity excluded) {
        return ConnectionGroupChange.destinations(root).stream()
                                    .filter(choice -> !choice.group().equals(excluded) && (excluded == null || !choice.ancestors().contains(excluded)))
                                    .map(GroupDestination::new).toArray(GroupDestination[]::new);
    }

    private record GroupDestination(ConnectionGroupChange.Destination destination) {
        @Override public String toString() { return destination.path(); }
    }

    private boolean confirmGroupChange(JFrame frame, String title, String description,
                                       ApplicationSettings before, ConfigurationTree candidate) {
        List<ConnectionGroupChange.Impact> impacts;
        try {
            impacts = runWithProgress(frame, "Reviewing Connection Changes", "Reviewing affected profiles…",
                    () -> ConnectionGroupChange.preview(before, candidate));
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            return false;
        } catch (java.util.concurrent.ExecutionException failure) {
            throw new IllegalArgumentException("The affected profiles could not be reviewed.");
        }
        if (settings != before || !shutdown.acceptsSessions()) {
            configurationProblem(frame, title, "EDIT_STALE",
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
        return ResizableOptionPane.showConfirmDialog(frame, new javax.swing.JScrollPane(text), title,
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE) == JOptionPane.OK_OPTION;
    }

    private void moveTreeNode(DefaultMutableTreeNode node, DefaultMutableTreeNode parent) {
        treeModel.removeNodeFromParent(node);
        int index = node.getUserObject() instanceof GroupNode ? groupInsertionIndex(parent) : parent.getChildCount();
        treeModel.insertNodeInto(node, parent, index);
    }

    private static int groupInsertionIndex(DefaultMutableTreeNode parent) {
        int index = 0;
        while (index < parent.getChildCount()
                && ((DefaultMutableTreeNode) parent.getChildAt(index)).getUserObject() instanceof GroupNode) {
            index++;
        }
        return index;
    }

    void openSession(JFrame frame, ServerNode serverNode, BooleanSupplier permitted, boolean activate) {
        if (serverNode.isTemporary()) openSession(frame, serverNode, Optional.empty(), permitted, activate);
        else resolveSavedConnection(frame, new ConnectionOpenIntent(connectionNodeKey(serverNode)), false, permitted)
                .ifPresent(target -> openAdmittedSession(frame, target, activate));
    }

    /**
     * Opens the open session flow after validating prerequisites.
     */
    private void openSession(JFrame frame, ServerNode serverNode, Optional<SshConnectionParameters> explicitParameters) {
        openSession(frame, serverNode, explicitParameters, () -> true);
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
                () -> admission().revalidate(target) == SavedConnectionAdmission.Status.CURRENT, activate, target);
    }

    private Optional<ActiveSessionNode> openSession(JFrame frame, ServerNode serverNode,
                                                   Optional<SshConnectionParameters> explicitParameters,
                                                   BooleanSupplier permitted, boolean activate, SavedConnectionAdmission.Target target) {
        if (!shutdown.acceptsSessions() || pendingProfileRemovals.contains(serverNode) || !permitted.getAsBoolean()) {
            return Optional.empty();
        }
        log.info("Open SSH session requested serverId={} name={} explicitParameters={}", serverNode.profile().id(), serverNode.profile().name(), explicitParameters.isPresent());
        if (!inventoryAdmission(frame, serverNode)) {
            return Optional.empty();
        }
        BooleanSupplier loginPermitted = () -> shutdown.acceptsSessions() && !pendingProfileRemovals.contains(serverNode)
                && permitted.getAsBoolean()
                && inventoryCurrent(serverNode);
        Optional<SshConnectionParameters> parameters = explicitParameters.isPresent()
                ? explicitParameters : connectionParameters(frame, serverNode, loginPermitted, target);
        if (parameters.isEmpty() || !loginPermitted.getAsBoolean() || findNode(serverNode) == null) {
            log.debug("Open SSH session cancelled before parameters were available serverId={} name={}", serverNode.profile().id(), serverNode.profile().name());
            return Optional.empty();
        }
        EffectiveConnectionSettings effective = target == null ? effectiveSettings(serverNode) : target.settings();
        final TerminalScreen terminalScreen = new TerminalScreen(DEFAULT_TERMINAL_SIZE, effective.terminalPreferences()
                                                                                                        .scrollbackSize());
        final String parserPluginId = effective.terminalPreferences()
                                               .parserPluginId();
        final TerminalParserPlugin parserPlugin = TerminalParserPluginRegistry.defaults()
                                                                              .select(parserPluginId);
        TerminalPanel terminalPanel = new TerminalPanel(terminalScreen, parserPlugin);
        terminalPanel.applyPreferences(toTerminalPanelPreferences(effective.terminalPreferences()));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(terminalPanel, connector, terminalFeaturePolicyService);
        coordinator.setEnvironment(target == null ? localEnvironment(serverNode) : target.environment());
        final String sessionId = UUID.randomUUID()
                                     .toString();
        ActiveSessionNode sessionNode = new ActiveSessionNode(sessionId, ++nextSessionOrdinal, serverNode.profile().name(),
                serverNode.profile().presentationTitle(), terminalPanel, coordinator);
        if (!serverNode.isTemporary()) sessionNode.setSequenceProfile(connectionNodeKey(serverNode));
        coordinator.setShellTimeoutSettings(effective.terminalPreferences().shellTimeout());
        terminalPanel.setEditablePasteReviewer(request -> reviewPaste(windowFor(sessionNode), sessionNode, request));
        terminalPanel.setHyperlinkActivationHandler(activation -> activateHyperlink(windowFor(sessionNode), sessionNode, activation));
        terminalPanel.setCaptureRequestHandler(() -> showTerminalCapture(sessionNode));
        terminalPanel.setContextMenuAction(() -> terminalFullScreenContextAction(sessionNode));
        coordinator.setClipboardRequestHandler((request, isCurrent) -> approveClipboardRequest(windowFor(sessionNode), sessionNode, request, isCurrent));
        terminalPanel.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mousePressed(java.awt.event.MouseEvent event) {
                if (SwingUtilities.isLeftMouseButton(event) && sessionNode.terminalPanel().isShowing()
                        && sessionWorkspace.contains(sessionNode) && sessionWorkspace.committedSession().orElse(null) != sessionNode) {
                    sessionWorkspace.commitSelection(sessionNode);
                    refreshActionState();
                }
            }
        });
        sessionWorkspace.register(sessionNode);
        installSessionTools(sessionNode);
        sessionNode.setConnectionPending(true);
        final SshConnectionParameters connectionParameters = parameters.get();
        log.info("SSH session node created sessionId={} title={} host={} port={} username={}", sessionNode.id(), sessionNode.title(), connectionParameters.host(), connectionParameters.port(), connectionParameters.username());
        coordinator.recordIdentity(new SessionIdentity(sessionNode.id(), serverNode.profile().id(), sessionNode.title(), connectionParameters.host(), connectionParameters.port(), connectionParameters.username()));
        sessionNode.view().setSessionLabel(sessionNode.displayLabel() + " · " + sessionNode.destinationLabel());
        coordinator.recordSessionStarted(activate);
        coordinator.recordParserPlugin(effective.terminalPreferences()
                                                .parserPluginId());
        SshTerminalIdentity terminalIdentity = connector.terminalIdentity();
        coordinator.recordTerminalIdentity(terminalIdentity.term(), terminalIdentity.environment()
                                                                                    .keySet()
                                                                                    .stream()
                                                                                    .sorted()
                                                                                    .toList());
        coordinator.recordFeaturePolicy(SessionFeaturePolicyState.conservative(effective.terminalPreferences()
                                                                                        .pastePolicy()
                                                                                        .name()));
        coordinator.recordSpecialKeyMode(terminalPanel.specialKeysSentToServer());
        if (serverNode.inventoryTarget() == null) {
            mcpSessionRegistry.register(sessionNode.id(), serverNode.profile().id(), sessionNode.title(),
                    connectionParameters.host(), connectionParameters.port(), connectionParameters.username());
        }
        mcpSessionRegistry.updateSemanticStateSource(sessionNode.id(), coordinator.semanticStateSource());
        mcpSessionRegistry.updateTerminalInputTarget(sessionNode.id(), coordinator);
        coordinator.setWatchEvents(event -> mcpSessionRegistry.publishWatch(sessionNode.id(), event));
        coordinator.setStatusConsumer(status -> {
            sessionNode.updateStatus(status);
            refreshInputWindows(sessionNode);
            mcpSessionRegistry.updateStatus(sessionNode.id(), status.connectionState(), status.alternateScreen(), sessionNode.terminalPanel().specialKeysSentToServer());
            DefaultMutableTreeNode sessionTreeNode = findNode(sessionNode);
            if (sessionTreeNode != null) {
                treeModel.nodeChanged(sessionTreeNode);
            }
            if (sessionNode.view().isShowing()) updateKeyboardCue(sessionNode);
            if (shutdown.acceptsSessions() && selectedSession().filter(session -> session == sessionNode).isPresent()) {
                updateStatus(sessionNode);
                refreshActionState();
            }
        });
        coordinator.setDiagnosticConsumer(diagnostic -> showSessionFailure(windowFor(sessionNode), sessionNode, diagnostic));
        terminalPanel.addTitleListener(remoteTitle -> {
            sessionNode.updateRemoteTitle(remoteTitle);
            DefaultMutableTreeNode titledNode = findNode(sessionNode);
            if (titledNode != null) {
                treeModel.nodeChanged(titledNode);
            }
        });
        terminalPanel.addSpecialKeyModeListener(sentToServer -> {
            coordinator.recordSpecialKeyMode(sentToServer);
            log.info("Special key routing changed sessionId={} sentToServer={}", sessionNode.id(), sentToServer);
            mcpSessionRegistry.updateStatus(sessionNode.id(), sessionNode.status().connectionState(), sessionNode.status().alternateScreen(), sentToServer);
            if (selectedSession().filter(session -> session == sessionNode)
                                 .isPresent()) {
                specialKeyModeAction.putValue(Action.SELECTED_KEY, sentToServer);
                updateStatus(sessionNode);
            }
        });

        DefaultMutableTreeNode serverTreeNode = findNode(serverNode);
        aliasTreeModel.reveal(serverTreeNode);
        DefaultMutableTreeNode sessionTreeNode = new DefaultMutableTreeNode(sessionNode);
        serverTreeNode.add(sessionTreeNode);
        treeModel.nodesWereInserted(serverTreeNode, new int[] { serverTreeNode.getIndex(sessionTreeNode) });
        connectionTree.expandPath(new TreePath(serverTreeNode.getPath()));
        if (activate) activateSession(sessionNode, true);
        SwingUtilities.invokeLater(() -> {
            sessionNode.setConnectionPending(false);
            if (!shutdown.acceptsSessions() || !sessionWorkspace.contains(sessionNode)) {
                return;
            }
            if (!loginPermitted.getAsBoolean()) {
                closeSession(sessionNode);
                return;
            }
            log.info("Connecting SSH session sessionId={} host={} port={} username={}", sessionNode.id(), connectionParameters.host(), connectionParameters.port(), connectionParameters.username());
            coordinator.connect(connectionParameters);
        });
        return Optional.of(sessionNode);
    }

    /**
     * Coordinates the connection parameters helper behavior for the surrounding workflow.
     */
    private Optional<SshConnectionParameters> connectionParameters(JFrame frame, ServerNode serverNode) {
        return connectionParameters(frame, serverNode, shutdown::acceptsSessions);
    }

    private Optional<SshConnectionParameters> connectionParameters(Window frame, ServerNode serverNode, BooleanSupplier loginPermitted) {
        return connectionParameters(frame, serverNode, loginPermitted, null);
    }

    private Optional<SshConnectionParameters> connectionParameters(Window frame, ServerNode serverNode, BooleanSupplier loginPermitted,
                                                                   SavedConnectionAdmission.Target target) {
        if (!inventoryAdmission(frame, serverNode)) {
            return Optional.empty();
        }
        SavedServerProfile profile = target == null ? serverNode.profile() : target.profile();
        EffectiveConnectionSettings effective = target == null ? effectiveSettings(serverNode) : target.settings();
        SshAuthentication authentication;
        if (effective.authentication() == SavedServerAuthentication.PUBLIC_KEY) {
            if (effective.privateKeyFile()
                         .isBlank()) {
                log.warn("Connection parameters rejected: private key file required serverId={} name={}", profile.id(), profile.name());
                ResizableOptionPane.showMessageDialog(frame, "Private key file is required.", "Validation Error", JOptionPane.ERROR_MESSAGE);
                return Optional.empty();
            }
            final Path privateKeyPath = Path.of(effective.privateKeyFile());
            authentication = new SshAuthentication.PublicKeyFile(privateKeyPath, SwingSshAuthPrompt.passphrase(frame, loginPermitted));
        } else if (effective.authentication() == SavedServerAuthentication.KEYBOARD_INTERACTIVE) {
            authentication = new SshAuthentication.KeyboardInteractive(SwingSshAuthPrompt.challenge(frame, loginPermitted));
        } else {
            Optional<char[]> password = SensitiveTextDialog.promptPassword(frame, "SSH Password", "Password for " + profile.username() + "@" + profile.host());
            if (password.isEmpty()) {
                log.debug("Connection parameters cancelled while requesting password serverId={} name={}", profile.id(), profile.name());
                return Optional.empty();
            }
            char[] value = password.get();
            try {
                authentication = new SshAuthentication.Password(value);
            } finally {
                Arrays.fill(value, '\0');
            }
        }
        if (!inventoryAdmission(frame, serverNode) || !loginPermitted.getAsBoolean()) {
            return Optional.empty();
        }
        log.debug("Connection parameters resolved serverId={} host={} port={} username={} authentication={}", profile.id(), profile.host(), profile.port(), profile.username(), authentication.getClass()
                                                                                                                                                                                              .getSimpleName());
        return Optional.of(new SshConnectionParameters(profile.host(), profile.port(), profile.username(), authentication, toSshAntiIdlePolicy(profile.antiIdleSettings()), toSshKeepalivePolicy(profile.keepaliveSettings()), toSshPortForwardingRules(profile.portForwardingRules())));
    }

    /**
     * Opens the open sftp transfer flow after validating prerequisites.
     */
    private void openSftpTransfer(JFrame frame, ServerNode serverNode) {
        if (!shutdown.acceptsSessions()) {
            return;
        }
        log.info("Open SFTP transfer requested serverId={} name={} host={}", serverNode.profile().id(), serverNode.profile().name(), serverNode.profile().host());
        connectionParameters(frame, serverNode).filter(_ -> shutdown.acceptsSessions())
                .ifPresent(parameters -> sftpDialog(activity -> recordSftpTransferActivity(serverNode, activity))
                        .showProfile(frame, parameters, serverNode.profile().name(), sftpAppearance(serverNode)));
    }

    private SftpTransferDialog sftpDialog(java.util.function.Consumer<SftpTransferActivity> activities) {
        var dialog = new SftpTransferDialog(sftpTransferService, activities, SftpAppearances.profile(null, null, ExecutionContext.Environment.UNSPECIFIED));
        dialog.placeWith(window -> dialogPlacements.show(window, DialogPlacementPreferences.Type.SFTP));
        sftpDialogs.add(dialog);
        dialog.onClosed(() -> sftpDialogs.remove(dialog));
        return dialog;
    }

    /**
     * Returns whether activate hyperlink is true for the current state.
     */
    private boolean activateHyperlink(Window frame, ActiveSessionNode session, TerminalHyperlinkActivation activation) {
        var coordinator = session.coordinator();
        var current = coordinator.captureInputTarget();
        if (!current.getAsBoolean() || !activation.stillVisible().getAsBoolean()) {
            coordinator.recordHyperlinkActivation("DENY", "hyperlink.target.changed", activation);
            configurationProblem(frame, "Open Link", "HYPERLINK_TARGET_CHANGED",
                    "The displayed link or connection changed. Select it again.");
            return true;
        }
        Optional<URI> uri = hyperlinkUri(activation.uri());
        if (uri.isEmpty()) {
            coordinator.recordHyperlinkActivation("DENY", "hyperlink.uri.invalid", activation);
            configurationProblem(frame, "Open Link", "HYPERLINK_URI_INVALID", "Choose a valid HTTP or HTTPS link.");
            return true;
        }
        var destination = new javax.swing.JTextField(uri.get().toString(), 42);
        destination.setEditable(false);
        Object[] options = {"Open Link", "Cancel"};
        var prompt = new JOptionPane(new Object[]{"Open this link in your browser?", session.targetLabel(), destination},
                JOptionPane.QUESTION_MESSAGE, JOptionPane.DEFAULT_OPTION, null, options, options[1]);
        showSessionPrompt(session, ResizableOptionPane.createDialog(prompt, frame, "Open Link"));
        if (!options[0].equals(prompt.getValue())) {
            coordinator.recordHyperlinkActivation("DENY", "hyperlink.open.cancelled", activation);
            log.debug("Hyperlink review cancelled");
            return true;
        }
        if (!current.getAsBoolean() || !sessionWorkspace.contains(session) || !activation.stillVisible().getAsBoolean()) {
            coordinator.recordHyperlinkActivation("DENY", "hyperlink.target.changed", activation);
            configurationProblem(frame, "Open Link", "HYPERLINK_TARGET_CHANGED",
                    "The displayed link or connection changed. Select it again.");
            return true;
        }
        try {
            Desktop.getDesktop()
                   .browse(uri.get());
            coordinator.recordHyperlinkActivation("ALLOW", "hyperlink.opened", activation);
            log.info("Hyperlink opened");
        } catch (IOException | UnsupportedOperationException | SecurityException exception) {
            coordinator.recordHyperlinkActivation("DENY", "hyperlink.open.failed", activation);
            configurationProblem(frame, "Open Link", "HYPERLINK_OPEN_FAILED",
                    "Check the default browser and try opening the link again.");
        }
        return true;
    }

    /**
     * Returns whether approve clipboard request is true for the current state.
     */
    private boolean approveClipboardRequest(Window frame, ActiveSessionNode session, TerminalClipboardRequest request,
                                            BooleanSupplier isCurrent) {
        String preview = request.text()
                                .length() > 500 ? request.text()
                                                         .substring(0, 500) + "\n..." : request.text();
        JOptionPane pane = new JOptionPane(
                /* language=text */ """
                        Allow remote application to write the local clipboard?
                        
                        Selection: %s
                        Characters: %d
                        Lines: %d
                        
                        %s""".formatted(request.selection()
                                               .isBlank() ? "default" : request.selection(), request.characterCount(), request.lineCount(),
                        preview), JOptionPane.WARNING_MESSAGE, JOptionPane.YES_NO_OPTION);
        showSessionPrompt(session, ResizableOptionPane.createDialog(pane, frame, "Remote Clipboard Request"));
        if (!Integer.valueOf(JOptionPane.YES_OPTION).equals(pane.getValue())
                || !sessionWorkspace.contains(session) || !isCurrent.getAsBoolean()) {
            log.info("OSC 52 clipboard request denied selection={} characterCount={}", request.selection(), request.characterCount());
            return false;
        }
        Toolkit.getDefaultToolkit()
               .getSystemClipboard()
               .setContents(new StringSelection(request.text()), null);
        log.info("OSC 52 clipboard request accepted selection={} characterCount={}", request.selection(), request.characterCount());
        return true;
    }

    /**
     * Coordinates the hyperlink uri helper behavior for the surrounding workflow.
     */
    private Optional<URI> hyperlinkUri(String rawUri) {
        if (rawUri == null || rawUri.isBlank()) {
            return Optional.empty();
        }
        try {
            URI uri = new URI(rawUri);
            String scheme = uri.getScheme();
            if (scheme == null || uri.getHost() == null || uri.getUserInfo() != null
                    || (!scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https"))) {
                return Optional.empty();
            }
            return Optional.of(uri);
        } catch (URISyntaxException exception) {
            return Optional.empty();
        }
    }

    private Optional<SessionCurrentDirectory> reviewableSftpDirectory(
            ActiveSessionNode session, SshConnectionParameters parameters, BooleanSupplier live) {
        if (session == null || !sessionWorkspace.contains(session)) {
            return Optional.empty();
        }
        // Saved-profile SFTP currently opens a direct connection, whereas a shell can use a reviewed route.
        boolean direct = session.coordinator().executionContext().binding()
                .filter(binding -> binding.routeName().isEmpty() && binding.verifiedPath().size() == 1
                        && binding.host().equalsIgnoreCase(parameters.host()) && binding.port() == parameters.port()
                        && binding.account().equals(parameters.username())).isPresent();
        return SftpInitialDirectory.reviewable(session.coordinator().semanticStateSource().snapshot(),
                parameters, Instant.now(), direct && live.getAsBoolean());
    }

    /**
     * Coordinates the active sessions helper behavior for the surrounding workflow.
     */
    private List<ActiveSessionNode> activeSessions(DefaultMutableTreeNode serverTreeNode) {
        List<ActiveSessionNode> sessions = new ArrayList<>();
        for (int index = 0; index < serverTreeNode.getChildCount(); index++) {
            Object child = ((DefaultMutableTreeNode) serverTreeNode.getChildAt(index)).getUserObject();
            if (child instanceof ActiveSessionNode sessionNode) {
                sessions.add(sessionNode);
            }
        }
        return sessions;
    }

    /**
     * Records the record sftp transfer activity observation for diagnostics and semantic state.
     */
    private void recordSftpTransferActivity(ServerNode serverNode, SftpTransferActivity activity) {
        DefaultMutableTreeNode serverTreeNode = findNode(serverNode);
        if (serverTreeNode == null) {
            log.debug("SFTP transfer activity not recorded because server node is missing serverId={}", serverNode.profile().id());
            return;
        }
        log.debug("Recording SFTP transfer activity serverId={} activity={}", serverNode.profile().id(), activity);
        for (int index = 0; index < serverTreeNode.getChildCount(); index++) {
            Object child = ((DefaultMutableTreeNode) serverTreeNode.getChildAt(index)).getUserObject();
            if (child instanceof ActiveSessionNode sessionNode) {
                sessionNode.coordinator().recordSftpTransferActivity(activity);
            }
        }
    }

    private void recordSelectedSession(String selectedSessionId) {
        for (int index = 0; index < rootTreeNode.getChildCount(); index++) {
            recordSelectedSession((DefaultMutableTreeNode) rootTreeNode.getChildAt(index), selectedSessionId);
        }
    }

    /**
     * Records the record selected session observation for diagnostics and semantic state.
     */
    private void recordSelectedSession(DefaultMutableTreeNode node, String selectedSessionId) {
        Object value = node.getUserObject();
        if (value instanceof ActiveSessionNode sessionNode) {
            sessionNode.coordinator().recordSelected(sessionNode.id().equals(selectedSessionId));
        }
        for (int index = 0; index < node.getChildCount(); index++) {
            recordSelectedSession((DefaultMutableTreeNode) node.getChildAt(index), selectedSessionId);
        }
    }

    /**
     * Converts the current state into the to ssh anti idle policy representation.
     */
    private SshAntiIdlePolicy toSshAntiIdlePolicy(AntiIdleSettings settings) {
        AntiIdleSettings antiIdle = settings == null ? AntiIdleSettings.disabled() : settings;
        return new SshAntiIdlePolicy(antiIdle.enabled(), Duration.ofSeconds(antiIdle.intervalSeconds()), antiIdle.sequence());
    }

    /**
     * Converts the current state into the to ssh keepalive policy representation.
     */
    private SshKeepalivePolicy toSshKeepalivePolicy(SshKeepaliveSettings settings) {
        SshKeepaliveSettings keepalive = settings == null ? SshKeepaliveSettings.disabled() : settings;
        return new SshKeepalivePolicy(keepalive.enabled(), Duration.ofSeconds(keepalive.intervalSeconds()));
    }

    /**
     * Converts the current state into the to ssh port forwarding rules representation.
     */
    private List<cz.auderis.audatty.ssh.SshPortForwardingRule> toSshPortForwardingRules(List<PortForwardingRule> rules) {
        if (rules == null || rules.isEmpty()) {
            return List.of();
        }
        return rules.stream()
                    .map(rule -> new cz.auderis.audatty.ssh.SshPortForwardingRule(rule.name(), toSshPortForwardingKind(rule.kind()),
                            rule.enabled(), rule.bindHost(), rule.bindPort(), rule.targetHost(), rule.targetPort(),
                            cz.auderis.audatty.ssh.SshPortForwardingRule.StartupFailurePolicy.valueOf(rule.startupFailurePolicy().name())))
                    .toList();
    }

    /**
     * Converts the current state into the to ssh port forwarding kind representation.
     */
    private SshPortForwardingKind toSshPortForwardingKind(PortForwardingKind kind) {
        return switch (kind) {
            case LOCAL -> SshPortForwardingKind.LOCAL;
            case REMOTE -> SshPortForwardingKind.REMOTE;
            case DYNAMIC -> SshPortForwardingKind.DYNAMIC;
        };
    }

    /**
     * Coordinates the disconnect selected session helper behavior for the surrounding workflow.
     */
    private void disconnectSelectedSession() {
        selectedSession().ifPresent(session -> {
            log.info("Disconnect selected SSH session requested sessionId={} title={}", session.id(), session.title());
            session.coordinator().disconnect();
        });
    }

    /**
     * Coordinates the reconnect selected session helper behavior for the surrounding workflow.
     */
    private void reconnectSelectedSession() {
        selectedSession().ifPresent(session -> {
            log.info("Reconnect selected SSH session requested sessionId={} title={}", session.id(), session.title());
            reconnectSession(session, () -> true);
        });
    }

    void reconnectSession(ActiveSessionNode session, BooleanSupplier permitted) {
        var node = findNode(session);
        if (node != null && node.getParent() instanceof DefaultMutableTreeNode parent
                && parent.getUserObject() instanceof ServerNode server && !pendingProfileRemovals.contains(server)) {
            session.coordinator().reconnect(() -> sessionWorkspace.contains(session)
                    && !pendingProfileRemovals.contains(server) && permitted.getAsBoolean());
        }
    }

    /**
     * Closes the close selected session flow and updates related state.
     */
    private void closeSelectedSession(JFrame frame) {
        selectedSession().ifPresent(session -> requestCloseSession(frame, session));
    }

    boolean requestCloseSession(Window frame, ActiveSessionNode session) {
        if (!sessionWorkspace.contains(session) || !confirmClose(frame, session) || !sessionWorkspace.contains(session)) return false;
        closeSession(session);
        return true;
    }

    CompletionStage<Void> closeSession(ActiveSessionNode session) {
        var cleanup = retireSession(session);
        refreshActionState();
        return cleanup;
    }

    private CompletionStage<Void> retireSession(ActiveSessionNode session) {
        return sessionWorkspace.retire(session);
    }

    private void sessionRetirementStarted(ActiveSessionNode session) {
        // The retired node is filtered by committedSession(), so compare its raw identity before retirement.
        boolean committed = sessionWorkspace.isCommitted(session);
        refreshInputWindows(session);
        var closing = findNode(session);
        if (closing != null) treeModel.nodeChanged(closing);
        var detached = sessionWorkspace.removeDetached(session);
        if (detached != null) detached.dispose();
        if (session.commandEditor() != null) session.commandEditor().dispose();
        if (sessionWorkspace.owner() == session) {
            sessionWorkspace.clear();
            sessionWorkspace.owner(null);
            sessionWorkspace.publishSelection(null);
            if (shutdown.acceptsSessions()) {
                var frame = (JFrame) SwingUtilities.getWindowAncestor(workspacePanel);
                selectApplicationRoot();
                showSelectedNode(frame);
            }
        } else if (committed) {
            sessionWorkspace.publishSelection(selectedSession().orElse(null));
        }
        if (searchSession == session) {
            closeFindDialog();
        }
        if (presentingSession == session) {
            PresentationWindow.stopPresenting();
        }
        session.forEachDialog(JDialog::dispose);
    }

    private void sessionRetirementCompleted(ActiveSessionNode session, Throwable failure) {
        var node = findNode(session);
        if (failure == null) {
            if (node != null) {
                boolean selected = selectedTreeNode().orElse(null) == node;
                treeModel.removeNodeFromParent(node);
                if (closingSessionGroup != null && closingSessionGroup.getChildCount() == 0) {
                    treeModel.removeNodeFromParent(closingSessionGroup);
                    closingSessionGroup = null;
                }
                if (selected && shutdown.acceptsSessions()) selectApplicationRoot();
            }
        } else {
            if (node != null) treeModel.nodeChanged(node);
            String message = OperationDiagnostics.report(log, "Close session " + session.id(), "SESSION_CLEANUP_FAILED",
                    "The session could not finish closing. Check the application log before exiting.");
            if (selectedTreeNode().orElse(null) == node && statusBarPanel != null) statusBarPanel.setStatusText(message);
        }
        refreshActionState();
}

    private void selectApplicationRoot() {
        connectionTree.setSelectionPath(new TreePath(rootTreeNode.getPath()));
    }

    /**
     * Returns whether confirm close is true for the current state.
     */
    private boolean confirmClose(Window frame, ActiveSessionNode session) {
        if (session.coordinator().hasPendingCleanup() || session.pendingConnection()) {
            int result = ResizableOptionPane.showConfirmDialog(frame, "Close active session " + session.displayLabel() + "?", "Close Session", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
            if (result != JOptionPane.YES_OPTION) {
                log.debug("Close active SSH session prompt declined sessionId={} title={}", session.id(), session.title());
                return false;
            }
            log.info("Close active SSH session confirmed sessionId={} title={}", session.id(), session.title());
        }
        return true;
    }

    /**
     * Shows the show preferences dialog UI or diagnostic view.
     */
    private void showPreferencesDialog(JFrame frame) {
        log.info("Application settings requested");
        try {
            var baseline = new java.util.concurrent.atomic.AtomicReference<>(settings);
            var current = settingsStore.load().withUiLayoutSettings(currentUiLayoutSettings(frame));
            var location = applicationSequenceLocation();
            var catalog = new InputSequenceCatalogEditor(location.label(),
                    sequenceAccess(frame, location, () -> settings == baseline.get(), () -> baseline.set(settings)),
                    sensitiveTextVault);
            catalog.setFixedWidthFont(FixedWidthFonts.resolve(FontChoice.terminal(current.terminalPreferences())).font());
            new PreferencesDialog().show(frame, current, catalog)
                    .ifPresent(updated -> savePreferences(frame, baseline.get(), current.uiLayoutSettings(), updated));
        } catch (IOException failure) {
            configurationProblem(frame, "Open settings", "SETTINGS_READ_FAILED",
                    "Application settings could not be read. Check the Audatty profile directory and try again.");
        }
    }

    private void savePreferences(JFrame frame, ApplicationSettings baseline, UiLayoutSettings openedLayout, ApplicationSettings updated) {
        if (!shutdown.acceptsSessions() || !connectionSettingsWritable(frame)) return;
        if (settings != baseline) {
            configurationProblem(frame, "Save settings", "EDIT_STALE",
                    "The configuration changed while Settings was open. Reopen Settings and try again.");
            return;
        }
        var preferences = updated.uiLayoutSettings();
        var live = currentUiLayoutSettings(frame);
        var opened = normalChrome(openedLayout);
        var requested = normalChrome(preferences);
        var current = normalChrome(live);
        var normal = new UiLayoutSettings.ChromeVisibility(
                requested.manager() == opened.manager() ? current.manager() : requested.manager(),
                requested.detailedStatus() == opened.detailedStatus() ? current.detailedStatus() : requested.detailedStatus(),
                current.sessionToolbar());
        boolean compact = live.chromeBeforeCompact() != null;
        var liveLayout = live.withWorkspacePreferences(preferences.rememberConnectionTreeExpansion(),
                preferences.showFirstOpenSshAliasOnly(), compact ? live.chromeVisibility() : normal, compact ? normal : null);
        var stored = uiLayoutSettingsForPersistence(frame);
        var layout = arrangements.profile() == null ? liveLayout : stored.withWorkspacePreferences(
                preferences.rememberConnectionTreeExpansion(), preferences.showFirstOpenSshAliasOnly(),
                stored.chromeVisibility(), stored.chromeBeforeCompact());
        var tree = settings.configurationTree().withInternalRoot(
                toConnectionGroup((GroupNode) internalRootTreeNode.getUserObject(), internalRootTreeNode))
                .withVirtualServerOverlays(virtualServerOverlays());
        var candidate = updated.withConfigurationTree(tree).withUiLayoutSettings(layout);
        try {
            settingsStore.save(candidate);
        } catch (IOException failure) {
            configurationProblem(frame, "Save settings", "SETTINGS_WRITE_FAILED",
                    "Application settings could not be saved. Check that the Audatty profile directory is writable, then retry.");
            return;
        }
        boolean aliasesChanged = baseline.uiLayoutSettings().showFirstOpenSshAliasOnly() != layout.showFirstOpenSshAliasOnly();
        settings = candidate;
        chromeBeforeCompact = liveLayout.chromeBeforeCompact();
        applyChrome(frame, liveLayout.chromeVisibility());
        if (aliasesChanged) applyOpenSshAliasDisplay(layout.showFirstOpenSshAliasOnly());
        refreshOpenTerminalVisuals();
        log.info("Application settings saved mcpEnabled={} showSpecialKeys={}", settings.mcpSettings().enabled(),
                settings.presentationSettings().showSpecialKeys());
    }

    private static UiLayoutSettings.ChromeVisibility normalChrome(UiLayoutSettings layout) {
        return layout.chromeBeforeCompact() == null ? layout.chromeVisibility() : layout.chromeBeforeCompact();
    }

    /**
     * Shows the show mcp status UI or diagnostic view.
     */
    private void showMcpStatus(JFrame frame) {
        McpRuntimeStatus status = mcpRuntime.status();
        log.info("MCP status requested state={} bindAddress={} port={}", status.state(), status.bindAddress(), status.port());
        String endpoint = status.bindAddress()
                                .isBlank() ? "not available" : "http://" + status.bindAddress() + ":" + status.port() + "/mcp";
        String details = /* language=text */ """
                        State: %s
                        Endpoint: %s%s""".formatted(status.state(), endpoint, status.message().isBlank() ? "" : "\nMessage: " + status.message());

        if (shutdown.acceptsSessions() && tokenStart.isDone() && settings.mcpSettings().enabled()
                && settings.mcpSettings().authorizationMode() == cz.auderis.audatty.settings.McpAuthorizationMode.TOKEN) {
            var credential = mcpRuntime.permanentTokenState();
            Object[] choices = credential == McpRuntime.PermanentTokenState.ABSENT
                    ? status.state() == cz.auderis.audatty.mcp.api.McpRuntimeState.RUNNING
                        ? new Object[]{"Generate Permanent Token", "Close"}
                        : new Object[]{"Generate Permanent Token", "Enter Temporary Token", "Close"}
                    : new Object[]{"Rotate Token", "Revoke Token", "Close"};
            int choice = ResizableOptionPane.showOptionDialog(frame, details + "\nPermanent token: " + credential,
                    "MCP Status", JOptionPane.DEFAULT_OPTION, JOptionPane.INFORMATION_MESSAGE,
                    null, choices, choices[choices.length - 1]);
            if (choice == 0) {
                if (credential == McpRuntime.PermanentTokenState.ABSENT
                        || confirmMcpTokenChange(frame, "Rotate Token", "Replace the permanent token and disconnect existing AI clients?")) {
                    changePermanentMcpToken(frame, true);
                }
            } else if (choice == 1 && credential == McpRuntime.PermanentTokenState.ABSENT && choices.length == 3) {
                SensitiveTextDialog.promptSensitiveText(frame, "Start Temporary MCP Token",
                        "Enter the token for this run. The client must use the same token.", "Token")
                        .ifPresent(token -> startMcpWithToken(frame, token));
            } else if (choice == 1 && credential != McpRuntime.PermanentTokenState.ABSENT
                    && confirmMcpTokenChange(frame, "Revoke Token", "Revoke the permanent token and disconnect existing AI clients?")) {
                changePermanentMcpToken(frame, false);
            }
        } else {
            ResizableOptionPane.showMessageDialog(frame, details, "MCP Status", JOptionPane.INFORMATION_MESSAGE);
        }
        updateMcpStatus(mcpRuntime.status());
    }

    private static boolean confirmMcpTokenChange(JFrame frame, String action, String message) {
        Object[] choices = {action, "Cancel"};
        return ResizableOptionPane.showOptionDialog(frame, message, "MCP Status", JOptionPane.DEFAULT_OPTION,
                JOptionPane.WARNING_MESSAGE, null, choices, choices[1]) == 0;
    }

    private void changePermanentMcpToken(JFrame frame, boolean generate) {
        if (!shutdown.acceptsSessions() || !tokenStart.isDone()) return;
        CompletableFuture<Void> completed = new CompletableFuture<>();
        tokenStart = completed;
        Thread.ofVirtual().name("audatty-mcp-token-change").start(() -> {
            char[] result = null;
            String failure = null;
            try {
                if (generate) result = mcpRuntime.generatePermanentToken();
                else mcpRuntime.revokePermanentToken();
            } catch (java.io.IOException | RuntimeException exception) {
                failure = OperationDiagnostics.report(log, "Update permanent MCP token", "MCP_TOKEN_UPDATE_FAILED",
                        "The permanent token could not be updated. Check the profile permissions and try again.");
            } finally {
                var token = result;
                var message = failure;
                SwingUtilities.invokeLater(() -> {
                    try {
                        if (!shutdown.acceptsSessions()) return;
                        var status = mcpRuntime.status();
                        updateMcpStatus(status);
                        if (token != null) {
                            PermanentMcpTokenDialog.show(frame, token, settings.mcpSettings().accessTokenHttpHeader(),
                                    status.message());
                        } else if (message != null) {
                            ResizableOptionPane.showMessageDialog(frame, message, "MCP Status", JOptionPane.WARNING_MESSAGE);
                        }
                    } finally {
                        if (token != null) Arrays.fill(token, '\0');
                    }
                });
                completed.complete(null);
            }
        });
    }

    private void startMcpWithToken(JFrame frame, char[] token) {
        if (!shutdown.acceptsSessions()) {
            Arrays.fill(token, '\0');
            return;
        }
        CompletableFuture<Void> started = new CompletableFuture<>();
        tokenStart = started;
        Thread.ofVirtual().name("audatty-mcp-token-start").start(() -> {
            try {
                mcpRuntime.startWithToken(token);
                started.complete(null);
            } catch (RuntimeException exception) {
                started.completeExceptionally(exception);
            } finally {
                Arrays.fill(token, '\0');
                SwingUtilities.invokeLater(() -> {
                    if (shutdown.acceptsSessions()) {
                        var status = mcpRuntime.status();
                        updateMcpStatus(status);
                        if (status.state() != cz.auderis.audatty.mcp.api.McpRuntimeState.RUNNING) {
                            ResizableOptionPane.showMessageDialog(frame, status.message(), "MCP Status", JOptionPane.WARNING_MESSAGE);
                        }
                    }
                });
            }
        });
    }

    private void showDiagnostics(JFrame frame) {
        log.info("Diagnostics requested");
        DiagnosticsDialog.showDialog(frame, AudattyLogging.internalLogBuffer(), fixedWidthFont());
    }

    private void showIncidentEvidence(JFrame frame) {
        selectedSession().ifPresent(session -> {
            DefaultMutableTreeNode node = findNode(session);
            if (node != null && node.getParent() instanceof DefaultMutableTreeNode parent
                    && parent.getUserObject() instanceof ServerNode server) {
                String profileKey = connectionNodeKey(server).externalForm();
                var identity = session.coordinator().semanticStateSource().snapshot().identity();
                var summaries = identity.map(target -> probeHistory.forTarget(new HumanProbeDialog.Target(
                        profileKey, target.remoteHost(), target.remotePort(), target.username())).stream()
                        .map(value -> new IncidentEvidence.ProbeSummary(profileKey, target.remoteHost(), target.remotePort(),
                                target.username(), value.observedAt(), value.result())).toList()).orElseGet(List::of);
                IncidentEvidenceDialog.show(frame, session, profileKey, summaries, fixedWidthFont());
            }
        });
    }

    private void showLiveCommunication(JFrame frame) {
        log.info("Live communication diagnostics requested");
        selectedSession().ifPresent(session -> {
            LiveCommunicationDialog existingDialog = session.communicationDialog();
            if (existingDialog != null && existingDialog.isDisplayable()) {
                if (session.coordinator().isRawCaptureActive()) {
                    existingDialog.setFixedWidthFont(fixedWidthFont());
                    existingDialog.toFront();
                    existingDialog.requestFocus();
                    return;
                }
                session.clearCommunicationDialog(existingDialog);
                existingDialog.dispose();
            }
            if (!session.coordinator().beginRawCapture()) {
                ResizableOptionPane.showMessageDialog(frame, "Live communication is available on a connected session before sensitive text is sent.",
                        "Live Communication", JOptionPane.INFORMATION_MESSAGE);
                return;
            }
            final RawCommunicationCaptureBuffer captureBuffer = session.coordinator().rawCommunicationCapture();
            LiveCommunicationDialog dialog = new LiveCommunicationDialog(
                    frame,
                    session.title(),
                    captureBuffer, fixedWidthFont());
            session.registerCommunicationDialog(dialog);
            dialog.addWindowListener(new WindowAdapter() {

                /**
                 * {@inheritDoc}
                 */
                @Override
                public void windowClosed(WindowEvent event) {
                    if (session.clearCommunicationDialog(dialog)) {
                        session.coordinator().endRawCapture();
                    }
                }
            });
            showSessionDialog(session, dialog);
        });
    }

    /**
     * Resets the reset mcp access state to its baseline behavior.
     */
    private void resetMcpAccess(JFrame frame) {
        log.info("Reset AI access requested from Help menu");
        mcpAccessControl.resetApprovals();
        mcpSessionRegistry.resetControlGrants();
        ResizableOptionPane.showMessageDialog(frame, "AI access approval has been reset. MCP clients must request access again.", "Reset AI Access", JOptionPane.INFORMATION_MESSAGE);
    }

    /**
     * Shows the show session diagnostics UI or diagnostic view.
     */
    private void showSessionDiagnostics(JFrame frame) {
        log.info("Session diagnostics requested");
        selectedSession().ifPresent(session -> showSessionDiagnostics(frame, session));
    }

    private void showSessionDiagnostics(Window frame, ActiveSessionNode session) {
        showSessionDialog(session,
                SessionInspector.create(frame, session.targetLabel(), session.coordinator().semanticStateSource(),
                        () -> sessionSftpBlocker(session),
                        () -> openInspectorSftp(frame, session, null),
                        directory -> openInspectorSftp(frame, session, directory), fixedWidthFont()));
    }

    private Optional<ServerNode> serverFor(Object target) {
        if (target instanceof ServerNode server && findNode(server) != null) return Optional.of(server);
        var node = target instanceof ActiveSessionNode active ? findNode(active) : null;
        if (node != null
                && node.getParent() instanceof DefaultMutableTreeNode parent && parent.getUserObject() instanceof ServerNode server) {
            return Optional.of(server);
        }
        return Optional.empty();
    }

    Optional<ServerNode> profileFor(Object target) {
        return serverFor(target).filter(server -> !server.isTemporary() && inventoryCurrent(server)
                && uniqueProfileRow(connectionNodeKey(server)).isPresent());
    }

    Optional<UserDiagnostic> sessionSftpBlocker(ActiveSessionNode session) {
        if (session == null || !sessionWorkspace.contains(session) || !session.coordinator().captureInputTarget().getAsBoolean()) {
            return Optional.of(UserDiagnostic.safe("Open SFTP", "Select a connected session, or reconnect the current session."));
        }
        var server = serverFor(session).filter(this::inventoryCurrent).orElse(null);
        var binding = session.coordinator().executionContext().binding().orElse(null);
        if (server == null || binding == null || !binding.routeName().isBlank() || binding.verifiedPath().size() != 1) {
            return Optional.of(UserDiagnostic.safe("Open SFTP", "Open a verified direct SSH session to use SFTP."));
        }
        var profile = server.profile();
        if (!binding.host().equalsIgnoreCase(profile.host()) || binding.port() != profile.port()
                || (!profile.username().isBlank() && !binding.account().equals(profile.username()))) {
            return Optional.of(UserDiagnostic.safe("Open SFTP", "The saved destination changed. Reconnect to that profile before using SFTP."));
        }
        return Optional.empty();
    }

    private void openInspectorSftp(Window frame, ActiveSessionNode session,
                                   SessionCurrentDirectory directory) {
        var blocker = sessionSftpBlocker(session);
        if (blocker.isPresent()) {
            configurationProblem(frame, "Open SFTP", "SFTP_TARGET_UNAVAILABLE", blocker.get().message());
            return;
        }
        var server = serverFor(session).orElseThrow();
        var reviewed = server.profile();
        BooleanSupplier live = session.coordinator().captureInputTarget();
        BooleanSupplier permitted = () -> live.getAsBoolean() && shutdown.acceptsSessions() && server.profile() == reviewed
                && sessionSftpBlocker(session).isEmpty();
        if (directory != null && !SftpTransferDialog.confirmDirectory(frame, session.targetLabel(), directory)) {
            return;
        }
        connectionParameters(frame, server, permitted)
                .filter(parameters -> permitted.getAsBoolean())
                .filter(parameters -> session.coordinator().executionContext().binding().filter(binding ->
                        binding.host().equalsIgnoreCase(parameters.host()) && binding.port() == parameters.port()
                                && binding.account().equals(parameters.username())).isPresent())
                .ifPresent(parameters -> {
                    var latest = reviewableSftpDirectory(session, parameters, permitted);
                    var target = sftpTarget(frame, session).orElseThrow();
                    sftpDialog(session.coordinator()::recordSftpTransferActivity)
                            .show(frame, parameters, latest.filter(candidate -> candidate.equals(directory)),
                                    () -> reviewableSftpDirectory(session, parameters, permitted), target,
                                    () -> sessionWorkspace.sessions().stream().sorted(java.util.Comparator.comparingLong(ActiveSessionNode::ordinal))
                                            .flatMap(candidate -> sftpTarget(frame, candidate).stream()).toList());
                });
    }

    private Optional<SftpSessionTarget> sftpTarget(Window frame, ActiveSessionNode session) {
        if (sessionSftpBlocker(session).isPresent()) return Optional.empty();
        var server = serverFor(session).orElseThrow();
        var profile = server.profile();
        var attempt = session.coordinator().captureInputTarget();
        var fingerprint = session.coordinator().executionContext().binding().orElseThrow()
                .verifiedPath().getLast().hostKeyFingerprint();
        var activityAttempt = session.coordinator().verifiedSftpAttempt();
        BooleanSupplier current = () -> attempt.getAsBoolean() && shutdown.acceptsSessions() && server.profile() == profile
                && sessionSftpBlocker(session).isEmpty();
        return Optional.of(new SftpSessionTarget(session.id(), session.targetLabel(), current, owner ->
                connectionParameters(frame, server, current)
                        .filter(parameters -> current.getAsBoolean()
                                && session.coordinator().executionContext().binding().filter(binding ->
                                        binding.host().equalsIgnoreCase(parameters.host()) && binding.port() == parameters.port()
                                                && binding.account().equals(parameters.username())).isPresent())
                        .map(parameters -> new SftpEndpoint.Remote(parameters, fingerprint)),
                remote -> reviewableSftpDirectory(session, remote.parameters(), current),
                session.coordinator()::recordSftpTransferActivity, sftpAppearance(server), fingerprint,
                () -> mcpSessionRegistry.captureSftpActivity(session.id(), session.coordinator(), activityAttempt)));
    }

    private SftpPaneAppearance sftpAppearance(ServerNode server) {
        var own = server.profile().terminalPreferences();
        return SftpAppearances.profile(own.borderColor(), own.borderSize(), displayedEnvironment(server));
    }

    private void showConnectionProbes(JFrame frame) {
        var server = selectedUserObject().flatMap(this::profileFor).orElse(null);
        if (server == null) {
            ResizableOptionPane.showMessageDialog(frame, "Select a saved profile or one of its sessions.",
                    "Connection Probes", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        var source = server;
        var reviewed = source.profile();
        var target = new HumanProbeDialog.Target(connectionNodeKey(source).externalForm(), reviewed.host(),
                reviewed.port(), reviewed.username());
        HumanProbeDialog.show(frame, target, probeExecutor, probeHistory, () -> connectionParameters(frame, source),
                () -> shutdown.acceptsSessions() && findNode(source) != null && source.profile() == reviewed);
    }

    private void showCanaryProbes(JFrame frame) {
        CanaryProbeDialog.show(frame, ConnectionInventory.capture(rootTreeNode), selected ->
                ConnectionInventory.resolve(rootTreeNode, selected).flatMap(node -> {
                    var server = (ServerNode) node.getUserObject();
                    var profile = server.profile();
                    var effective = effectiveSettings(server);
                    var pin = probeHostFingerprint(profile);
                    if (profile.username().isBlank() || pin.isEmpty()) {
                        return Optional.empty();
                    }
                    var destination = new HumanProbeDialog.Target(selected.key().externalForm(), profile.host(),
                            profile.port(), profile.username());
                    var target = new CanaryProbeRun.Target(destination, selected.name(), pin.orElseThrow());
                    return Optional.of(new CanaryProbeDialog.Reviewed(target, () -> shutdown.acceptsSessions()
                            && ConnectionInventory.resolve(rootTreeNode, selected).filter(current -> current == node).isPresent()
                            && server.profile() == profile && effectiveSettings(server).equals(effective)
                            && probeHostFingerprint(profile).equals(pin), permitted -> connectionParameters(frame, server, permitted)));
                }), probeExecutor);
    }

    private Optional<String> probeHostFingerprint(SavedServerProfile profile) {
        try {
            return knownHosts.find(profile.host(), profile.port()).map(pin -> pin.keyDetails().fingerprint());
        } catch (IOException | RuntimeException unavailable) {
            return Optional.empty();
        }
    }

    private void showNamedTunnels(JFrame frame) {
        var server = selectedUserObject().flatMap(this::profileFor).orElse(null);
        if (server == null) {
            NamedForwardingDialog.show(frame, namedForwarding, "", "", List.of(), Optional::empty, () -> false);
            return;
        }
        var reviewed = server.profile();
        var rules = reviewed.portForwardingRules().stream()
                .map(rule -> new cz.auderis.audatty.ssh.SshPortForwardingRule(rule.name(), toSshPortForwardingKind(rule.kind()),
                        rule.enabled(), rule.bindHost(), rule.bindPort(), rule.targetHost(), rule.targetPort())).toList();
        BooleanSupplier current = () -> shutdown.acceptsSessions() && findNode(server) != null && server.profile() == reviewed;
        NamedForwardingDialog.show(frame, namedForwarding, connectionNodeKey(server).externalForm(),
                reviewed.username() + "@" + reviewed.host() + ":" + reviewed.port(), rules,
                () -> connectionParameters(frame, server, current), current);
    }

    private static void showSessionDialog(ActiveSessionNode session, JDialog dialog) {
        trackSessionDialog(session, dialog);
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        dialog.setModal(false);
        dialog.setVisible(true);
    }

    private void showSessionFailure(Window frame, ActiveSessionNode session, UserDiagnostic diagnostic) {
        if (!sessionWorkspace.contains(session) || !shutdown.acceptsSessions()) return;
        var window = new JDialog(frame, session.displayLabel() + " · " + diagnostic.title());
        var message = new javax.swing.JTextArea(session.targetLabel() + "\n\n" + diagnostic.message(), 5, 44);
        message.setEditable(false);
        message.setLineWrap(true);
        message.setWrapStyleWord(true);
        message.setCaretPosition(0);
        var actions = new javax.swing.JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.TRAILING));
        var reveal = new javax.swing.JButton("Show affected session");
        reveal.addActionListener(event -> {
            if (findSessionById(session.id()).filter(current -> current == session).isPresent() && activateSession(session, true)) {
                window.dispose();
            }
        });
        var dismiss = new javax.swing.JButton("Dismiss");
        dismiss.addActionListener(event -> window.dispose());
        actions.add(reveal);
        actions.add(dismiss);
        window.add(new JScrollPane(message), java.awt.BorderLayout.CENTER);
        window.add(actions, java.awt.BorderLayout.SOUTH);
        window.setAutoRequestFocus(session.terminalPanel().isFocusOwner());
        window.pack();
        window.setLocationRelativeTo(frame);
        log.warn("Session notification sessionId={} label={}. {}", session.id(), session.displayLabel(), diagnostic.safeLogMessage());
        showSessionDialog(session, window);
    }

    private static void trackSessionDialog(ActiveSessionNode session, JDialog dialog) {
        session.trackDialog(dialog);
        dialog.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent event) {
                session.untrackDialog(dialog);
            }
        });
    }

    private static void showSessionPrompt(ActiveSessionNode session, JDialog dialog) {
        session.trackDialog(dialog);
        try {
            dialog.setVisible(true);
        } finally {
            session.untrackDialog(dialog);
            dialog.dispose();
        }
    }

    /**
     * Coordinates the send sensitive text helper behavior for the surrounding workflow.
     */
    private void showServerSnippet(JFrame frame, ActiveSessionNode session, ServerSnippets.Task initial) {
        var current = session.coordinator().captureInputTarget();
        if (!current.getAsBoolean()) {
            configurationProblem(frame, "Review server snippet", "SESSION_NOT_CONNECTED", "Connect the target session and try again.");
            return;
        }
        try {
            String script = ServerSnippetDialog.choose(frame, session.targetLabel(), initial,
                    session.coordinator().shellTimeoutSettings());
            if (script != null) showCommandEditor(frame, session, current, script);
        } catch (IOException failure) {
            String message = failure.getClass() == IOException.class ? failure.getMessage()
                    : "Check that the .pub file is readable, then try again.";
            configurationProblem(frame, "Review server snippet", "SNIPPET_UNAVAILABLE", message);
        }
    }

    /**
     * Coordinates the refresh action state helper behavior for the surrounding workflow.
     */
    void refreshActionState() {
        refreshAttentionActions();
        sessionWorkspace.sessions().stream().filter(session -> session.view().isShowing()).forEach(session -> session.view().refreshTools());
        if (terminalFullScreenAction != null) {
            terminalFullScreenAction.setEnabled(canToggleTerminalFullScreen(mainFrame, selectedSession().orElse(null)));
        }
        if (connectAction == null || !shutdown.acceptsSessions()) {
            if (connectAction != null) {
                for (Action action : List.of(connectAction, disconnectAction, reconnectAction, closeSessionAction,
                        copyAction, captureAction, commandHistoryAction, pasteAction, findAction, commandEditorAction, inputSequencesAction,
                        sessionDiagnosticsAction, incidentEvidenceAction, specialKeyModeAction, presentationModeAction, addGroupAction,
                        addServerAction, duplicateNodeAction, moveUpAction, moveDownAction, deleteNodeAction,
                        liveCommunicationAction, openProfileAction, editProfileAction, sftpAction, removeProfileAction, detachSessionAction,
                        serverSnippetsAction, holdShellAction)) {
                    action.setEnabled(false);
                }
            }
            return;
        }
        Optional<ActiveSessionNode> selectedSession = selectedSession();
        detachSessionAction.setEnabled(selectedSession.isPresent());
        boolean savedProfile = selectedUserObject().filter(ServerNode.class::isInstance).flatMap(this::profileFor).isPresent();
        openProfileAction.setEnabled(savedProfile);
        editProfileAction.setEnabled(savedProfile);
        removeProfileAction.setEnabled(savedProfile && selectedUserObject().orElse(null) instanceof ServerNode server && server.persisted());
        var sftpBlocker = sessionSftpBlocker(selectedSession.orElse(null));
        sftpAction.setEnabled(sftpBlocker.isEmpty());
        sftpAction.putValue(Action.SHORT_DESCRIPTION, sftpBlocker.map(UserDiagnostic::message).orElse("Transfer files for this session."));
        boolean hasSelectedSession = selectedSession.isPresent();
        disconnectAction.setEnabled(selectedSession.map(session -> session.coordinator().canDisconnect())
                                                   .orElse(false));
        reconnectAction.setEnabled(selectedSession.map(session -> session.coordinator().canReconnect())
                                                  .orElse(false));
        closeSessionAction.setEnabled(hasSelectedSession);
        copyAction.setEnabled(hasSelectedSession);
        captureAction.setEnabled(hasSelectedSession);
        commandHistoryAction.setEnabled(hasSelectedSession);
        pasteAction.setEnabled(selectedSession.map(session -> session.coordinator().captureInputTarget().getAsBoolean()).orElse(false));
        findAction.setEnabled(hasSelectedSession);
        commandEditorAction.setEnabled(hasSelectedSession);
        inputSequencesAction.setEnabled(hasSelectedSession);
        serverSnippetsAction.setEnabled(selectedSession.map(session -> session.coordinator().captureInputTarget().getAsBoolean())
                .orElse(false));
        holdShellAction.setEnabled(selectedSession.map(session -> session.coordinator().canHoldShell()).orElse(false));
        sessionDiagnosticsAction.setEnabled(hasSelectedSession);
        incidentEvidenceAction.setEnabled(hasSelectedSession);
        specialKeyModeAction.setEnabled(hasSelectedSession);
        presentationModeAction.setEnabled(hasSelectedSession || PresentationWindow.isPresenting());
        if (liveCommunicationAction != null) {
            liveCommunicationAction.setEnabled(hasSelectedSession);
        }
        specialKeyModeAction.putValue(Action.SELECTED_KEY, selectedSession.map(session -> session.terminalPanel().specialKeysSentToServer())
                                                                          .orElse(false));
        presentationModeAction.putValue(Action.SELECTED_KEY, PresentationWindow.isPresenting());
        refreshConnectionEditingActions();
    }

    private void refreshConnectionEditingActions() {
        boolean canEdit = shutdown.acceptsSessions() && (shellPanel == null || shellPanel.chromeVisibility().manager());
        boolean hasEditableGroup = canEdit && selectedGroupTreeNode().isPresent();
        addGroupAction.setEnabled(hasEditableGroup);
        addServerAction.setEnabled(hasEditableGroup);
        Object row = selectedUserObject().orElse(null);
        boolean virtualCopy = row instanceof ServerNode server && canCopyVirtualProfile(server);
        duplicateNodeAction.putValue(Action.NAME, virtualCopy ? "Copy to Local Profile…" : "Duplicate");
        duplicateNodeAction.setEnabled(canEdit && selectedTreeNode().filter(node -> !isProtectedRootNode(node))
                                                         .filter(node -> !(node.getUserObject() instanceof ActiveSessionNode))
                                                         .filter(node -> !(node.getUserObject() instanceof GroupNode groupNode) || groupNode.persisted())
                                                         .filter(node -> !(node.getUserObject() instanceof ServerNode serverNode) || serverNode.persisted() || virtualCopy)
                                                         .isPresent());
        moveUpAction.setEnabled(canEdit && canMoveSelectedNode(-1));
        moveDownAction.setEnabled(canEdit && canMoveSelectedNode(1));
        deleteNodeAction.putValue(Action.NAME, row instanceof ActiveSessionNode ? "Close Session…"
                : row instanceof GroupNode ? "Remove Group…" : "Remove Profile…");
        deleteNodeAction.setEnabled(canEdit && switch (row) {
            case ActiveSessionNode session -> !session.isRetiring();
            case ServerNode server -> server.persisted() && !pendingProfileRemovals.contains(server);
            case GroupNode group -> group.persisted() && selectedTreeNode().filter(node -> !isProtectedRootNode(node)).isPresent();
            case null, default -> false;
        });
    }

    /**
     * Returns whether can move selected node is true for the current state.
     */
    private boolean canMoveSelectedNode(int direction) {
        return selectedTreeNode().filter(node -> !isProtectedRootNode(node))
                                 .filter(node -> !(node.getUserObject() instanceof ActiveSessionNode))
                                 .filter(node -> !(node.getUserObject() instanceof GroupNode groupNode) || groupNode.persisted())
                                 .filter(node -> !(node.getUserObject() instanceof ServerNode serverNode) || serverNode.persisted())
                                 .map(node -> {
                                     DefaultMutableTreeNode parent = (DefaultMutableTreeNode) node.getParent();
                                     if (parent == null) {
                                         return false;
                                     }
                                     int targetIndex = parent.getIndex(node) + direction;
                                     return targetIndex >= 0 && targetIndex < parent.getChildCount();
                                 })
                                 .orElse(false);
    }

    /**
     * Updates the update status state from the latest inputs.
     */
    private void updateStatus(ActiveSessionNode session) {
        updateKeyboardCue(session);
        var state = session.status().connectionState();
        String connection = switch (state) {
            case CONNECTED -> "Connected";
            case CONNECTING -> "Connecting…";
            case DISCONNECTING -> "Disconnecting…";
            case DISCONNECTED -> "Disconnected";
            case FAILED -> "Connection failed";
        };
        var icon = switch (state) {
            case CONNECTED -> cz.auderis.audatty.app.gui.WorkspaceIcon.READY;
            case CONNECTING, DISCONNECTING -> cz.auderis.audatty.app.gui.WorkspaceIcon.WAITING;
            case FAILED -> cz.auderis.audatty.app.gui.WorkspaceIcon.ERROR;
            case DISCONNECTED -> cz.auderis.audatty.app.gui.WorkspaceIcon.INACTIVE;
        };
        String keyMode = session.terminalPanel().specialKeysSentToServer() ? "Keys to shell" : "Keys to Audatty";
        boolean signals = !session.coordinator().semanticStateSource().snapshot().discrepancies().isEmpty();
        String text = connection
                + (session.status().alternateScreen() ? "  ·  Alternate screen" : "")
                + "  ·  " + keyMode
                + (signals ? "  ·  Inspect session" : "");
        String timeout = session.shellTimeoutDiagnostic();
        if (!timeout.isBlank()) text = timeout;
        String details = session.status().displayText() + " | " + session.coordinator().executionContext().statusText();
        if (session.armedTmuxPanes() > 0) details += " | " + ShellTimeout.describeArmed(session.armedTmuxPanes());
        statusBarPanel.setStatus(text, timeout.isBlank() ? icon : WorkspaceIcon.WAITING, timeout.isBlank() ? details : timeout);
    }


    private ExecutionContext.Environment localEnvironment(ServerNode server) {
        if (!server.persisted() && "internal".equals(server.sourceId())) {
            return ExecutionContext.Environment.UNSPECIFIED;
        }
        return LocalEnvironmentSettings.read(connectionNodeKey(server).externalForm());
    }

    private ExecutionContext.Environment displayedEnvironment(ServerNode server) {
        if (server.displayedEnvironment() == null) server.displayedEnvironment(localEnvironment(server));
        return server.displayedEnvironment();
    }

    private void chooseEnvironment(JFrame frame) {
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
            treeModel.nodeChanged(node);
            activeSessions(node).forEach(session -> {
                session.coordinator().setEnvironment(environment);
                refreshInputWindows(session);
                session.view().setAppearance(session.appearance());
                PresentationWindow.updateSourceAppearance(session.terminalPanel(), session.appearance());
                var row = findNode(session);
                if (row != null) treeModel.nodeChanged(row);
                if (sessionWorkspace.owner() == session) updateStatus(session);
            });
        }
    }

    private void refreshInputWindows(ActiveSessionNode session) {
        session.view().refreshTools();
        if (commandEditorDialog != null) commandEditorDialog.refreshTarget();
        if (inputSequenceDialog != null) inputSequenceDialog.refreshTarget();
        session.forEachDialog(dialog -> {
            if (dialog instanceof CommandEditorDialog editor && editor != commandEditorDialog) editor.refreshTarget();
        });
    }

    private void installSessionTools(ActiveSessionNode session) {
        var view = session.view();
        var watch = session.coordinator().attentionWatch();
        watch.onChanged(() -> {
            var row = findNode(session);
            if (row != null) treeModel.nodeChanged(row);
            view.refreshTools();
            refreshAttentionActions();
        });
        session.terminalPanel().addFocusStateListener(watch::foreground);
        session.coordinator().onAttentionAlert(alert -> showSessionAttention(session, alert));
        BooleanSupplier available = () -> shutdown.acceptsSessions() && sessionWorkspace.contains(session) && !session.isRetiring();
        view.setTools(List.of(
                new SessionTerminalView.Tool("Reconnect", "Ctrl+Shift+R", WorkspaceIcon.RECONNECT,
                        () -> available.getAsBoolean() && session.coordinator().canReconnect(), () -> reconnectSession(session, available)),
                new SessionTerminalView.Tool("Disconnect", "Ctrl+Shift+D", WorkspaceIcon.DISCONNECT,
                        () -> available.getAsBoolean() && session.coordinator().canDisconnect(), session.coordinator()::disconnect),
                new SessionTerminalView.Tool("Open SFTP", "Ctrl+Shift+S", WorkspaceIcon.FILES,
                        () -> available.getAsBoolean() && sessionSftpBlocker(session).isEmpty(),
                        () -> openInspectorSftp(windowFor(session), session, null)),
                new SessionTerminalView.Tool("Command Editor", "Ctrl+Shift+E", WorkspaceIcon.EDIT, available,
                        () -> showSessionCommandEditor(session)),
                new SessionTerminalView.Tool("Input Sequences", "Ctrl+Shift+U", WorkspaceIcon.KEY,
                        () -> available.getAsBoolean() && session.coordinator().captureInputTarget().getAsBoolean(),
                        () -> showInputSequences(mainFrame, session)),
                new SessionTerminalView.Tool("Session Inspector", "Ctrl+Shift+I", WorkspaceIcon.INSPECT, available,
                        () -> showSessionDiagnostics(windowFor(session), session)),
                new SessionTerminalView.Tool("Hold Shell", "", WorkspaceIcon.ALARM,
                        () -> available.getAsBoolean() && session.coordinator().canHoldShell(), session.coordinator()::holdShell),
                new SessionTerminalView.Tool("Notify me", "", WorkspaceIcon.NOTIFICATION,
                        () -> available.getAsBoolean() && canArmAttention(session), () -> toggleSessionAttention(session), watch::armed),
                new SessionTerminalView.Tool("Move Session Between Windows", "Ctrl+Shift+B", WorkspaceIcon.MOVE_WINDOW,
                        () -> available.getAsBoolean() && canMoveSession(session), () -> {
                            if (sessionWorkspace.detachedWindow(session).isPresent()) reattachSession(session, true);
                            else detachSession(session, null, true);
                        }),
                new SessionTerminalView.Tool("Close Session", "Ctrl+Shift+W", WorkspaceIcon.CLOSE, available,
                        () -> requestCloseSession(windowFor(session), session))));
        view.setToolsVisible(shellPanel.chromeVisibility().sessionToolbar());
    }

    private boolean canArmAttention(ActiveSessionNode session) {
        return !session.isRetiring()
                && session.status().connectionState() == cz.auderis.audatty.ssh.SshConnectionState.CONNECTED;
    }

    private void refreshAttentionActions() {
        if (sessionAttentionAction == null) return;
        var selected = selectedSession();
        sessionAttentionAction.setEnabled(selected.filter(this::canArmAttention).isPresent());
        sessionAttentionAction.putValue(Action.SELECTED_KEY,
                selected.map(session -> session.coordinator().attentionWatch().armed()).orElse(false));
        sessionAttentionSettingsAction.setEnabled(selected.isPresent());
        if (desktopSudoSetup != null) {
            desktopSudoSetup.setEnabled(selected.filter(this::canArmAttention).filter(session ->
                    session.coordinator().executionContext().binding().isPresent()
                            && session.coordinator().desktopSudo().isEmpty()).isPresent());
            desktopSudoReview.setEnabled(selected.flatMap(session -> session.coordinator().desktopSudo())
                    .flatMap(approval -> approval.pendingRequest()).isPresent());
            desktopSudoStop.setEnabled(selected.flatMap(session -> session.coordinator().desktopSudo()).isPresent());
        }
    }

    private cz.auderis.audatty.settings.SessionAttentionSettings attentionSettings(ActiveSessionNode session) {
        var override = session.notificationOverride();
        return override == null ? settings.systemPreferences().sessionAttention() : override;
    }

    private void toggleSessionAttention(ActiveSessionNode session) {
        if (!canArmAttention(session)) return;
        var watch = session.coordinator().attentionWatch();
        watch.settings(attentionSettings(session));
        watch.foreground(session.terminalPanel().isFocusOwner());
        watch.arm(!watch.armed());
    }

    private void editSessionAttention(ActiveSessionNode session) {
        cz.auderis.audatty.app.gui.config.SessionAttentionSettingsDialog.show(windowFor(session), attentionSettings(session))
                .ifPresent(value -> {
                    session.notificationOverride(value);
                    session.coordinator().attentionWatch().settings(value);
                });
    }

    private void editAttentionDefaults(JFrame frame) {
        cz.auderis.audatty.app.gui.config.SessionAttentionSettingsDialog.show(frame, settings.systemPreferences().sessionAttention())
                .ifPresent(value -> savePreferences(frame, settings, currentUiLayoutSettings(frame),
                        settings.withSystemPreferences(settings.systemPreferences().withSessionAttention(value))));
    }

    private void showSessionAttention(ActiveSessionNode session,
                                      cz.auderis.audatty.app.session.SessionAttentionWatch.Alert alert) {
        if (!sessionWorkspace.contains(session) || session.isRetiring()) return;
        if (alert.settings().flash() && com.sun.jna.Platform.isWindows()) {
            try {
                cz.auderis.audatty.app.gui.mcp.WindowsTaskbarAttention.pulse(mainFrame);
            } catch (RuntimeException | LinkageError failure) {
                statusBarPanel.setStatusText(OperationDiagnostics.report(log, "Flash session notification",
                        "SESSION_FLASH_UNAVAILABLE", "Windows taskbar flashing is unavailable. Look for the marked session in Connections."));
            }
        }
        if (alert.settings().sound()) sessionAttentionSound.play(statusBarPanel::setStatusText);
    }

    private void setUpDesktopSudo(ActiveSessionNode session) {
        var origin = session.coordinator().executionContext().binding().orElse(null);
        if (origin == null) return;
        var owner = windowFor(session);
        var current = session.coordinator().captureInputTarget();
        int choice = ResizableOptionPane.showConfirmDialog(owner,
                "Start a temporary sudo companion for " + origin.account() + "@" + origin.host() + ":" + origin.port()
                        + "?\nThe next step reviews the activation snippet for Bash or Zsh.",
                "Set Up Desktop Sudo", JOptionPane.OK_CANCEL_OPTION);
        if (choice != JOptionPane.OK_OPTION || !current.getAsBoolean()) return;
        var activation = cz.auderis.audatty.ssh.SshSudoCompanion.Activation.create();
        session.coordinator().enableDesktopSudo(activation,
                () -> session.coordinator().desktopSudo().ifPresent(approval -> {
                    String script = ServerSnippets.desktopSudoActivation(activation);
                    boolean activate = current.getAsBoolean() && approval.available()
                            && cz.auderis.audatty.app.gui.dialog.SudoApprovalDialog.reviewActivation(
                                    owner, session.displayLabel(), origin, script);
                    if (!activate || !current.getAsBoolean() || !approval.available()
                            || !session.coordinator().submitEditorText(script, true)) {
                        approval.close();
                        refreshSudoAttention(session);
                    }
                }),
                () -> refreshSudoAttention(session), this::reportDesktopSudo);
    }

    private void refreshSudoAttention(ActiveSessionNode session) {
        var row = findNode(session);
        if (row != null) treeModel.nodeChanged(row);
        refreshAttentionActions();
        if (session.coordinator().desktopSudo().flatMap(approval -> approval.pendingRequest()).isPresent()) {
            statusBarPanel.setStatusText("Sudo approval pending for " + session.displayLabel() + ". Select the session and choose Terminal → Review Sudo Request.");
        }
    }

    private void reportDesktopSudo(String code) {
        String guidance = switch (code) {
            case "SUDO_CHANNEL_UNAVAILABLE" -> "Desktop sudo could not start. Check Python 3, permissions on your home directory, and SSH session limits, or use terminal sudo.";
            case "SUDO_DELIVERY_UNCERTAIN" -> "Desktop sudo could not confirm delivery. Check the originating terminal before invoking sudo again.";
            case "SUDO_REQUEST_EXPIRED" -> "The sudo request expired. Invoke sudo again in the intended terminal.";
            case "SUDO_RESPONSE_REJECTED" -> "The sudo response was rejected. Invoke sudo again and enter a single-line password.";
            default -> "The desktop sudo channel closed. Set it up again or use terminal sudo.";
        };
        statusBarPanel.setStatusText(OperationDiagnostics.report(log, "Desktop sudo approval", code, guidance));
    }

    private void reviewDesktopSudo(ActiveSessionNode session) {
        var approval = session.coordinator().desktopSudo().orElse(null);
        if (approval == null) return;
        var request = approval.pendingRequest().orElse(null);
        if (request == null) return;
        var owner = windowFor(session);
        var entries = effectiveSequences(session).stream().filter(choice -> choice.entry().sensitive()).toList();
        int choice = cz.auderis.audatty.app.gui.dialog.SudoApprovalDialog.choose(
                owner, session.displayLabel(), approval.binding(), !entries.isEmpty());
        if (!approval.current(request)) {
            reportDesktopSudo("SUDO_REQUEST_EXPIRED");
            return;
        }
        if (choice == 0) {
            var binding = approval.binding();
            approval.resolve(request, SensitiveTextDialog.promptPassword(owner, "Desktop Sudo Password",
                    "Send once to " + binding.account() + "@" + binding.host() + ":" + binding.port()).orElse(null));
        } else if (choice == 1 && !entries.isEmpty()) {
            var chosen = JOptionPane.showInputDialog(owner, "Choose the saved value for this request.",
                    "Desktop Sudo Vault Entry", JOptionPane.QUESTION_MESSAGE, null, entries.toArray(), null);
            char[] value = chosen instanceof InputSequenceDialog.Choice entry
                    && approval.current(request) && VaultAccessDialog.unlock(owner, sensitiveTextVault)
                    && approval.current(request) && entry.remainsIn(effectiveSequences(session))
                    ? sensitiveTextVault.recall(entry.entry().vaultId()).orElse(null) : null;
            approval.resolve(request, value);
        } else {
            approval.resolve(request, null);
        }
    }

    private Optional<Object> selectedUserObject() {
        return selectedTreeNode().map(DefaultMutableTreeNode::getUserObject);
    }

    private void showConnectionInventory(JFrame frame) {
        try {
            ConnectionInventoryDialog.show(frame, new ConnectionInventoryDialog.Actions(
                () -> captureOrganizationInventory(frame),
                result -> revealInventoryResult(frame, result),
                result -> ConnectionInventory.resolve(rootTreeNode, result).isPresent()
                        && openSavedConnection(frame, new ConnectionOpenIntent(result.key())).isPresent(),
                () -> settings.configurationTree().organization().tags(),
                (results, dialog) -> editConnectionTags(frame, dialog, results, Set.of()),
                dialog -> manageConnectionTags(frame, dialog),
                () -> settings.configurationTree().organization().views(),
                (dialog, criteria) -> {
                    var organization = settings.configurationTree().organization();
                    var rows = ConnectionInventory.capture(rootTreeNode).search("");
                    var sources = rows.stream().map(result -> result.key().sourceId()).collect(java.util.stream.Collectors.toSet());
                    var groupPaths = inventoryGroupPaths();
                    return InventoryViewDialog.edit(dialog, criteria, organization, organization.views(), sources, groupPaths);
                },
                (dialog, views) -> saveConnectionViews(frame, dialog, views),
                result -> inventoryOpenBlocker(result.key().sourceId())));
        } catch (IllegalArgumentException failure) {
            configurationProblem(frame, "Read inventory", "INVALID_INVENTORY_CONFIGURATION",
                    "Find Saved Connections could not load the inventory filters. Check the saved tag relationships in Audatty settings and try again.");
        }
    }

    private ConnectionInventory captureOrganizationInventory(Component owner) {
        var external = new java.util.HashMap<ConnectionNodeKey, ServerNode.FileInventoryTarget>();
        for (var server : configurationServers()) {
            if (server.inventoryTarget() != null) {
                external.put(connectionNodeKey(server), server.inventoryTarget());
            }
        }
        var inventory = ConnectionInventory.capture(rootTreeNode, settings.configurationTree().organization());
        try {
            return runWithProgress(owner, "Read Inventory", "Reading profile classifications…",
                    () -> inventory.withFacets(key -> inventoryFacets(key, external.get(key))));
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
        } catch (java.util.concurrent.ExecutionException failure) {
            configurationProblem(owner, "Read inventory", "PROFILE_FACETS_UNAVAILABLE",
                    "Profile classifications could not be read. Reopen Find Saved Connections to try again.");
        }
        return inventory;
    }

    private static InventoryFacets inventoryFacets(ConnectionNodeKey key, ServerNode.FileInventoryTarget target) {
        var environment = InventoryFacet.Environment.valueOf(LocalEnvironmentSettings.read(key.externalForm()).name());
        return target == null
                ? InventoryFacets.fromSource(java.util.Map.of(), Set.of(), InventoryFacets.Freshness.UNKNOWN, environment)
                : InventoryFacets.fromSource(target.sourceProfile().facets(), target.sourceProfile().invalidFacets(),
                        target.state() == FileInventorySources.State.FRESH ? InventoryFacets.Freshness.FRESH
                                : InventoryFacets.Freshness.STALE, environment);
    }

    private java.util.Map<GroupIdentity, String> inventoryGroupPaths() {
        var groups = new LinkedHashMap<GroupIdentity, String>();
        var nodes = rootTreeNode.preorderEnumeration();
        while (nodes.hasMoreElements()) {
            var node = (DefaultMutableTreeNode) nodes.nextElement();
            if (node.getUserObject() instanceof GroupNode group) {
                var path = java.util.Arrays.stream(node.getPath()).map(DefaultMutableTreeNode.class::cast)
                        .map(DefaultMutableTreeNode::getUserObject).filter(GroupNode.class::isInstance)
                        .map(GroupNode.class::cast).map(GroupNode::name)
                        .collect(java.util.stream.Collectors.joining(" / "));
                groups.put(groupIdentity(group), path);
            }
        }
        return groups;
    }

    private boolean saveConnectionViews(JFrame frame, Component owner, ViewOrganization views) {
        var base = settings;
        try {
            var organization = base.configurationTree().organization().withViews(views);
            return commitConnectionEdit(frame, owner, base, base.configurationTree().withOrganization(organization), () -> {});
        } catch (IllegalArgumentException failure) {
            configurationProblem(owner, "Save inventory view", "INVALID_INVENTORY_REFERENCES",
                    "Review and repair missing tag or predicate references, then save again.");
            return false;
        }
    }

    private void manageTagRelationships(JFrame frame) {
        var base = settings;
        var organization = base.configurationTree().organization();
        try {
            var inventory = captureOrganizationInventory(frame);
            var rows = inventory.search("").stream().filter(result -> !result.ambiguous()).map(ConnectionInventory.Result::row).toList();
            var queryMatches = new HashMap<String, Set<EffectiveConnectionExplanation.ProfileIdentity>>();
            var updated = TagRelationshipsDialog.edit(frame, organization, organization.views(), rows,
                    (query, row) -> queryMatches.computeIfAbsent(query.text(), text -> inventory.search(text).stream()
                            .map(ConnectionInventory.Result::identity).collect(java.util.stream.Collectors.toUnmodifiableSet()))
                            .contains(row.identity()));
            if (updated != null) {
                commitConnectionEdit(frame, frame, base,
                        base.configurationTree().withOrganization(organization.withViews(updated)), () -> {});
            }
        } catch (IllegalArgumentException failure) {
            configurationProblem(frame, "Tag relationships", "INVALID_TAG_RELATIONSHIP",
                    "Choose a different parent or repair references that would create a cycle.");
        }
    }

    private boolean revealInventoryResult(JFrame frame, ConnectionInventory.Result result) {
        var node = ConnectionInventory.resolve(rootTreeNode, result).orElse(null);
        if (node == null) {
            OperationDiagnostics.report(log, "Find saved connections", "PROFILE_NO_LONGER_CURRENT",
                    "That profile changed or is unavailable. Choose a current result.");
            return false;
        }
        return showEditor(frame, node);
    }

    private List<cz.auderis.audatty.settings.TagDefinition> tagsForTreeNode(DefaultMutableTreeNode node) {
        var organization = settings.configurationTree().organization();
        if (organization.tags().isEmpty()) {
            return List.of();
        }
        var userObject = node.getUserObject();
        var key = connectionNodeKey(userObject);
        if (organization != indexedOrganization) {
            tagMembership = organization.membershipIndex();
            indexedOrganization = organization;
        }
        Set<String> ids;
        if (userObject instanceof GroupNode) {
            ids = tagMembership.groupTags(new GroupIdentity(key.sourceId(), key.nodeId()));
        } else if (userObject instanceof ServerNode) {
            ids = tagMembership.profileTags(new EffectiveConnectionExplanation.ProfileIdentity(key.sourceId(), key.nodeId()));
        } else {
            return List.of();
        }
        return organization.tags().stream().filter(tag -> ids.contains(tag.id())).toList();
    }

    private void editSelectedConnectionTags(JFrame frame) {
        var selected = selectedTreeNode().orElse(null);
        if (selected != null && selected.getUserObject() instanceof GroupNode group) {
            var key = connectionNodeKey(group);
            editConnectionTags(frame, frame, List.of(),
                    Set.of(new GroupIdentity(key.sourceId(), key.nodeId())));
            return;
        }
        if (selected != null && selected.getUserObject() instanceof ServerNode server) {
            var key = connectionNodeKey(server);
            var profile = ConnectionInventory.capture(rootTreeNode).search("").stream()
                    .filter(result -> result.key().equals(key) && !result.ambiguous()).findFirst();
            if (profile.isPresent()) {
                editConnectionTags(frame, frame, List.of(profile.get()), Set.of());
                return;
            }
        }
        configurationProblem(frame, "Edit tags", "NO_SAVED_TARGET",
                "Select a saved profile or group in the connection tree, then choose Edit Selected Tags.");
    }

    private void copyTimeoutToTag(JFrame frame) {
        if (!canLeaveEditor()) return;
        var selected = selectedUserObject().orElse(null);
        var source = switch (selected) {
            case ServerNode server when !server.isTemporary() -> effectiveSettings(server).terminalPreferences().shellTimeout();
            case GroupNode group -> group.terminalPreferences().applyTo(ancestorTerminalPreferences(group)).shellTimeout();
            case null, default -> null;
        };
        if (source == null) {
            configurationProblem(frame, "Copy shell timeout", "NO_TIMEOUT_SOURCE",
                    "Select a saved profile or group to copy its effective Shell Timeout settings.");
            return;
        }
        var base = settings;
        var tags = base.configurationTree().organization().tags();
        if (tags.isEmpty()) {
            configurationProblem(frame, "Copy shell timeout", "NO_TAGS", "Create a tag and assign it to the destination profiles.");
            return;
        }
        var choices = new javax.swing.JComboBox<>(tags.stream().map(cz.auderis.audatty.settings.TagDefinition::label).toArray(String[]::new));
        Object[] select = {"Review Profiles", "Cancel"};
        if (ResizableOptionPane.showOptionDialog(frame, new Object[]{"Copy the selected profile or group’s Shell Timeout settings to profiles with this tag.", choices},
                "Copy Shell Timeout", JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, select, select[0]) != 0) return;
        if (settings != base) {
            configurationProblem(frame, "Copy shell timeout", "EDIT_STALE", "The configuration changed. Review the current settings and try again.");
            return;
        }
        var tag = tags.get(choices.getSelectedIndex());
        var memberships = base.configurationTree().organization().membershipIndex();
        var updated = new LinkedHashMap<ServerNode, SavedServerProfile>();
        var tree = base.configurationTree();
        for (var server : configurationServers()) {
            var key = connectionNodeKey(server);
            var identity = new EffectiveConnectionExplanation.ProfileIdentity(key.sourceId(), key.nodeId());
            if (!memberships.profileTags(identity).contains(tag.id()) || !isEditableVisualProfile(server)) continue;
            var previous = server.profile();
            var replacement = previous.withTerminalPreferences(previous.terminalPreferences().withShellTimeout(source));
            if (previous.equals(replacement)) continue;
            tree = server.persisted() ? GroupEdits.replaceProfile(tree, identity, previous, replacement)
                    : withImportedProfileOverlay(tree, server, replacement);
            updated.put(server, replacement);
        }
        if (updated.isEmpty()) {
            configurationProblem(frame, "Copy shell timeout", "NO_TIMEOUT_DESTINATIONS",
                    "Choose a tag with editable profiles whose Shell Timeout settings need to change.");
            return;
        }
        Object[] apply = {"Apply to " + updated.size() + (updated.size() == 1 ? " Profile" : " Profiles"), "Cancel"};
        var names = new javax.swing.JList<>(updated.values().stream().map(SavedServerProfile::name).toArray(String[]::new));
        names.setVisibleRowCount(Math.min(updated.size(), 8));
        if (ResizableOptionPane.showOptionDialog(frame,
                new Object[]{"Replace the Shell Timeout settings for these profiles?", new javax.swing.JScrollPane(names)},
                "Review Shell Timeout Changes", JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, apply, apply[1]) != 0) return;
        commitConnectionEdit(frame, frame, base, tree, () -> {
            updated.forEach((server, profile) -> {
                server.profile(profile);
                var node = findNode(server);
                if (node != null) treeModel.nodeChanged(node);
            });
            refreshOpenTerminalVisuals();
            showSelectedNode(frame);
        });
    }

    private void revealConnectionNode(DefaultMutableTreeNode node) {
        aliasTreeModel.reveal(node);
        var path = new TreePath(node.getPath());
        connectionTree.setSelectionPath(path);
        connectionTree.scrollPathToVisible(path);
    }

    private boolean editConnectionTags(JFrame frame, Component owner, List<ConnectionInventory.Result> results,
                                       Set<GroupIdentity> groups) {
        var base = settings;
        var organization = base.configurationTree().organization();
        if (organization.tags().isEmpty()) {
            configurationProblem(owner, "Edit tags", "NO_TAGS", "Create a tag using Manage Tags, then select the targets again.");
            return false;
        }
        var assignment = ConnectionTagDialog.assignment(owner, organization.tags(), results.size() + groups.size(),
                results.isEmpty() ? java.util.Map.of() : inventoryGroupPaths());
        if (assignment == null) {
            return false;
        }
        var profiles = results.stream().map(ConnectionInventory.Result::identity)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
        var eligible = ConnectionInventory.capture(rootTreeNode).availableProfiles();
        var selectedGroups = new HashSet<>(groups);
        selectedGroups.addAll(assignment.groups());
        try {
            var edited = organization.editMemberships(assignment.tagId(), profiles, selectedGroups, assignment.assign(),
                    eligible::contains, group -> uniqueGroupNode(group) != null);
            return commitConnectionEdit(frame, owner, base, base.configurationTree().withOrganization(edited), () -> {});
        } catch (IllegalArgumentException failure) {
            configurationProblem(owner, "Edit tags", "INVALID_TAG_TARGET",
                    "A selected target changed or is ambiguous. Refresh the inventory and select it again.");
            return false;
        }
    }

    private DefaultMutableTreeNode uniqueGroupNode(GroupIdentity identity) {
        var key = ConnectionNodeKey.group(identity.sourceId(), identity.groupId());
        var matches = java.util.Collections.list(rootTreeNode.preorderEnumeration()).stream()
                .filter(DefaultMutableTreeNode.class::isInstance).map(DefaultMutableTreeNode.class::cast)
                .filter(node -> node.getUserObject() instanceof GroupNode && key.equals(connectionNodeKey(node.getUserObject())))
                .limit(2).toList();
        return matches.size() == 1 ? matches.getFirst() : null;
    }

    private void manageConnectionTags(JFrame frame, Component owner) {
        TagManagerDialog.show(owner, () -> settings.configurationTree().organization(),
                (dialog, tag) -> editManagedTag(frame, dialog, tag),
                (dialog, tag) -> moveManagedTag(frame, dialog, tag),
                (dialog, tag) -> deleteManagedTag(frame, dialog, tag),
                tag -> createSequenceEditor(frame, tagSequenceLocation(tag.id())));
    }

    private String editManagedTag(JFrame frame, Component owner, cz.auderis.audatty.settings.TagDefinition tag) {
        var base = settings;
        var organization = base.configurationTree().organization();
        if (tag != null && !organization.tags().contains(tag)) return null;
        try {
            var updated = ConnectionTagDialog.edit(owner, tag);
            if (updated == null) return null;
            return commitConnectionEdit(frame, owner, base,
                    base.configurationTree().withOrganization(organization.withTag(updated)), () -> {}) ? updated.id() : null;
        } catch (IllegalArgumentException failure) {
            configurationProblem(owner, "Manage tags", "INVALID_TAG",
                    "Choose a unique tag name of 1 to 60 characters and try again.");
            return null;
        }
    }

    private void moveManagedTag(JFrame frame, Component owner, cz.auderis.audatty.settings.TagDefinition tag) {
        var base = settings;
        var organization = base.configurationTree().organization();
        if (!organization.tags().contains(tag)) return;
        try {
            var inventory = captureOrganizationInventory(frame);
            var rows = inventory.search("").stream().filter(result -> !result.ambiguous()).map(ConnectionInventory.Result::row).toList();
            var queryMatches = new HashMap<String, Set<EffectiveConnectionExplanation.ProfileIdentity>>();
            var updated = TagRelationshipsDialog.editParent(owner, organization, organization.views(), rows,
                    (query, row) -> queryMatches.computeIfAbsent(query.text(), text -> inventory.search(text).stream()
                            .map(ConnectionInventory.Result::identity).collect(java.util.stream.Collectors.toUnmodifiableSet()))
                            .contains(row.identity()), tag);
            if (updated != null) commitConnectionEdit(frame, owner, base,
                    base.configurationTree().withOrganization(organization.withViews(updated)), () -> {});
        } catch (IllegalArgumentException failure) {
            configurationProblem(owner, "Move tag", "INVALID_TAG_PARENT", "Choose a parent outside the selected tag’s descendants.");
        }
    }

    private void deleteManagedTag(JFrame frame, Component owner, cz.auderis.audatty.settings.TagDefinition tag) {
        var base = settings;
        var organization = base.configurationTree().organization();
        if (!organization.tags().contains(tag)) return;
        var scope = ScopedInputSequences.Scope.tag(tag.id());
        var question = base.configurationTree().inputSequenceCatalog().entries(scope).isEmpty()
                ? "Remove this tag from all profiles and groups?"
                : "Remove this tag and its input sequences from all profiles and groups?";
        var answer = ResizableOptionPane.showConfirmDialog(owner, question,
                "Delete Tag", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
        if (answer != JOptionPane.OK_OPTION) return;
        try {
            var repaired = TagRelationshipsDialog.repairRemoval(owner, organization, organization.views(), TagReference.Kind.TAG, tag.id());
            if (repaired != null) commitConnectionEdit(frame, owner, base,
                    base.configurationTree().withOrganization(organization.withViews(repaired).withoutTag(tag.id()))
                            .withoutInputSequences(scope), () -> {});
        } catch (IllegalArgumentException failure) {
            configurationProblem(owner, "Delete tag", "TAG_REFERENCES_UNRESOLVED", "Review and repair the references to this tag before deleting it.");
        }
    }

    private boolean commitConnectionEdit(JFrame frame, Component owner, ApplicationSettings base,
                                         ConfigurationTree tree, Runnable publish) {
        if (settings != base || !shutdown.acceptsSessions()) {
            configurationProblem(owner, "Save configuration", "EDIT_STALE",
                    "The configuration changed during review. Reopen the edit and review the current settings.");
            return false;
        }
        if (!connectionSettingsWritable(owner)) {
            return false;
        }
        var retiredValues = base.configurationTree().retiredSequenceValues(tree);
        if (!retiredValues.isEmpty() && sensitiveTextVault.exists()) {
            if (!VaultAccessDialog.unlock(owner, sensitiveTextVault)) return false;
            if (settings != base || !shutdown.acceptsSessions() || !connectionSettingsWritable(owner)) {
                configurationProblem(owner, "Save configuration", "EDIT_STALE",
                        "The configuration changed during vault unlock. Review the current settings and try again.");
                return false;
            }
        }
        var completion = new CompletableFuture<Void>();
        connectionSettingsWrite = completion;
        try {
            var candidate = base.withConfigurationTree(tree).withUiLayoutSettings(uiLayoutSettingsForPersistence(frame));
            var localServers = localServerNodes();
            var edit = new ConfigurationEdit(base, candidate);
            if (!runWithProgress(owner, "Save Configuration", "Saving connection settings…",
                    () -> edit.commit(base, settingsStore::save, () -> {}))) {
                return false;
            }
            settings = candidate;
            try {
                publish.run();
                publishMcpProfileAuthority();
                connectionTree.repaint();
            } catch (RuntimeException publicationFailure) {
                log.warn("Connection settings publication failed type={}", publicationFailure.getClass().getSimpleName());
                recoverConnectionPublication(owner, candidate, localServers);
            }
            if (inputSequenceDialog != null) inputSequenceDialog.refreshTarget();
            forgetRetiredSequenceValues(owner, retiredValues);
            log.info("Connection organization saved");
            return !connectionSettingsRecoveryFailed;
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            connectionSettingsRecoveryFailed = true;
            configurationProblem(owner, "Save configuration", "EDIT_INTERRUPTED",
                    "The save result could not be checked. Restart Audatty to reopen the saved configuration.");
            return false;
        } catch (java.util.concurrent.ExecutionException failure) {
            configurationProblem(owner, "Save configuration", "EDIT_WRITE_FAILED",
                    "The edit could not be saved. Check the Audatty profile directory and free disk space, then retry.");
            return false;
        } finally {
            connectionSettingsWrite = null;
            completion.complete(null);
        }
    }

    private void forgetRetiredSequenceValues(Component owner, Set<String> retiredValues) {
        for (String id : retiredValues) {
            try {
                SequenceVaultUpdates.forgetUnused(sensitiveTextVault, id, this::sequenceValueStillReferenced);
            } catch (IOException failure) {
                configurationProblem(owner, "Clean up input sequences", "UNUSED_VAULT_VALUE",
                        "Configuration was saved but an unused value could not be removed. Check the vault file and permissions.");
                return;
            }
        }
    }

    private boolean sequenceValueStillReferenced(String id) {
        if (connectionSettingsRecoveryFailed || settings.configurationTree().referencesSequenceValue(id)) return true;
        try {
            return settingsStore.load().configurationTree().referencesSequenceValue(id);
        } catch (IOException unreadable) {
            log.info("Unused vault value retained because persisted input sequence references could not be checked");
            return true;
        }
    }

    private static <T> T runWithProgress(Component owner, String title, String message, java.util.concurrent.Callable<T> operation)
            throws InterruptedException, java.util.concurrent.ExecutionException {
        var pane = new JOptionPane(message, JOptionPane.INFORMATION_MESSAGE,
                JOptionPane.DEFAULT_OPTION, null, new Object[0]);
        var progress = ResizableOptionPane.createDialog(pane, owner, title);
        progress.setDefaultCloseOperation(javax.swing.JDialog.DO_NOTHING_ON_CLOSE);
        var worker = new javax.swing.SwingWorker<T, Void>() {
            @Override protected T doInBackground() throws Exception {
                return operation.call();
            }

            @Override protected void done() {
                progress.dispose();
            }
        };
        worker.execute();
        progress.setVisible(true);
        return worker.get();
    }

    private boolean connectionSettingsWritable(Component owner) {
        try {
            requireConnectionSettingsWritable();
        } catch (IOException failure) {
            ResizableOptionPane.showMessageDialog(owner, failure.getMessage(), "Save settings", JOptionPane.WARNING_MESSAGE);
            return false;
        }
        return true;
    }

    private void requireConnectionSettingsWritable() throws IOException {
        if (connectionSettingsRecoveryFailed) {
            throw new IOException(OperationDiagnostics.report(log, "Save settings", "CONFIGURATION_RELOAD_REQUIRED",
                    "Restart Audatty to reload the saved connection configuration before making more changes."));
        }
        if (connectionSettingsWrite != null) {
            throw new IOException(OperationDiagnostics.report(log, "Save settings", "CONFIGURATION_WRITE_PENDING",
                    "Wait for the current settings save to finish, then try again."));
        }
    }

    private List<DefaultMutableTreeNode> localServerNodes() {
        return java.util.Collections.list(internalRootTreeNode.preorderEnumeration()).stream()
                .map(DefaultMutableTreeNode.class::cast)
                .filter(node -> node.getUserObject() instanceof ServerNode)
                .toList();
    }

    private void recoverConnectionPublication(Component owner, ApplicationSettings committed,
                                              List<DefaultMutableTreeNode> originalServers) {
        connectionSettingsRecoveryFailed = true;
        try {
            var localRoot = toTree(committed.rootGroup());
            var savedServers = new HashMap<SavedServerProfile, java.util.ArrayDeque<DefaultMutableTreeNode>>();
            for (DefaultMutableTreeNode node : originalServers) {
                var server = (ServerNode) node.getUserObject();
                if (server.persisted()) {
                    savedServers.computeIfAbsent(server.profile(), ignored -> new java.util.ArrayDeque<>()).add(node);
                } else {
                    localRoot.add(node);
                }
            }
            var nodes = java.util.Collections.list(localRoot.preorderEnumeration());
            for (var element : nodes) {
                var node = (DefaultMutableTreeNode) element;
                if (node.getUserObject() instanceof ServerNode server && server.persisted()) {
                    var originals = savedServers.get(server.profile());
                    if (originals != null && !originals.isEmpty()) {
                        var parent = (DefaultMutableTreeNode) node.getParent();
                        int index = parent.getIndex(node);
                        node.removeFromParent();
                        parent.insert(originals.removeFirst(), index);
                    }
                }
            }
            int index = rootTreeNode.getIndex(internalRootTreeNode);
            rootTreeNode.remove(index);
            rootTreeNode.insert(localRoot, index);
            internalRootTreeNode = localRoot;
            treeModel.nodeStructureChanged(rootTreeNode);
            var layout = committed.uiLayoutSettings();
            connectionManagerModel.restoreExpansion(connectionTree, layout.rememberConnectionTreeExpansion(), layout.expandedConnectionNodeKeys());
            var selection = connectionManagerModel.restoreSelection(connectionTree, layout.selectedConnectionNodeKey());
            connectionTree.scrollPathToVisible(selection);
            publishMcpProfileAuthority();
            connectionTree.repaint();
            connectionSettingsRecoveryFailed = false;
        } catch (RuntimeException reconciliationFailure) {
            log.warn("Connection tree recovery failed type={}", reconciliationFailure.getClass().getSimpleName());
            mcpSessionRegistry.replaceProfiles(java.util.Map.of());
        }
        if (connectionSettingsRecoveryFailed) {
            configurationProblem(owner, "Reload connection tree", "CONFIGURATION_RELOAD_REQUIRED",
                    "The edit was saved. Restart Audatty to reload the saved configuration before making more changes.");
        } else {
            configurationProblem(owner, "Reload connection tree", "CONFIGURATION_RELOADED",
                    "The edit was saved and the connection tree was reloaded. Check the current selection before continuing.");
        }
    }

    private static void configurationProblem(Component owner, String operation, String reason, String recovery) {
        ResizableOptionPane.showMessageDialog(owner, OperationDiagnostics.report(log, operation, reason, recovery),
                operation, JOptionPane.WARNING_MESSAGE);
    }

    private Optional<ConfigurationSourceSettings> configuredFileInventory() {
        var declarations = settings.configurationTree().sources().stream()
                .filter(source -> source.type() == ConfigurationSourceType.FILE_INVENTORY && source.enabled()).limit(2).toList();
        if (declarations.size() != 1) {
            if (declarations.size() > 1) {
                OperationDiagnostics.report(log, "File inventory", "MULTIPLE_FILE_INVENTORIES",
                        "Choose one file in Connections > File Inventory to replace the duplicate declarations.");
            }
            return Optional.empty();
        }
        var source = declarations.getFirst();
        try {
            if (Path.of(source.location()).isAbsolute() && FILE_INVENTORY_ID.equals(source.id())) {
                return Optional.of(source);
            }
        } catch (java.nio.file.InvalidPathException ignored) {
            // The operator can recover by choosing a new file.
        }
        OperationDiagnostics.report(log, "File inventory", "INVALID_FILE_INVENTORY_LOCATION",
                "Choose a readable file in Connection → File Inventory.");
        return Optional.empty();
    }

    private void showFileInventory(JFrame frame) {
        var active = configuredFileInventory();
        var details = active.map(source -> FileInventoryPanel.details(fileSources.current(source.id(), Path.of(source.location()))))
                .orElseGet(() -> new javax.swing.JTextArea("Choose a read-only Audatty inventory JSON file.", 4, 44));
        details.setEditable(false);
        Object[] choices = active.isPresent()
                ? new Object[] {"Refresh", "Choose File…", "Disable", "Close"}
                : new Object[] {"Choose File…", "Close"};
        int answer = ResizableOptionPane.showOptionDialog(frame, new javax.swing.JScrollPane(details), "File Inventory",
                JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, choices, choices[0]);
        if (answer < 0 || answer == choices.length - 1) {
            return;
        }
        if (active.isPresent() && answer == 0) {
            refreshFileInventory(frame, active.get());
            return;
        }
        var base = settings;
        var tree = base.configurationTree();
        var sources = new ArrayList<>(tree.sources().stream()
                .filter(source -> source.type() != ConfigurationSourceType.FILE_INVENTORY).toList());
        if (active.isPresent() && answer == 2) {
            var source = active.get();
            sources.add(new ConfigurationSourceSettings(source.id(), source.name(), source.type(), false, null, source.location()));
            commitConnectionEdit(frame, frame, base, tree.withSources(sources), () -> {
                fileSources.deactivate();
                preserveFileInventorySessions(fileInventoryNode);
                removeFileInventoryNode();
            });
            return;
        }
        saveWorkspaceAs(frame);
    }

    private void saveWorkspaceAs(JFrame frame) {
        chooseFileInventory(frame);
    }

    private void chooseFileInventory(JFrame frame) {
        var base = settings;
        var tree = base.configurationTree();
        var configuredLocation = tree.sources().stream().filter(source -> source.type() == ConfigurationSourceType.FILE_INVENTORY)
                .map(ConfigurationSourceSettings::location).filter(location -> !location.isBlank()).findFirst().orElse("");
        FileInventoryPanel.chooseFile(frame, configuredLocation, (dialog, path) -> {
            var declaration = new ConfigurationSourceSettings(FILE_INVENTORY_ID, "File inventory",
                    ConfigurationSourceType.FILE_INVENTORY, true, null, path.toString());
            var sources = new ArrayList<>(tree.sources().stream()
                    .filter(source -> source.type() != ConfigurationSourceType.FILE_INVENTORY).toList());
            sources.add(declaration);
            return commitConnectionEdit(frame, dialog, base, tree.withSources(sources),
                    () -> refreshFileInventory(frame, declaration));
        });
    }

    private void refreshFileInventory(JFrame frame, ConfigurationSourceSettings source) {
        if (!shutdown.acceptsSessions() || configuredFileInventory().filter(source::equals).isEmpty()) {
            return;
        }
        Path path = Path.of(source.location());
        var refreshing = fileSources.refresh(source.id(), path, view -> {
            if (shutdown.acceptsSessions() && configuredFileInventory().filter(source::equals).isPresent()) {
                showFileInventorySnapshot(frame, source, path, view);
            }
        });
        showFileInventorySnapshot(frame, source, path, refreshing);
    }

    private void showFileInventorySnapshot(JFrame frame, ConfigurationSourceSettings source, Path path, FileInventorySources.View view) {
        var selected = selectedTreeNode().orElse(null);
        boolean selectedSource = selected != null && fileInventoryNode != null && fileInventoryNode.isNodeDescendant(selected);
        String selection = selectedSource ? selectedConnectionNodeKey() : null;
        var openSessions = new LinkedHashMap<cz.auderis.audatty.settings.inventory.FileInventoryProfile, DefaultMutableTreeNode>();
        var detached = new ArrayList<DefaultMutableTreeNode>();
        if (fileInventoryNode != null) {
            var children = java.util.Collections.list(fileInventoryNode.children());
            for (var item : children) {
                var server = (DefaultMutableTreeNode) item;
                if (server.getChildCount() > 0 && server.getUserObject() instanceof ServerNode prior
                        && prior.inventoryTarget() != null && prior.inventoryTarget().path().equals(path)) {
                    openSessions.put(prior.inventoryTarget().sourceProfile(), server);
                } else if (server.getChildCount() > 0) {
                    detached.add(server);
                }
            }
        }
        removeFileInventoryNode();
        var sourceGroup = new GroupNode(source.id(), source.name(), InheritableTerminalPreferences.empty(),
                InheritableAuthenticationSettings.empty(), source.type(), false);
        sourceGroup.sourceStatus(view.sourceFailure().map(cz.auderis.audatty.settings.inventory.FileInventoryException::getMessage)
                .orElse(view.state().toString()));
        var group = new DefaultMutableTreeNode(sourceGroup);
        view.snapshot().ifPresent(snapshot -> {
            for (var row : snapshot.profiles()) {
                String account = row.account().isBlank() ? System.getProperty("user.name", "") : row.account();
                var profile = new SavedServerProfile(row.id(), row.name(), row.host(), row.port(), account,
                        SavedServerAuthentication.PASSWORD, "", "", InheritableTerminalPreferences.empty());
                var freshNode = new DefaultMutableTreeNode(new ServerNode(profile, source.id(),
                        new ServerNode.FileInventoryTarget(path, view.generation(), row, view.state())));
                var prior = openSessions.remove(row);
                if (prior != null) {
                    java.util.Collections.list(prior.children()).forEach(child -> freshNode.add((DefaultMutableTreeNode) child));
                }
                group.add(freshNode);
            }
        });
        detached.addAll(openSessions.values());
        detached.forEach(this::preserveFileInventorySessions);
        fileInventoryNode = group;
        treeModel.insertNodeInto(group, rootTreeNode, rootTreeNode.getChildCount());
        if (selection != null) {
            var restored = selected != null && selected.getUserObject() instanceof ActiveSessionNode session
                    ? findNode(session) : connectionManagerModel.findNode(ConnectionNodeKey.parse(selection)).orElse(null);
            revealConnectionNode(restored != null ? restored : group);
            if (selectedSession().isEmpty()) showSelectedNode(frame);
        }
    }

    private void removeFileInventoryNode() {
        if (fileInventoryNode != null && fileInventoryNode.getParent() != null) {
            treeModel.removeNodeFromParent(fileInventoryNode);
        }
        fileInventoryNode = null;
    }

    private void preserveFileInventorySessions(DefaultMutableTreeNode branch) {
        if (branch == null) {
            return;
        }
        var active = java.util.Collections.list(branch.depthFirstEnumeration()).stream()
                .map(DefaultMutableTreeNode.class::cast)
                .filter(node -> node.getUserObject() instanceof ActiveSessionNode).toList();
        for (var node : active) {
            node.removeFromParent();
            treeModel.insertNodeInto(node, rootTreeNode, rootTreeNode.getChildCount());
        }
    }

    private boolean inventoryCurrent(ServerNode server) {
        var target = server.inventoryTarget();
        return target == null || fileSources.admits(server.sourceId(), target.path(), target.generation());
    }

    private Optional<String> inventoryOpenBlocker(String sourceId) {
        if (!FILE_INVENTORY_ID.equals(sourceId)) return Optional.empty();
        boolean current = configuredFileInventory().filter(source -> source.id().equals(sourceId))
                .map(source -> fileSources.current(source.id(), Path.of(source.location())).state() == FileInventorySources.State.FRESH)
                .orElse(false);
        return current ? Optional.empty() : Optional.of("Refresh the inventory before connecting.");
    }

    private boolean inventoryAdmission(Window frame, ServerNode server) {
        if (inventoryCurrent(server)) {
            return true;
        }
        configurationProblem(frame, "Open file inventory profile", "INVENTORY_NOT_CURRENT",
                "The file inventory profile is unavailable or stale. Refresh the source and select the profile again.");
        return false;
    }

    private JComponent fileInventoryProfilePanel(JFrame frame, ServerNode server) {
        var panel = new javax.swing.JPanel(new net.miginfocom.swing.MigLayout("insets 12, fill", "[grow,fill]", "[][grow,fill]"));
        var open = new javax.swing.JButton("Open Session");
        open.addActionListener(event -> openSavedConnection(frame, new ConnectionOpenIntent(connectionNodeKey(server))));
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
        reviewConnection(frame, intent, true);
    }

    private Optional<DefaultMutableTreeNode> uniqueProfileRow(ConnectionNodeKey key) {
        return admission().uniqueProfileRow(key);
    }

    private SavedConnectionAdmission admission() {
        return new SavedConnectionAdmission(() -> rootTreeNode, fileSources::admits, this::effectiveSettings, this::localEnvironment);
    }

    private Optional<SavedConnectionAdmission.Target> resolveSavedConnection(JFrame frame, ConnectionOpenIntent intent, boolean activate,
                                                                              BooleanSupplier permitted) {
        if (!shutdown.acceptsSessions() || !permitted.getAsBoolean() || (activate && !canLeaveEditor())) return Optional.empty();
        var decision = admission().resolve(intent.profile(), () -> shutdown.acceptsSessions() && permitted.getAsBoolean());
        if (decision.status() == SavedConnectionAdmission.Status.UNAVAILABLE) {
            configurationProblem(frame, "Open saved connection", "PROFILE_REFERENCE_UNAVAILABLE",
                    "The connection reference is unavailable or ambiguous. Open Find Saved Connections and select a current profile by source.");
        } else if (decision.status() == SavedConnectionAdmission.Status.STALE) {
            configurationProblem(frame, "Open file inventory profile", "INVENTORY_NOT_CURRENT",
                    "The file inventory profile is unavailable or stale. Refresh the source and select the profile again.");
        }
        return decision.target();
    }

    private Optional<ActiveSessionNode> openSavedConnection(JFrame frame, ConnectionOpenIntent intent) {
        return resolveSavedConnection(frame, intent, true, () -> true)
                .flatMap(target -> openAdmittedSession(frame, target, true));
    }

    Optional<ActiveSessionNode> reviewConnection(JFrame frame, ConnectionOpenIntent intent, boolean activate) {
        var target = resolveSavedConnection(frame, intent, activate, () -> true).orElse(null);
        if (target == null) return Optional.empty();
        return reviewConnection(frame, target, activate);
    }

    private Optional<ActiveSessionNode> reviewConnection(JFrame frame, SavedConnectionAdmission.Target target, boolean activate) {
        Object[] options = { "Connect", "Cancel" };
        var destination = new javax.swing.JTextField(endpoint(target.profile()));
        destination.setEditable(false);
        int response = ResizableOptionPane.showOptionDialog(frame,
                new Object[]{"Connect to this saved profile?", destination, "Environment: " + target.environment()},
                "Open Saved Connection", JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, options, options[1]);
        if (response != 0 || !shutdown.acceptsSessions()) return Optional.empty();
        var status = admission().revalidate(target);
        if (status == SavedConnectionAdmission.Status.STALE) {
            configurationProblem(frame, "Open file inventory profile", "INVENTORY_NOT_CURRENT",
                    "The file inventory profile is unavailable or stale. Refresh the source and select the profile again.");
            return Optional.empty();
        }
        if (status != SavedConnectionAdmission.Status.CURRENT) {
            configurationProblem(frame, "Open saved connection", "PROFILE_CHANGED_DURING_REVIEW",
                    "The profile changed during review. Select the current profile and review its destination again.");
            return Optional.empty();
        }
        return openAdmittedSession(frame, target, activate);
    }

    private static String endpoint(SavedServerProfile profile) {
        String host = profile.host();
        if (host.indexOf(':') >= 0 && !host.startsWith("[")) host = "[" + host + "]";
        return (profile.username().isBlank() ? "" : profile.username() + "@") + host + ":" + profile.port();
    }

    private void initializeWorkspaceStores(JFrame frame) {
        var directory = ApplicationPaths.audattyHome();
        var mapper = new SettingsJsonMapper();
        workspaceProfiles = new WorkspaceProfiles(directory, mapper);
        anonymousLayouts = new AnonymousWorkspaceLayouts(directory, mapper);
        dialogPlacements = new DialogPlacementPreferences(directory, mapper, guidance -> statusBarPanel.setStatusText(
                OperationDiagnostics.report(log, "Remember dialog positions", "DIALOG_PLACEMENT_WRITE_FAILED", guidance)));
        try {
            workspaceProfileDocument = workspaceProfiles.read();
        } catch (IOException ignored) {
            SwingUtilities.invokeLater(() -> configurationProblem(frame, "Read workspace profiles", "WORKSPACE_READ_FAILED",
                    "Check workspace-profiles-v1.json and the legacy workspace files in the Audatty directory."));
        }
        anonymousFallback = WorkspaceArrangement.Shell.from(settings.uiLayoutSettings());
        try {
            var saved = anonymousLayouts.read();
            for (var entry : saved.layouts()) anonymousShells.put(entry.setup(), entry.shell());
            anonymousFallback = saved.forStartup(null).orElse(anonymousFallback);
        } catch (IOException ignored) {
            SwingUtilities.invokeLater(() -> configurationProblem(frame, "Restore window positions", "ANONYMOUS_LAYOUT_READ_FAILED",
                    "Check anonymous-workspace-layouts-v1.json in the Audatty directory. Audatty opened with default positions."));
        }
        try {
            dialogPlacements.load();
        } catch (IOException ignored) {
            SwingUtilities.invokeLater(() -> configurationProblem(frame, "Restore dialog positions", "DIALOG_PLACEMENT_READ_FAILED",
                    "Check dialog-placement-v1.json in the Audatty directory. Dialogs will use their preferred size."));
        }
    }

    private <T> Optional<T> workspaceIo(JFrame frame, String operation, java.util.concurrent.Callable<T> work) {
        try {
            return Optional.of(runWithProgress(frame, operation, "Working with saved workspace profiles…", work));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (java.util.concurrent.ExecutionException failure) {
            if (failure.getCause() instanceof WorkspaceProfiles.Conflict) {
                configurationProblem(frame, operation, "WORKSPACE_CHANGED",
                        "The workspace has changed or the name is already in use. Reopen Workspace Profiles and review the current entry.");
                return Optional.empty();
            }
        }
        configurationProblem(frame, operation, "WORKSPACE_STORAGE_FAILED",
                "Check workspace-profiles-v1.json and the Audatty directory permissions, then retry.");
        return Optional.empty();
    }

    private void loadWorkspaceList(JFrame frame, java.util.function.Consumer<WorkspaceProfiles.Document> use) {
        workspaceIo(frame, "Read Workspace Profiles", workspaceProfiles::read).ifPresent(document -> {
            acceptWorkspaceDocument(frame, document);
            use.accept(document);
        });
    }

    private void acceptWorkspaceDocument(JFrame frame, WorkspaceProfiles.Document document) {
        workspaceProfileDocument = document;
        if (workspacePanel.getComponentCount() > 0 && workspacePanel.getComponent(0) instanceof ApplicationOverviewPanel panel) {
            updateRecentWorkspaces(frame, panel);
        }
    }

    private void updateRecentWorkspaces(JFrame frame, ApplicationOverviewPanel panel) {
        panel.setRecentWorkspaces(workspaceProfileDocument.startupProfiles().stream()
                .map(profile -> action(profile.name(), () -> loadWorkspaceList(frame, document ->
                        document.profiles().stream().filter(current -> current.id().equals(profile.id())).findFirst()
                                .ifPresent(current -> openWorkspace(frame, current, true))))).toList());
    }

    private void chooseWorkspace(JFrame frame, boolean manage) {
        loadWorkspaceList(frame, document -> {
            if (document.profiles().isEmpty()) {
                ResizableOptionPane.showMessageDialog(frame, "Save a workspace to make it available here.",
                        "Workspace Profiles", JOptionPane.INFORMATION_MESSAGE);
                return;
            }
            var selection = WorkspaceProfileManagerDialog.show(frame, document.profiles(), manage);
            if (selection == null) return;
            var profile = selection.profile();
            switch (selection.command()) {
                case OPEN -> openWorkspace(frame, profile, true);
                case RENAME -> {
                    String name = ResizableOptionPane.showInputDialog(frame, "Workspace name", "Rename Workspace",
                            JOptionPane.PLAIN_MESSAGE);
                    if (name == null) return;
                    if (!LaunchIntent.Workspace.validName(name.strip())) {
                        configurationProblem(frame, "Rename workspace", "INVALID_WORKSPACE_NAME",
                                "Enter a name from 1 to 64 characters without control characters.");
                        return;
                    }
                    var renamed = profile.renamed(name.strip());
                    if (writeWorkspace(frame, profile, renamed)) arrangements.acknowledge(profile, renamed);
                }
                case DELETE -> {
                    var name = new javax.swing.JTextField(profile.name());
                    name.setEditable(false);
                    Object[] options = {"Delete Workspace", "Cancel"};
                    if (ResizableOptionPane.showOptionDialog(frame,
                            new Object[]{name, "Delete this workspace profile and its saved arrangements?"},
                            "Delete Workspace", JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE,
                            null, options, options[1]) == 0 && writeWorkspace(frame, profile, null)
                            && arrangements.profile() != null && arrangements.profile().id().equals(profile.id())) {
                        arrangements.activate(null);
                        workspaceSlots = Map.of();
                        arrangements.clearPlacement(false);
                    }
                }
            }
        });
    }

    private boolean writeWorkspace(JFrame frame, WorkspaceProfile expected, WorkspaceProfile replacement) {
        if (!shutdown.acceptsSessions()) return false;
        return workspaceIo(frame, replacement == null ? "Delete Workspace" : "Save Workspace", () -> {
            if (replacement == null) workspaceProfiles.delete(expected);
            else workspaceProfiles.replace(expected, replacement);
            return workspaceProfiles.read();
        }).map(document -> {
            acceptWorkspaceDocument(frame, document);
            return true;
        }).orElse(false);
    }

    private void saveWorkspace(JFrame frame) {
        var active = arrangements.profile();
        if (active != null) {
            runWhenDisplaySettles(() -> {
                if (arrangements.profile() != active) return;
                var setup = displaySetupMonitor.stableSetup().orElseThrow();
                var saved = arrangements.prepareSave(setup, captureWorkspaceArrangement());
                if (!DisplaySetup.current().filter(setup::equals).isPresent()) {
                    arrangements.saveWhenSettled(false, () -> saveWorkspace(frame));
                    return;
                }
                if (writeWorkspace(frame, active, saved)) arrangements.acknowledge(active, saved);
            });
            return;
        }
        var candidates = new ArrayList<WorkspaceLayoutDialog.ProposedSlot>();
        var omitted = new ArrayList<String>();
        for (var session : sessionWorkspace.sessions().stream().sorted(java.util.Comparator.comparingLong(ActiveSessionNode::ordinal)).toList()) {
            var profile = profileFor(session);
            if (profile.isEmpty() || candidates.size() == WorkspaceLayout.MAX_SLOTS) {
                omitted.add(session.displayLabel() + " · no unique saved connection or workspace slot limit reached");
                continue;
            }
            var placement = sessionWorkspace.detachedPlacement(session);
            if (placement.isEmpty() && sessionWorkspace.detachedWindow(session).isPresent()) {
                omitted.add(session.displayLabel() + " · window placement is unavailable");
                continue;
            }
            String label = session.roleLabel().isBlank() ? defaultWorkspaceRole(session) : session.roleLabel();
            candidates.add(new WorkspaceLayoutDialog.ProposedSlot(session.id(), session.displayLabel(), label,
                    connectionNodeKey(profile.get()).externalForm(), placement.orElse(null)));
        }
        if (candidates.isEmpty()) {
            ResizableOptionPane.showMessageDialog(frame, "Open a saved connection before saving a workspace.",
                    "Save Workspace", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        String mainId = selectedSession().map(session -> session.id()).orElse("");
        while (shutdown.acceptsSessions()) {
            var proposal = WorkspaceLayoutDialog.editProfile(frame, candidates, omitted, mainId, currentUiLayoutSettings(frame));
            if (proposal.isEmpty()) return;
            var prepared = proposal.get();
            var profile = WorkspaceProfileMigration.fromLayout(prepared.named().name(), prepared.named().layout());
            var document = workspaceIo(frame, "Read Workspace Profiles", workspaceProfiles::read);
            if (document.isEmpty()) return;
            var replacement = document.get().profiles().stream().filter(prior -> prior.name().equals(profile.name())).findFirst();
            if (arrangements.profile() != null && replacement.filter(prior -> prior.id().equals(arrangements.profile().id())).isPresent()) {
                configurationProblem(frame, "Save workspace as", "WORKSPACE_NAME_IN_USE",
                        "Use a different name, or choose Save Workspace to update the loaded layout.");
                continue;
            }
            var geometry = prepared.includeLayout() ? profile.fallback() : null;
            var save = new WorkspaceProfile(replacement.map(WorkspaceProfile::id).orElse(profile.id()), profile.name(), profile.slots(),
                    List.of(), geometry);
            switch (WorkspaceLayoutDialog.reviewProfile(frame, save, replacement)) {
                case CANCEL -> { return; }
                case NEW_NAME -> { }
                case SAVE -> {
                    if (prepared.includeLayout()) {
                        runWhenDisplaySettles(() -> saveNewArrangement(frame, replacement.orElse(null), save, candidates));
                    } else {
                        writeWorkspace(frame, replacement.orElse(null), save);
                    }
                    return;
                }
            }
        }
    }

    private void runWhenDisplaySettles(Runnable save) {
        arrangements.saveWhenSettled(displaySetupMonitor.settled()
                && DisplaySetup.current().equals(displaySetupMonitor.stableSetup()), save);
    }

    private void saveNewArrangement(JFrame frame, WorkspaceProfile expected, WorkspaceProfile profile,
                                    List<WorkspaceLayoutDialog.ProposedSlot> candidates) {
        var setup = displaySetupMonitor.stableSetup().orElseThrow();
        var positions = new LinkedHashMap<UUID, WorkspaceArrangement.SlotPlacement>();
        UUID main = null;
        var selected = selectedSession().orElse(null);
        for (int index = 0; index < candidates.size(); index++) {
            var slot = profile.slots().get(index);
            var live = findSessionById(candidates.get(index).id()).orElse(null);
            if (live == null || live.isRetiring()) continue;
            var placement = sessionWorkspace.detachedPlacement(live);
            if (placement.isEmpty() && sessionWorkspace.detachedWindow(live).isPresent()) continue;
            positions.put(slot.id(), new WorkspaceArrangement.SlotPlacement(placement.orElse(null)));
            if (live == selected && placement.isEmpty()) main = slot.id();
        }
        var current = new WorkspaceArrangement(WorkspaceArrangement.Shell.from(currentUiLayoutSettings(frame)), main, positions);
        if (!DisplaySetup.current().filter(setup::equals).isPresent()) {
            arrangements.saveWhenSettled(false, () -> saveNewArrangement(frame, expected, profile, candidates));
            return;
        }
        writeWorkspace(frame, expected, new WorkspaceProfile(profile.id(), profile.name(), profile.slots(),
                List.of(new WorkspaceProfile.Variant(setup, current)), current));
    }

    private static String defaultWorkspaceRole(ActiveSessionNode session) {
        String title = session.title().codePoints().filter(code -> !Character.isISOControl(code))
                .limit(20).collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString().strip();
        return (title.isBlank() ? "Session" : title) + " #" + session.ordinal();
    }

    void reviewSavedWorkspace(JFrame frame, String name) {
        loadWorkspaceList(frame, document -> {
            var profile = document.profiles().stream().filter(candidate -> candidate.name().equals(name)).findFirst();
            if (profile.isPresent()) openWorkspace(frame, profile.get(), true);
            else configurationProblem(frame, "Open workspace", "WORKSPACE_UNAVAILABLE",
                    "Open Workspace Profiles to select an existing workspace.");
        });
    }

    void openWorkspace(JFrame frame, WorkspaceProfile profile, boolean recordRecent) {
        if (!WorkspaceLayoutDialog.reviewRestore(frame, profile) || !shutdown.acceptsSessions()) return;
        boolean hadLiveContext = sessionWorkspace.committedSession().isPresent() || selectedSession().isPresent();
        var opened = new LinkedHashMap<UUID, ActiveSessionNode>();
        var outcomes = new ArrayList<String>();
        for (var slot : profile.slots()) {
            if (!shutdown.acceptsSessions()) return;
            var intent = ConnectionOpenIntent.parse(slot.reference());
            var decision = admission().resolve(intent.profile(), shutdown::acceptsSessions);
            if (decision.status() != SavedConnectionAdmission.Status.CURRENT) {
                outcomes.add(slot.role() + " · profile unavailable. Refresh its source or use a current saved profile.");
                continue;
            }
            var target = decision.target().orElseThrow();
            var admitted = reviewConnection(frame, target, false);
            if (admitted.isEmpty()) {
                boolean current = admission().revalidate(target) == SavedConnectionAdmission.Status.CURRENT;
                outcomes.add(slot.role() + (current ? " · connection skipped after review." : " · profile changed during review."));
                continue;
            }
            var session = admitted.get();
            session.setRoleLabel(slot.role());
            var row = findNode(session);
            if (row != null) treeModel.nodeChanged(row);
            opened.put(slot.id(), session);
            outcomes.add(slot.role() + " · opened " + session.displayLabel());
        }
        if (!opened.isEmpty()) {
            captureStableWorkspace(true);
            arrangements.activate(profile);
            workspaceSlots = arrangements.profile() == null ? Map.of() : Map.copyOf(opened);
            arrangements.clearPlacement(true);
            var setup = displaySetupMonitor.stableSetup().orElse(null);
            var destination = arrangements.destination(setup, null);
            if (destination != null) arrangements.apply(destination, !hadLiveContext, !hadLiveContext);
            if (!hadLiveContext && sessionWorkspace.committedSession().isEmpty() && selectedSession().isEmpty()) {
                opened.values().stream().filter(session -> !session.isRetiring() && sessionWorkspace.detachedWindow(session).isEmpty())
                        .findFirst().ifPresent(session -> activateSession(session, false));
            }
            if (recordRecent) workspaceIo(frame, "Record Workspace Use", () -> {
                workspaceProfiles.markOpened(profile.id());
                return workspaceProfiles.read();
            }).ifPresent(document -> acceptWorkspaceDocument(frame, document));
        }
        WorkspaceLayoutDialog.showRestoreResult(frame, outcomes);
    }

    private Map<UUID, ActiveSessionNode> liveWorkspaceSlots() {
        if (arrangements.profile() != null) return workspaceSlots;
        var live = new LinkedHashMap<UUID, ActiveSessionNode>();
        for (var session : sessionWorkspace.sessions()) live.put(UUID.fromString(session.id()), session);
        return live;
    }

    private WorkspaceArrangement captureWorkspaceArrangement() {
        var shell = WorkspaceArrangement.Shell.from(currentUiLayoutSettings(mainFrame));
        var slots = new LinkedHashMap<UUID, WorkspaceArrangement.SlotPlacement>();
        var profile = arrangements.profile();
        var baseline = profile == null ? null : arrangements.captureBaseline(displaySetupMonitor.stableSetup().orElse(null));
        if (baseline != null) slots.putAll(baseline.slots());
        UUID main = null;
        var active = selectedSession().orElse(null);
        for (var entry : liveWorkspaceSlots().entrySet()) {
            var session = entry.getValue();
            if (!sessionWorkspace.contains(session) || session.isRetiring()) continue;
            var detached = sessionWorkspace.detachedPlacement(session);
            if (detached.isEmpty() && sessionWorkspace.detachedWindow(session).isPresent()) continue;
            slots.put(entry.getKey(), new WorkspaceArrangement.SlotPlacement(detached.orElse(null)));
            if (session == active && detached.isEmpty()) main = entry.getKey();
        }
        if (main == null && baseline != null && baseline.mainSlot() != null && !workspaceSlots.containsKey(baseline.mainSlot())) {
            main = baseline.mainSlot();
        }
        return new WorkspaceArrangement(shell, main, slots);
    }

    private void captureStableWorkspace(boolean immediate) {
        if (!mainFrame.isShowing() || !displaySetupMonitor.settled()) return;
        arrangements.captureStable(displaySetupMonitor.stableSetup().orElseThrow(), immediate);
    }

    private void switchDisplaySetup(DisplaySetup previous, DisplaySetup current) {
        arrangements.switchSetup(previous, current);
    }

    private void restoreStableDisplaySetup() {
        arrangements.recoverStableSetup();
    }

    private void installWindowRecoveryShortcut(JFrame frame) {
        var focus = KeyboardFocusManager.getCurrentKeyboardFocusManager();
        java.awt.KeyEventDispatcher shortcut = event -> {
            int modifiers = InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK;
            if (event.getKeyCode() != KeyEvent.VK_F12 || event.getModifiersEx() != modifiers
                    || !ownsWindow(focus.getFocusedWindow())) return false;
            if (event.getID() == KeyEvent.KEY_PRESSED) resetWindowPositions();
            return true;
        };
        focus.addKeyEventDispatcher(shortcut);
        frame.addWindowListener(new WindowAdapter() {
            @Override public void windowClosed(WindowEvent event) { focus.removeKeyEventDispatcher(shortcut); }
        });
    }

    private boolean ownsWindow(Window window) {
        for (var owner = window; owner != null; owner = owner.getOwner()) {
            var candidate = owner;
            if (candidate == mainFrame || sessionWorkspace.sessions().stream().anyMatch(session ->
                    sessionWorkspace.detachedWindow(session).orElse(null) == candidate)) return true;
        }
        return false;
    }

    private void resetWindowPositions() {
        arrangements.resetWindowPositions();
    }

    private boolean recoverWindowPositions() {
        terminalFullScreen.exit(false);
        if (DisplaySetup.current().isEmpty()) return false;
        for (var window : Window.getWindows()) {
            if (window.isShowing() && ownsWindow(window) && (window instanceof JFrame || window instanceof javax.swing.JDialog)) {
                WindowPlacementSupport.recover(window);
            }
        }
        return true;
    }

    private void saveAnonymousLayout(DisplaySetup setup, WorkspaceArrangement.Shell shell) {
        if (shell.equals(anonymousShells.put(setup, shell))) return;
        anonymousFallback = shell;
        anonymousLayoutWrites = anonymousLayoutWrites.thenRunAsync(() -> {
            try {
                anonymousLayouts.save(setup, shell);
            } catch (IOException ignored) {
                String guidance = OperationDiagnostics.report(log, "Remember window positions", "ANONYMOUS_LAYOUT_WRITE_FAILED",
                        "Window positions could not be saved. Check the Audatty directory permissions, then move a window to retry.");
                SwingUtilities.invokeLater(() -> statusBarPanel.setStatusText(guidance));
            }
        });
    }

    private void applyWorkspaceShell(JFrame frame, WorkspaceArrangement.Shell shell) {
        chromeBeforeCompact = shell.beforeCompact();
        applyChrome(frame, shell.chrome());
        shellPanel.setExpandedDividerLocation(shell.divider());
        if (shell.main() != null) {
            frame.setLocationByPlatform(false);
            mainWindowPlacement.restore(shell.main(), frame.getSize());
        }
        if (shell.overview() != null) {
            overviewPlacement = shell.overview();
            if (sessionOverview != null) sessionOverview.setPlacement(overviewPlacement);
        }
    }

    private UiLayoutSettings uiLayoutSettingsForPersistence(JFrame frame) {
        var layout = currentUiLayoutSettings(frame);
        if (arrangements.profile() == null && displaySetupMonitor != null && displaySetupMonitor.settled()
                && DisplaySetup.current().equals(displaySetupMonitor.stableSetup())) return layout;
        var shell = anonymousFallback;
        var stored = settings.uiLayoutSettings();
        return new UiLayoutSettings(stored.mainWindowWidth(), stored.mainWindowHeight(), shell.divider(),
                layout.rememberConnectionTreeExpansion(), layout.expandedConnectionNodeKeys(), layout.selectedConnectionNodeKey(),
                layout.showFirstOpenSshAliasOnly(), shell.chrome(), shell.beforeCompact(), shell.main(), shell.overview());
    }

    private ConnectionNodeKey connectionNodeKey(Object userObject) {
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

    private String selectedConnectionNodeKey() {
        if (connectionManagerModel == null) {
            return UiLayoutSettings.APPLICATION_NODE_KEY;
        }
        return selectedTreeNode()
                .map(connectionManagerModel::key)
                .filter(key -> !key.runtimeOnly())
                .map(ConnectionNodeKey::externalForm)
                .orElse(UiLayoutSettings.APPLICATION_NODE_KEY);
    }

    /**
     * Coordinates the selected tree node helper behavior for the surrounding workflow.
     */
    private Optional<DefaultMutableTreeNode> selectedTreeNode() {
        TreePath path = connectionTree == null ? null : connectionTree.getSelectionPath();
        if (path == null) {
            return Optional.empty();
        }
        return Optional.of((DefaultMutableTreeNode) path.getLastPathComponent());
    }

    private boolean isProtectedRootNode(DefaultMutableTreeNode node) {
        return node == rootTreeNode || node == internalRootTreeNode;
    }

    /**
     * Coordinates the selected group tree node helper behavior for the surrounding workflow.
     */
    private Optional<DefaultMutableTreeNode> selectedGroupTreeNode() {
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

    private Optional<ActiveSessionNode> selectedSession() {
        return sessionWorkspace == null ? Optional.empty() : sessionWorkspace.selectedSession();
    }

    DefaultMutableTreeNode findNode(Object userObject) {
        return findNode(rootTreeNode, userObject);
    }

    /**
     * Finds the find node entry in the current model.
     */
    private DefaultMutableTreeNode findNode(DefaultMutableTreeNode node, Object userObject) {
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

    Optional<ServerNode> findServerById(String profileId) {
        return findServerById(rootTreeNode, profileId == null ? "" : profileId.trim());
    }

    /**
     * Finds the find server by id entry in the current model.
     */
    private Optional<ServerNode> findServerById(DefaultMutableTreeNode node, String profileId) {
        Object userObject = node.getUserObject();
        if (userObject instanceof ServerNode serverNode && isMcpProfile(serverNode) && serverNode.profile().id()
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

    /**
     * Coordinates the effective settings helper behavior for the surrounding workflow.
     */
    private EffectiveConnectionSettings effectiveSettings(ServerNode serverNode) {
        return EffectiveConnectionSettings.resolve(settings, ancestorGroups(serverNode), serverNode.profile());
    }

    private EffectiveConnectionExplanation explainEffectiveSettings(ServerNode server) {
        List<ServerNode> candidates = configurationServers();
        return explainEffectiveSettings(settings, findNode(server) == null ? List.of() : ancestorGroups(server),
                server, candidates);
    }

    private List<ServerNode> configurationServers() {
        var nodes = rootTreeNode.preorderEnumeration();
        List<ServerNode> candidates = new ArrayList<>();
        while (nodes.hasMoreElements()) {
            if (((DefaultMutableTreeNode) nodes.nextElement()).getUserObject() instanceof ServerNode candidate) {
                candidates.add(candidate);
            }
        }
        return candidates;
    }

    static EffectiveConnectionExplanation explainEffectiveSettings(ApplicationSettings settings, List<ConnectionGroup> ancestors,
                                                                    ServerNode server, List<ServerNode> candidates) {
        var identity = new EffectiveConnectionExplanation.ProfileIdentity(server.sourceId(), server.profile().id());
        if (!candidates.contains(server)) {
            return new EffectiveConnectionExplanation(identity, server.profile().name(),
                    EffectiveConnectionExplanation.SourceState.UNAVAILABLE, List.of(), List.of());
        }
        if (!isUniqueProfile(server, candidates)) {
            return new EffectiveConnectionExplanation(identity, server.profile().name(),
                    EffectiveConnectionExplanation.SourceState.AMBIGUOUS, List.of(), server.sourceDirectives());
        }
        boolean overlay = server.importedHost() != null && settings.configurationTree()
                .overlay(server.sourceId(), server.importedHost().pattern()).isPresent();
        var explanation = EffectiveConnectionExplainer.explain(settings, ancestors, server.profile(),
                server.sourceId(), server.importedHost(), overlay, server.sourceDirectives());
        if (server.inventoryTarget() == null) {
            return explanation;
        }
        var origin = new EffectiveConnectionExplanation.Origin(EffectiveConnectionExplanation.Layer.IMPORT,
                server.sourceId(), server.profile().id(), "File inventory", EffectiveConnectionExplanation.Ownership.EXTERNAL_READ_ONLY);
        var fields = explanation.entries().stream().map(entry -> switch (entry.id()) {
            case "ssh.host", "ssh.port", "ssh.username" ->
                    new EffectiveConnectionExplanation.Entry(entry.id(), entry.label(), entry.value(), origin);
            default -> entry;
        }).toList();
        var state = server.inventoryTarget().state() == FileInventorySources.State.FRESH
                ? EffectiveConnectionExplanation.SourceState.SOURCE_CURRENT : EffectiveConnectionExplanation.SourceState.SOURCE_STALE;
        return new EffectiveConnectionExplanation(explanation.profile(), explanation.profileName(), state, fields,
                explanation.unsupportedDirectives());
    }

    private static boolean isUniqueProfile(ServerNode server, List<ServerNode> candidates) {
        return candidates.stream().filter(candidate -> candidate.sourceId().equals(server.sourceId())
                && candidate.profile().id().equals(server.profile().id())).limit(2).count() == 1;
    }

    private boolean isEditableVisualProfile(ServerNode server) {
        if (findNode(server) == null || !isUniqueProfile(server, configurationServers())) {
            return false;
        }
        if (server.persisted()) {
            return true;
        }
        var host = server.importedHost();
        return host != null && settings.configurationTree().virtualServerOverlays().stream()
                .filter(overlay -> overlayMatches(overlay, server.sourceId(), host.pattern())).limit(2).count() <= 1;
    }

    private boolean isUniqueLocalGroup(GroupNode group) {
        if (!group.persisted() || findNode(group) == null) {
            return false;
        }
        int matches = 0;
        var nodes = internalRootTreeNode.preorderEnumeration();
        while (nodes.hasMoreElements()) {
            if (((DefaultMutableTreeNode) nodes.nextElement()).getUserObject() instanceof GroupNode candidate
                    && candidate.persisted() && candidate.id().equals(group.id()) && ++matches > 1) {
                return false;
            }
        }
        return matches == 1;
    }

    private TerminalPreferences ancestorTerminalPreferences(ServerNode serverNode) {
        return ancestorEffectiveSettings(serverNode).terminalPreferences();
    }

    /**
     * Coordinates the ancestor terminal preferences helper behavior for the surrounding workflow.
     */
    private TerminalPreferences ancestorTerminalPreferences(GroupNode groupNode) {
        TerminalPreferences resolved = settings.terminalPreferences();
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

    /**
     * Coordinates the ancestor effective settings helper behavior for the surrounding workflow.
     */
    private EffectiveConnectionSettings ancestorEffectiveSettings(ServerNode serverNode) {
        return EffectiveConnectionSettings.resolveAncestors(settings, ancestorGroups(serverNode));
    }

    /**
     * Coordinates the ancestor groups helper behavior for the surrounding workflow.
     */
    private List<ConnectionGroup> ancestorGroups(ServerNode serverNode) {
        DefaultMutableTreeNode serverTreeNode = findNode(serverNode);
        List<ConnectionGroup> groups = new ArrayList<>();
        TreePath path = new TreePath(serverTreeNode.getPath());
        for (Object component : path.getPath()) {
            DefaultMutableTreeNode treeNode = (DefaultMutableTreeNode) component;
            if (treeNode.getUserObject() instanceof GroupNode groupNode) {
                groups.add(toConnectionGroup(groupNode, treeNode));
            }
        }
        return groups;
    }

    /**
     * Converts the current state into the to tree representation.
     */
    private DefaultMutableTreeNode toTree(ConnectionGroup group) {
        DefaultMutableTreeNode node = new DefaultMutableTreeNode(new GroupNode(group.id(), group.name(), group.terminalPreferences(), group.authenticationSettings(), group.sourceType(), true));
        for (ConnectionGroup childGroup : group.groups()) {
            node.add(toTree(childGroup));
        }
        for (SavedServerProfile server : group.servers()) {
            node.add(new DefaultMutableTreeNode(new ServerNode(server)));
        }
        return node;
    }

    private DefaultMutableTreeNode addSshConfigVirtualGroup(DefaultMutableTreeNode parent) {
        boolean enabled = settings.configurationTree()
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
                VirtualServerOverlay overlay = settings.configurationTree()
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

    private boolean saveOpenSshAliasView(JFrame frame, boolean firstOnly) {
        if (!shutdown.acceptsSessions() || !connectionSettingsWritable(frame)) {
            return false;
        }
        var candidate = settings.withUiLayoutSettings(uiLayoutSettingsForPersistence(frame).withShowFirstOpenSshAliasOnly(firstOnly));
        try {
            settingsStore.save(candidate);
        } catch (IOException failure) {
            String guidance = OperationDiagnostics.forFailure(log, "Save OpenSSH alias display", failure,
                    "The alias display preference could not be saved. Check that Audatty's settings are writable and Credential Migration is complete, then try again.");
            ResizableOptionPane.showMessageDialog(frame, guidance, "OpenSSH Alias Display", JOptionPane.WARNING_MESSAGE);
            return false;
        }
        settings = candidate;
        applyOpenSshAliasDisplay(firstOnly);
        log.info("OpenSSH alias display saved firstOnly={}", firstOnly);
        return true;
    }

    private void applyOpenSshAliasDisplay(boolean firstOnly) {
        var selected = connectionTree.getSelectionPath();
        var expanded = connectionManagerModel.expandedKeys(connectionTree);
        aliasTreeModel.setFirstOnly(firstOnly);
        connectionManagerModel.restoreExpansion(connectionTree, true, expanded);
        if (selected != null) {
            connectionTree.setSelectionPath(selected);
            connectionTree.expandPath(selected);
        }
    }

    /**
     * Converts the current state into the to connection group representation.
     */
    private ConnectionGroup toConnectionGroup(GroupNode groupNode, DefaultMutableTreeNode treeNode) {
        List<ConnectionGroup> groups = new ArrayList<>();
        List<SavedServerProfile> servers = new ArrayList<>();
        for (int i = 0; i < treeNode.getChildCount(); i++) {
            DefaultMutableTreeNode child = (DefaultMutableTreeNode) treeNode.getChildAt(i);
            Object userObject = child.getUserObject();
            if (userObject instanceof GroupNode childGroup && childGroup.persisted()) {
                groups.add(toConnectionGroup(childGroup, child));
            } else if (userObject instanceof ServerNode serverNode && serverNode.persisted()) {
                servers.add(serverNode.profile());
            }
        }
        return new ConnectionGroup(groupNode.id(), groupNode.name(), groupNode.terminalPreferences(), groupNode.authenticationSettings(), groups, servers, groupNode.sourceType());
    }

    private List<VirtualServerOverlay> virtualServerOverlays() {
        var stored = settings.configurationTree().virtualServerOverlays();
        var updated = new LinkedHashMap<OverlayAddress, VirtualServerOverlay>();
        var ambiguous = new HashSet<OverlayAddress>();
        for (ServerNode server : configurationServers()) {
            if (server.importedHost() == null) {
                continue;
            }
            var address = new OverlayAddress(server.sourceId(), server.importedHost().pattern());
            var sequences = settings.configurationTree().overlay(address.sourceId(), address.serverKey())
                    .map(VirtualServerOverlay::sequenceEntries).orElse(List.of());
            if (updated.putIfAbsent(address, overlayFor(address, server.profile()).withSequenceEntries(sequences)) != null) {
                ambiguous.add(address);
            }
        }
        var seen = new HashSet<OverlayAddress>();
        for (VirtualServerOverlay overlay : stored) {
            var address = new OverlayAddress(overlay.sourceId(), overlay.serverKey());
            if (!seen.add(address)) {
                ambiguous.add(address);
            }
        }
        ambiguous.forEach(updated::remove);
        List<VirtualServerOverlay> merged = new ArrayList<>();
        for (VirtualServerOverlay overlay : stored) {
            var address = new OverlayAddress(overlay.sourceId(), overlay.serverKey());
            var replacement = updated.remove(address);
            merged.add(replacement == null ? overlay : replacement);
        }
        updated.forEach((address, overlay) -> {
            if (!overlay.equals(VirtualServerOverlay.empty(address.sourceId(), address.serverKey()))) {
                merged.add(overlay);
            }
        });
        return merged;
    }

    private static boolean overlayMatches(VirtualServerOverlay overlay, String sourceId, String serverKey) {
        return overlay.sourceId().equals(sourceId) && overlay.serverKey().equals(serverKey);
    }

    private record OverlayAddress(String sourceId, String serverKey) { }

    private static VirtualServerOverlay overlayFor(OverlayAddress address, SavedServerProfile profile) {
        return new VirtualServerOverlay(address.sourceId(), address.serverKey(), profile.presentationTitle(),
                profile.terminalPreferences(), profile.mcpAccessEnabled(), profile.mcpAccessPreset(),
                profile.antiIdleSettings(), profile.keepaliveSettings(), profile.portForwardingRules());
    }

    private boolean commitConfigurationDraft(JFrame frame, Object editorOwner, ConfigurationTarget target,
                                             ConfigurationDraft baseline, ConfigurationDraft candidate) {
        var base = settings;
        var node = findNode(editorOwner);
        if (node != null) {
            try {
                if (editorOwner instanceof ServerNode server && baseline instanceof ConfigurationDraft.Profile(var previous)
                        && candidate instanceof ConfigurationDraft.Profile(var next)
                        && target.sourceId().equals(server.sourceId()) && target.nodeId().equals(next.id())
                        && previous.equals(server.profile()) && isEditableVisualProfile(server)) {
                    var tree = server.persisted()
                            ? GroupEdits.replaceProfile(base.configurationTree(),
                                    new EffectiveConnectionExplanation.ProfileIdentity(target.sourceId(), target.nodeId()), previous, next)
                            : withImportedProfileOverlay(base.configurationTree(), server, next);
                    return commitConnectionEdit(frame, frame, base, tree, () -> {
                        server.profile(next);
                        treeModel.nodeChanged(node);
                        refreshOpenTerminalVisuals();
                        if (sessionWorkspace.owner() == server) statusBarPanel.setStatusText("SERVER: " + next.name());
                    });
                }
                if (editorOwner instanceof GroupNode group && baseline instanceof ConfigurationDraft.Group previous
                        && candidate instanceof ConfigurationDraft.Group next && isUniqueLocalGroup(group)
                        && target.nodeId().equals(group.id())
                        && previous.equals(new ConfigurationDraft.Group(group.name(), group.authenticationSettings(), group.terminalPreferences()))) {
                    var tree = GroupEdits.replaceGroupSettings(base.configurationTree(), groupIdentity(group),
                            next.name(), next.authentication(), next.terminal());
                    return commitConnectionEdit(frame, frame, base, tree, () -> {
                        group.name(next.name());
                        group.authenticationSettings(next.authentication());
                        group.terminalPreferences(next.terminal());
                        treeModel.nodeChanged(node);
                        refreshOpenTerminalVisuals();
                        if (sessionWorkspace.owner() == group) statusBarPanel.setStatusText("GROUP: " + next.name());
                    });
                }
            } catch (IllegalArgumentException failure) {
                log.debug("Configuration draft no longer matches its source");
            }
        }
        configurationProblem(frame, "Save configuration", "EDIT_STALE",
                "This configuration target changed or is unavailable. Reopen its editor before saving.");
        return false;
    }

    private static ConfigurationTree withImportedProfileOverlay(ConfigurationTree tree, ServerNode server, SavedServerProfile profile) {
        var address = new OverlayAddress(server.sourceId(), server.importedHost().pattern());
        var sequences = tree.overlay(address.sourceId(), address.serverKey())
                .map(VirtualServerOverlay::sequenceEntries).orElse(List.of());
        var overlay = overlayFor(address, profile).withSequenceEntries(sequences);
        var overlays = new ArrayList<>(tree.virtualServerOverlays());
        for (int index = 0; index < overlays.size(); index++) {
            if (overlayMatches(overlays.get(index), address.sourceId(), address.serverKey())) {
                overlays.set(index, overlay);
                overlay = null;
                break;
            }
        }
        if (overlay != null) {
            overlays.add(overlay);
        }
        return tree.withVirtualServerOverlays(overlays);
    }

    private void refreshShellTimeouts(TimeoutWarningSound sound) {
        if (!shutdown.acceptsSessions()) return;
        for (var session : sessionWorkspace.sessions()) {
            session.coordinator().attentionWatch().tick();
            var warning = session.isRetiring() ? null : session.coordinator().shellTimeoutWarning();
            boolean foreground = session.terminalPanel().isShowing() && session.terminalPanel().isFocusOwner();
            if (warning != null && session.timeoutWarning() == null && !foreground && !displayAsleep
                    && session.coordinator().shellTimeoutSettings().backgroundSound()) {
                sound.play();
            }
            boolean alarmWasShown = warning != null && session.timeoutWarning() != null;
            if (!session.isRetiring() && (alarmWasShown
                    || session.coordinator().shellTimeoutSettings().hold()
                    == cz.auderis.audatty.settings.ShellTimeoutSettings.Hold.ON_DISPLAY_SLEEP)) {
                session.coordinator().runAutomaticShellHold(displayAsleep);
            }
            boolean available = !session.isRetiring() && session.coordinator().canHoldShell();
            session.updateHoldAvailability(available);
            String message = session.coordinator().shellTimeoutDiagnostic();
            long armed = session.coordinator().armedTmuxPanes();
            boolean held = !session.isRetiring() && session.coordinator().shellHeld();
            var changes = session.updateTimeout(warning, armed, held, message);
            if (changes.changed() || changes.holdChanged() || changes.diagnosticChanged()) {
                var row = findNode(session);
                if (row != null) treeModel.nodeChanged(row);
                if ((changes.diagnosticChanged() || changes.protectionChanged()) && sessionWorkspace.owner() == session) updateStatus(session);
            }
        }
        holdShellAction.setEnabled(selectedSession().map(session -> session.shellHoldAvailable()).orElse(false));
        refreshAttentionActions();
    }

    private void refreshOpenTerminalVisuals() {
        for (var session : sessionWorkspace.sessions()) {
            var row = findNode(session);
            if (row == null || !(row.getParent() instanceof DefaultMutableTreeNode parent)
                    || !(parent.getUserObject() instanceof ServerNode server)) continue;
            var previous = session.terminalPanel().preferences();
            var policy = effectiveSettings(server).terminalPreferences();
            session.coordinator().setShellTimeoutSettings(policy.shellTimeout());
            var effective = toTerminalPanelPreferences(policy);
            var visuals = new TerminalPanelPreferences(effective.fontFamily(), effective.fontSize(), effective.theme(),
                    effective.cursorStyle(), effective.fontRendering(), previous.pastePolicy(), effective.borderColor(),
                    effective.borderSize(), effective.tintColor(), effective.tintStrength(), effective.padding(), effective.font());
            if (!previous.equals(visuals)) {
                session.terminalPanel().applyPreferences(visuals);
                PresentationWindow.updateSourceAppearance(session.terminalPanel(), session.appearance());
            }
        }
    }

    /**
     * Persists the save settings state from the current view.
     */
    private void saveSettings(JFrame frame) {
        if (!shutdown.acceptsSessions() || !connectionSettingsWritable(frame)) {
            return;
        }
        publishMcpProfileAuthority();
        try {
            settings = new ApplicationSettings(settings.applicationName(), settings.lastHost(), settings.lastPort(), settings.lastUsername(), settings.lastPrivateKeyFile(), settings.scrollbackSize(), settings.terminalPreferences(), settings.configurationTree()
                                                                                                                                                                                                                                                .withInternalRoot(toConnectionGroup((GroupNode) internalRootTreeNode.getUserObject(), internalRootTreeNode))
                                                                                                                                                                                                                                                .withVirtualServerOverlays(virtualServerOverlays()), settings.mcpSettings(), settings.inputSequences(), settings.presentationSettings(), settings.sensitiveTextEntries())
                    .withUiLayoutSettings(uiLayoutSettingsForPersistence(frame))
                    .withSystemPreferences(settings.systemPreferences());
            settingsStore.save(settings);
            log.info("Connection profile settings saved groupCount={} serverCount={}", settings.rootGroup()
                                                                                               .groups()
                                                                                               .size(), settings.rootGroup()
                                                                                                                .servers()
                                                                                                                .size());
        } catch (IOException exception) {
            log.warn("Unable to save connection profile settings", exception);
            final String errorMessage = exception.getMessage();
            ResizableOptionPane.showMessageDialog(frame, errorMessage, "Settings Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private boolean isMcpProfile(ServerNode server) {
        return server.persisted() || "ssh-config".equals(server.sourceId());
    }

    private void publishMcpProfileAuthority() {
        var profiles = new HashMap<String, AppMcpProfileAuthority.Target>();
        var ambiguous = new HashSet<String>();
        var nodes = rootTreeNode.preorderEnumeration();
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

    private void persistMainWindowLayout(ApplicationSettings finalSettings) {
        try {
            settingsStore.save(finalSettings);
            log.info("Main window layout saved width={} height={} dividerLocation={}",
                    finalSettings.uiLayoutSettings()
                            .mainWindowWidth(),
                    finalSettings.uiLayoutSettings()
                            .mainWindowHeight(),
                    finalSettings.uiLayoutSettings()
                            .connectionManagerDividerLocation());
        } catch (IOException exception) {
            log.warn("Unable to save main window layout", exception);
        }
    }

    private UiLayoutSettings currentUiLayoutSettings(JFrame frame) {
        UiLayoutSettings fallback = settings.uiLayoutSettings();
        WindowPlacement main = mainWindowPlacement == null ? fallback.mainWindowPlacement()
                : mainWindowPlacement.snapshot().orElse(fallback.mainWindowPlacement());
        WindowPlacement overview = sessionOverview == null ? overviewPlacement
                : sessionOverview.placement().orElse(overviewPlacement);
        int width = main != null ? main.width() : frame == null || frame.getWidth() <= 0 ? fallback.mainWindowWidth() : frame.getWidth();
        int height = main != null ? main.height() : frame == null || frame.getHeight() <= 0 ? fallback.mainWindowHeight() : frame.getHeight();
        int dividerLocation = shellPanel == null || shellPanel.expandedDividerLocation() <= 0
                ? fallback.connectionManagerDividerLocation()
                : shellPanel.expandedDividerLocation();
        List<String> expandedKeys = connectionManagerModel == null || connectionTree == null
                ? fallback.expandedConnectionNodeKeys()
                : connectionManagerModel.expandedKeys(connectionTree);
        return new UiLayoutSettings(
                width,
                height,
                dividerLocation,
                fallback.rememberConnectionTreeExpansion(),
                expandedKeys,
                selectedConnectionNodeKey(),
                fallback.showFirstOpenSshAliasOnly(),
                shellPanel == null ? fallback.chromeVisibility() : shellPanel.chromeVisibility(),
                chromeBeforeCompact,
                main,
                overview);
    }

    /**
     * Loads the load settings state into the current view.
     */
    private ApplicationSettings loadSettings(JFrame frame) {
        try {
            ApplicationSettings loadedSettings = settingsStore.load();
            log.info("Application settings loaded into main window");
            return loadedSettings;
        } catch (IOException exception) {
            log.warn("Unable to load application settings; using defaults", exception);
            final String errorMessage = exception.getMessage();
            ResizableOptionPane.showMessageDialog(frame, errorMessage, "Settings Error", JOptionPane.ERROR_MESSAGE);
            return ApplicationSettings.defaults();
        }
    }

    private void expandAllRows() {
        for (int row = 0; row < connectionTree.getRowCount(); row++) {
            connectionTree.expandRow(row);
        }
    }

    /**
     * Converts the current state into the to terminal panel preferences representation.
     */
    private JMenu terminalSelectionMenu(JFrame owner) {
        var selection = new JMenu("Selection");
        var clear = selection.add(workspaceAction("Clear", () -> selectedSession().ifPresent(session -> session.terminalPanel().clearSelection())));
        var previous = selection.add(workspaceAction("Select previous", () -> selectedSession().ifPresent(session -> {
            if (!session.terminalPanel().restorePreviousSelection()) {
                configurationProblem(owner, "Select previous", "PREVIOUS_SELECTION_UNAVAILABLE",
                        "The previous selection is no longer available. Select a new range in the terminal.");
            }
        })));
        selection.addMenuListener(new javax.swing.event.MenuListener() {
            @Override public void menuSelected(javax.swing.event.MenuEvent event) {
                var terminal = selectedSession().map(session -> session.terminalPanel()).orElse(null);
                clear.setEnabled(terminal != null && terminal.hasSelection());
                previous.setEnabled(terminal != null && terminal.hasPreviousSelection());
            }

            @Override public void menuDeselected(javax.swing.event.MenuEvent event) {}
            @Override public void menuCanceled(javax.swing.event.MenuEvent event) {}
        });
        return selection;
    }

    private void showTerminalCapture(ActiveSessionNode session) {
        if (!sessionWorkspace.contains(session) || session.isRetiring()) return;
        TerminalCaptureDialog.show(windowFor(session), session.terminalPanel(), session.title(), fixedWidthFont(),
                dialog -> dialogPlacements.show(dialog, DialogPlacementPreferences.Type.TERMINAL_CAPTURE));
    }

    private Font fixedWidthFont() {
        return FixedWidthFonts.resolve(FontChoice.terminal(settings.terminalPreferences())).font();
    }

    private TerminalPanelPreferences toTerminalPanelPreferences(TerminalPreferences preferences) {
        TerminalTheme theme = preferences.theme() == TerminalThemeName.LIGHT ? TerminalTheme.light() : TerminalTheme.dark();
        return new TerminalPanelPreferences(preferences.fontFamily(), preferences.fontSize(), theme,
                toTerminalCursorStyle(preferences.cursorStyle()), toTerminalFontRendering(preferences.fontRenderingMode()),
                toTerminalPastePolicy(preferences.pastePolicy()), parseColor(preferences.borderColor()).orElse(null),
                preferences.borderSize() == null ? 0 : preferences.borderSize(), parseColor(preferences.tintColor()).orElse(null),
                preferences.tintStrength() == null ? 0 : preferences.tintStrength(), preferences.padding(),
                FixedWidthFonts.resolve(FontChoice.terminal(preferences)).font());
    }

    /**
     * Converts the current state into the to terminal cursor style representation.
     */
    private TerminalCursorStyle toTerminalCursorStyle(CursorStyle cursorStyle) {
        return switch (cursorStyle) {
            case BLOCK -> TerminalCursorStyle.BLOCK;
            case UNDERLINE -> TerminalCursorStyle.UNDERLINE;
            case BAR -> TerminalCursorStyle.BAR;
        };
    }

    /**
     * Converts the current state into the to terminal font rendering representation.
     */
    private TerminalFontRendering toTerminalFontRendering(FontRenderingMode fontRenderingMode) {
        return switch (fontRenderingMode) {
            case NORMAL -> TerminalFontRendering.NORMAL;
            case ANTIALIAS -> TerminalFontRendering.ANTIALIAS;
            case CLEAR_TYPE -> TerminalFontRendering.CLEAR_TYPE;
        };
    }

    /**
     * Converts the current state into the to terminal paste policy representation.
     */
    private TerminalPastePolicy toTerminalPastePolicy(PastePolicy pastePolicy) {
        return switch (pastePolicy) {
            case CONFIRM_MULTILINE -> TerminalPastePolicy.CONFIRM_MULTILINE;
            case PASTE_IMMEDIATELY -> TerminalPastePolicy.PASTE_IMMEDIATELY;
            case REJECT_MULTILINE -> TerminalPastePolicy.REJECT_MULTILINE;
        };
    }

    private int lineCount(String text) {
        return text == null || text.isEmpty() ? 0 : (int) text.chars()
                                                              .filter(character -> character == '\n')
                                                              .count() + 1;
    }

    /**
     * Coordinates the private key file helper behavior for the surrounding workflow.
     */
    private String privateKeyFile(SshConnectionParameters parameters) {
        return switch (parameters.authentication()) {
            case SshAuthentication.Password ignored -> "";
            case SshAuthentication.KeyboardInteractive ignored -> "";
            case SshAuthentication.AgentIdentity ignored -> "";
            case SshAuthentication.PublicKeyFile publicKey -> publicKey.privateKeyFile()
                                                                       .toString();
        };
    }

    /**
     * Coordinates the authentication helper behavior for the surrounding workflow.
     */
    private SavedServerAuthentication authentication(SshConnectionParameters parameters) {
        return switch (parameters.authentication()) {
            case SshAuthentication.Password ignored -> SavedServerAuthentication.PASSWORD;
            case SshAuthentication.KeyboardInteractive ignored -> SavedServerAuthentication.KEYBOARD_INTERACTIVE;
            case SshAuthentication.AgentIdentity ignored -> throw new IllegalArgumentException("Local SSH agent is unavailable in this desktop profile");
            case SshAuthentication.PublicKeyFile ignored -> SavedServerAuthentication.PUBLIC_KEY;
        };
    }

    /**
     * Parses the parse color value from user or protocol input.
     */
    private Optional<Color> parseColor(String text) {
        if (text == null || text.isBlank()) {
            return Optional.empty();
        }
        return Optional.of(Color.decode(text));
    }

}
