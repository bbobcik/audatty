package cz.auderis.audatty.app.gui.sftp;

import cz.auderis.audatty.app.diagnostics.UserDiagnostic;
import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;
import cz.auderis.audatty.app.gui.mcp.WindowsTaskbarAttention;
import cz.auderis.audatty.app.gui.connection.ServerNode;
import cz.auderis.audatty.app.gui.session.ActiveSessionNode;
import cz.auderis.audatty.app.gui.session.SessionWorkspace;
import cz.auderis.audatty.app.mcp.AppMcpSessionRegistry;
import cz.auderis.audatty.app.semantic.SessionCurrentDirectory;
import cz.auderis.audatty.app.session.ExecutionContext;
import cz.auderis.audatty.app.sftp.SftpInitialDirectory;
import cz.auderis.audatty.app.sftp.SftpTransferActivity;
import cz.auderis.audatty.settings.SftpNavigationPreferences;
import cz.auderis.audatty.settings.SftpNavigationPreferences.EndpointKey;
import cz.auderis.audatty.ssh.SftpEndpoint;
import cz.auderis.audatty.ssh.SftpTransferService;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import java.awt.Component;
import java.awt.KeyboardFocusManager;
import java.awt.Window;
import java.time.Instant;
import java.util.HashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.BooleanSupplier;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.tree.DefaultMutableTreeNode;
import org.slf4j.Logger;

/** Owns the open SFTP dialogs and the reviewed, attempt-bound transfer targets. */
public final class DesktopTransfers {
    public interface Desktop {
        boolean acceptsSessions();
        JFrame mainFrame();
        void refreshActions();
        SftpNavigationPreferences sftpNavigation();
        boolean updateSftpNavigation(java.util.function.UnaryOperator<SftpNavigationPreferences> change, boolean persistNow);
        boolean flashSftpCompletion(ActiveSessionNode session, ServerNode profile);
        void sftpCompletionMessage(String summary);
        void place(JDialog window);
        SessionWorkspace sessions();
        Optional<ServerNode> serverFor(Object target);
        boolean inventoryCurrent(ServerNode server);
        Optional<SshConnectionParameters> parameters(Window owner, ServerNode server, BooleanSupplier permitted);
        DefaultMutableTreeNode findNode(Object target);
        ExecutionContext.Environment displayedEnvironment(ServerNode server);
        void problem(Component owner, String operation, String reason, String recovery);
    }

    private final Desktop desktop;
    private final SftpTransferService sftpTransferService;
    private final AppMcpSessionRegistry mcpSessionRegistry;
    private final Logger log;
    private final Set<SftpTransferDialog> sftpDialogs = new HashSet<>();
    private final Map<String, SessionTransfer> sessionTransfers = new HashMap<>();
    private final Map<String, SessionSftpPresentation.Mode> preferredModes = new HashMap<>();
    private final Set<String> openingSessions = new HashSet<>();

    private record SessionTransfer(SftpSessionTarget target, SftpWorkspace workspace,
                                   SessionSftpPresentation presentation, SftpTransferDialog dialog) {}

    public DesktopTransfers(Desktop desktop, SftpTransferService sftpTransferService, AppMcpSessionRegistry registry, Logger log) {
        this.desktop = desktop;
        this.sftpTransferService = sftpTransferService;
        this.mcpSessionRegistry = registry;
        this.log = log;
    }

    public boolean hasPendingWork() {
        return sftpDialogs.stream().anyMatch(SftpTransferDialog::hasPendingWork)
                || sessionTransfers.values().stream().anyMatch(transfer -> transfer.workspace().hasPendingWork());
    }

    public CompletableFuture<Void> closeDialogs() {
        var profiles = List.copyOf(sftpDialogs).stream().map(SftpTransferDialog::closeAsync);
        var sessions = List.copyOf(sessionTransfers.values()).stream().map(transfer -> transfer.workspace().closeAsync());
        return CompletableFuture.allOf(java.util.stream.Stream.concat(profiles, sessions).map(CompletionStage::toCompletableFuture)
                .toArray(CompletableFuture<?>[]::new));
    }

    public void openSftpTransfer(JFrame frame, ServerNode serverNode) {
        if (!desktop.acceptsSessions()) {
            return;
        }
        log.info("Open SFTP transfer requested serverId={} name={} host={}", serverNode.profile().id(), serverNode.profile().name(), serverNode.profile().host());
        desktop.parameters(frame, serverNode, () -> true).filter(_ -> desktop.acceptsSessions()).ifPresent(parameters -> {
            var dialog = sftpDialog(activity -> recordSftpTransferActivity(serverNode, activity));
            dialog.navigateWith(navigationCatalog(), new EndpointKey(serverNode.profile().id(),
                    parameters.host(), parameters.port(), parameters.username()));
            dialog.noticeWith(summary -> publishSftpNotice(null, serverNode, summary));
            dialog.showProfile(frame, parameters, serverNode.profile().name(), sftpAppearance(serverNode));
        });
    }

    private SftpNavigation.Catalog navigationCatalog() {
        return new SftpNavigation.Catalog(desktop::sftpNavigation, desktop::updateSftpNavigation);
    }

    private SftpTransferDialog sftpDialog(java.util.function.Consumer<SftpTransferActivity> activities) {
        var dialog = new SftpTransferDialog(sftpTransferService, activities, SftpAppearances.profile(null, null, ExecutionContext.Environment.UNSPECIFIED));
        dialog.placeWith(window -> desktop.place(window));
        sftpDialogs.add(dialog);
        dialog.onClosed(() -> sftpDialogs.remove(dialog));
        return dialog;
    }

    private Optional<SessionCurrentDirectory> reviewableSftpDirectory(
            ActiveSessionNode session, SshConnectionParameters parameters, BooleanSupplier live) {
        if (session == null || !desktop.sessions().contains(session)) {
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
     * Records the record sftp transfer activity observation for diagnostics and semantic state.
     */
    private void recordSftpTransferActivity(ServerNode serverNode, SftpTransferActivity activity) {
        DefaultMutableTreeNode serverTreeNode = desktop.findNode(serverNode);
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

    public Optional<UserDiagnostic> sessionSftpBlocker(ActiveSessionNode session) {
        if (session == null || !desktop.sessions().contains(session) || !session.coordinator().captureInputTarget().getAsBoolean()) {
            return Optional.of(UserDiagnostic.safe("Open SFTP", "Select a connected session, or reconnect the current session."));
        }
        var server = desktop.serverFor(session).filter(desktop::inventoryCurrent).orElse(null);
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

    public void openInspectorSftp(Window frame, ActiveSessionNode session,
                                   SessionCurrentDirectory directory) {
        var existing = session == null ? null : sessionTransfers.get(session.id());
        if (existing != null && existing.target().current().getAsBoolean() && !existing.workspace().isClosed()) {
            if (existing.workspace().interactionOpen()) return;
            if (directory != null && SftpTransferDialog.confirmDirectory(frame, session.targetLabel(), directory)) {
                existing.workspace().applyReviewedDirectory(directory);
            }
            if (existing.presentation().state() == SessionSftpPresentation.State.WINDOW) existing.dialog().reveal();
            else existing.workspace().focusFiles();
            return;
        }
        openSessionWorkspace(frame, session, directory);
    }

    public SessionSftpPresentation.State sftpState(ActiveSessionNode session) {
        var existing = session == null ? null : sessionTransfers.get(session.id());
        return existing == null ? SessionSftpPresentation.State.CLOSED : existing.presentation().state();
    }

    public String sftpActionLabel(ActiveSessionNode session) {
        var existing = sessionTransfers.get(session.id());
        if (existing == null) return SessionSftpPresentation.State.CLOSED.action();
        String action = existing.presentation().state().action();
        return existing.workspace().completionPending() ? action + " · SFTP result ready" : action;
    }

    public void toggleSessionSftp(Window owner, ActiveSessionNode session) {
        var existing = sessionTransfers.get(session.id());
        if (existing != null && existing.target().current().getAsBoolean() && !existing.workspace().isClosed()) {
            existing.presentation().toggle();
            refreshSessionTools(session);
        } else {
            openSessionWorkspace(owner, session, null);
        }
    }

    public boolean separateForFullScreen(ActiveSessionNode session) {
        var existing = sessionTransfers.get(session.id());
        if (existing == null) return true;
        if (!existing.presentation().separateForFullScreen()) return false;
        refreshSessionTools(session);
        return true;
    }

    public CompletionStage<Void> closeSessionSftp(ActiveSessionNode session) {
        preferredModes.remove(session.id());
        var existing = sessionTransfers.get(session.id());
        return existing == null ? CompletableFuture.completedFuture(null) : existing.workspace().closeAsync();
    }

    private void openSessionWorkspace(Window frame, ActiveSessionNode session, SessionCurrentDirectory directory) {
        var blocker = sessionSftpBlocker(session);
        if (blocker.isPresent()) {
            desktop.problem(frame, "Open SFTP", "SFTP_TARGET_UNAVAILABLE", blocker.get().message());
            return;
        }
        if (!openingSessions.add(session.id())) return;
        var existing = sessionTransfers.get(session.id());
        if (existing == null) {
            finishOpen(frame, session, directory);
            return;
        }
        existing.workspace().closeAsync().whenComplete((ignored, failure) -> javax.swing.SwingUtilities.invokeLater(() -> {
            if (failure == null) finishOpen(frame, session, directory);
            else openingSessions.remove(session.id());
        }));
    }

    private void finishOpen(Window frame, ActiveSessionNode session, SessionCurrentDirectory directory) {
        try {
            if (sessionSftpBlocker(session).isPresent()) return;
            openVerifiedWorkspace(frame, session, directory);
        } finally {
            openingSessions.remove(session.id());
        }
    }

    private void openVerifiedWorkspace(Window frame, ActiveSessionNode session, SessionCurrentDirectory directory) {
        var server = desktop.serverFor(session).orElseThrow();
        var reviewed = server.profile();
        BooleanSupplier live = session.coordinator().captureInputTarget();
        BooleanSupplier permitted = () -> live.getAsBoolean() && desktop.acceptsSessions() && server.profile() == reviewed
                && sessionSftpBlocker(session).isEmpty();
        if (directory != null && !SftpTransferDialog.confirmDirectory(frame, session.targetLabel(), directory)) {
            return;
        }
        desktop.parameters(frame, server, permitted)
                .filter(parameters -> permitted.getAsBoolean())
                .filter(parameters -> session.coordinator().executionContext().binding().filter(binding ->
                        binding.host().equalsIgnoreCase(parameters.host()) && binding.port() == parameters.port()
                                && binding.account().equals(parameters.username())).isPresent())
                .ifPresent(parameters -> {
                    var latest = reviewableSftpDirectory(session, parameters, permitted);
                    var target = sftpTarget(session).orElseThrow();
                    var opening = SftpWorkspace.Opening.session(frame, parameters, latest.filter(candidate -> candidate.equals(directory)),
                            () -> reviewableSftpDirectory(session, parameters, permitted), target,
                            () -> desktop.sessions().sessions().stream().sorted(java.util.Comparator.comparingLong(ActiveSessionNode::ordinal))
                                    .flatMap(candidate -> sftpTarget(candidate).stream()).toList(),
                            SftpAppearances.profile(null, null, ExecutionContext.Environment.UNSPECIFIED),
                            session.coordinator()::recordSftpTransferActivity);
                    mountSessionWorkspace(session, target, opening);
                });
    }

    private void mountSessionWorkspace(ActiveSessionNode session, SftpSessionTarget target, SftpWorkspace.Opening opening) {
        var workspace = new SftpWorkspace(opening, sftpTransferService);
        workspace.configureNavigation(navigationCatalog(), target.endpointKey());
        workspace.noticeWith(summary -> publishSftpNotice(session, null, summary), () -> refreshSessionTools(session));
        var dialog = new SftpTransferDialog(sftpTransferService, opening.activity(), opening.defaultAppearance());
        dialog.placeWith(desktop::place);
        var presentation = new SessionSftpPresentation(new SessionSftpPresentation.Hosts() {
            @Override public void attach(SessionSftpPresentation.Mode mode, boolean focus) {
                boolean overlay = mode == SessionSftpPresentation.Mode.OVERLAY;
                workspace.setOverlay(overlay);
                if (overlay) {
                    session.view().mountSftpOverlay(workspace.component());
                    if (focus) workspace.focusFiles();
                } else {
                    dialog.attach(desktop.mainFrame(), workspace, focus);
                }
            }

            @Override public void detach(SessionSftpPresentation.Mode mode) {
                if (mode == SessionSftpPresentation.Mode.OVERLAY) session.view().unmountSftpOverlay(workspace.component());
                else dialog.detach();
            }
        }, () -> !workspace.interactionOpen(), preferredModes.getOrDefault(session.id(), SessionSftpPresentation.Mode.WINDOW));
        var transfer = new SessionTransfer(target, workspace, presentation, dialog);
        sessionTransfers.put(session.id(), transfer);
        workspace.onClosing(() -> {
            if (!session.isRetiring()) preferredModes.put(session.id(), presentation.preferred());
            presentation.close();
            refreshSessionTools(session);
            if (workspace.shouldRestoreFocusOnClose() && session.terminalPanel().isShowing()) {
                session.terminalPanel().requestFocusInWindow();
            }
        });
        workspace.onClosed(() -> sessionTransfers.remove(session.id(), transfer));
        presentation.toggle();
        workspace.start();
        refreshSessionTools(session);
    }

    private void refreshSessionTools(ActiveSessionNode session) {
        if (session.isRetiring() || !desktop.acceptsSessions()) return;
        session.view().refreshTools();
        desktop.refreshActions();
    }

    private void publishSftpNotice(ActiveSessionNode session, ServerNode profile, String summary) {
        if (!desktop.acceptsSessions() || session != null && session.isRetiring()) return;
        String identity = session == null ? "SFTP" : "SFTP #" + session.ordinal();
        desktop.sftpCompletionMessage(identity + " · " + summary);
        boolean background = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusedWindow() == null;
        boolean flash = com.sun.jna.Platform.isWindows() && desktop.flashSftpCompletion(session, profile);
        SftpCompletionNotice.backgroundCue(background, flash, () -> {
            try {
                WindowsTaskbarAttention.pulse(desktop.mainFrame());
            } catch (RuntimeException | LinkageError failure) {
                desktop.sftpCompletionMessage(OperationDiagnostics.report(log, "Flash SFTP notification", "SFTP_FLASH_UNAVAILABLE",
                        "Windows taskbar flashing is unavailable. Check the completion notice in SFTP."));
            }
        });
    }

    private Optional<SftpSessionTarget> sftpTarget(ActiveSessionNode session) {
        if (sessionSftpBlocker(session).isPresent()) return Optional.empty();
        var server = desktop.serverFor(session).orElseThrow();
        var profile = server.profile();
        var attempt = session.coordinator().captureInputTarget();
        var openingBinding = session.coordinator().executionContext().binding().orElseThrow();
        var fingerprint = openingBinding.verifiedPath().getLast().hostKeyFingerprint();
        var key = new EndpointKey(profile.id(), openingBinding.host(), openingBinding.port(), openingBinding.account());
        var activityAttempt = session.coordinator().verifiedSftpAttempt();
        BooleanSupplier current = () -> attempt.getAsBoolean() && desktop.acceptsSessions() && server.profile() == profile
                && sessionSftpBlocker(session).isEmpty();
        return Optional.of(new SftpSessionTarget(session.id(), session.targetLabel(), current, owner ->
                desktop.parameters(owner, server, current)
                        .filter(parameters -> current.getAsBoolean()
                                && session.coordinator().executionContext().binding().filter(binding ->
                                        binding.host().equalsIgnoreCase(parameters.host()) && binding.port() == parameters.port()
                                                && binding.account().equals(parameters.username())).isPresent())
                        .map(parameters -> new SftpEndpoint.Remote(parameters, fingerprint)),
                remote -> reviewableSftpDirectory(session, remote.parameters(), current),
                session.coordinator()::recordSftpTransferActivity, sftpAppearance(server), fingerprint,
                () -> mcpSessionRegistry.captureSftpActivity(session.id(), session.coordinator(), activityAttempt), key));
    }

    private SftpPaneAppearance sftpAppearance(ServerNode server) {
        var own = server.profile().terminalPreferences();
        return SftpAppearances.profile(own.borderColor(), own.borderSize(), desktop.displayedEnvironment(server));
    }
}
