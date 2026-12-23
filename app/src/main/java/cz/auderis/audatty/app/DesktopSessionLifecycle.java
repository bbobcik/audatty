package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.session.DesktopSessionRegistration;
import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;
import cz.auderis.audatty.app.diagnostics.UserDiagnostic;
import cz.auderis.audatty.app.gui.connection.ConnectionNodeKey;
import cz.auderis.audatty.app.gui.connection.SavedConnectionAdmission;
import cz.auderis.audatty.app.gui.connection.ServerNode;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.app.gui.session.ActiveSessionNode;
import cz.auderis.audatty.app.gui.session.SessionTerminalFactory;
import cz.auderis.audatty.app.gui.session.SessionWorkspace;
import cz.auderis.audatty.app.gui.shell.DetachedSessionWindow;
import cz.auderis.audatty.app.gui.shell.MainWindowKeyBindings;
import cz.auderis.audatty.app.gui.shell.WorkspacePanel;
import cz.auderis.audatty.app.mcp.AppMcpSessionRegistry;
import cz.auderis.audatty.app.policy.TerminalFeaturePolicyService;
import cz.auderis.audatty.app.session.ExecutionContext;
import cz.auderis.audatty.settings.EffectiveConnectionSettings;
import cz.auderis.audatty.settings.WindowPlacement;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import cz.auderis.audatty.ssh.SshShellSessionConnector;
import cz.auderis.audatty.terminal.swing.TerminalPasteReviewRequest;
import org.slf4j.Logger;

import javax.swing.Action;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.util.Optional;
import java.util.concurrent.CompletionStage;
import java.util.function.BooleanSupplier;

/** Owns desktop session construction, window transitions, and retirement on the EDT. */
final class DesktopSessionLifecycle {
    interface Connections {
        boolean removed(ServerNode server);
        boolean admit(Window owner, ServerNode server);
        boolean current(ServerNode server);
        Optional<SshConnectionParameters> parameters(Window owner, ServerNode server, BooleanSupplier permitted,
                                                       SavedConnectionAdmission.Target target);
        EffectiveConnectionSettings effective(ServerNode server);
        ExecutionContext.Environment environment(ServerNode server);
        ConnectionNodeKey key(ServerNode server);
        Optional<SavedConnectionAdmission.Target> resolve(ServerNode server);
        boolean current(SavedConnectionAdmission.Target target);
    }

    interface Rows {
        boolean contains(ActiveSessionNode session);
        boolean contains(ServerNode server);
        ServerNode parent(ActiveSessionNode session);
        void add(ServerNode server, ActiveSessionNode session);
        void changed(ActiveSessionNode session);
        void reveal(ActiveSessionNode session);
        void recordSelected(String sessionId);
        void showApplication();
        void retirementCompleted(ActiveSessionNode session, Throwable failure);
    }

    interface Presentation {
        boolean acceptsSessions();
        /** True while a lockout safety net of the session may still restore its server. */
        default boolean safetyNetRunning(ActiveSessionNode session) { return false; }
        boolean canActivateDocked(boolean focus);
        boolean canLeaveEditor();
        Component localFocus();
        void status(ActiveSessionNode session);
        void statusText(String text);
        void refreshActions();
        void installTools(ActiveSessionNode session);
        void untrackDisplay(ActiveSessionNode session);
        void installDetachedActions(DetachedSessionWindow window, ActiveSessionNode session);
        Action workspaceAction(String name, Runnable operation);
        void capture(ActiveSessionNode session);
        void diagnostic(ActiveSessionNode session, UserDiagnostic diagnostic);
        void problem(Window owner, String operation, String reason, String recovery);
        void prompt(ActiveSessionNode session, JDialog dialog);
        void specialKeyMode(boolean sentToServer);
        void stopPresentation(ActiveSessionNode session);
        CompletionStage<Void> closeSessionSftp(ActiveSessionNode session);
    }

    private final JFrame frame;
    private final WorkspacePanel panel;
    private final DesktopSessionInteraction interaction;
    private final AppMcpSessionRegistry registry;
    private final Connections connections;
    private final Rows rows;
    private final Presentation presentation;
    private final Logger log;
    private final SessionWorkspace workspace;
    private final DesktopSessionRegistration registration;

    DesktopSessionLifecycle(JFrame frame, WorkspacePanel panel, DesktopSessionInteraction interaction,
                            AppMcpSessionRegistry registry, Connections connections, Rows rows,
                            Presentation presentation, SessionTerminalFactory terminals,
                            SshShellSessionConnector connector, TerminalFeaturePolicyService featurePolicy, Logger log) {
        this.frame = frame;
        this.panel = panel;
        this.interaction = interaction;
        this.registry = registry;
        this.connections = connections;
        this.rows = rows;
        this.presentation = presentation;
        this.log = log;
        workspace = new SessionWorkspace(panel, retirementEffects(), windowEffects());
        registration = new DesktopSessionRegistration(workspace, terminals, connector, featurePolicy, registry,
                registrationDesktop(), log);
    }

    SessionWorkspace workspace() { return workspace; }

    Optional<ActiveSessionNode> open(Window owner, ServerNode server, Optional<SshConnectionParameters> explicit,
                                     BooleanSupplier permitted, boolean activate, SavedConnectionAdmission.Target target) {
        if (!presentation.acceptsSessions() || connections.removed(server) || !permitted.getAsBoolean()) return Optional.empty();
        log.info("Open SSH session requested serverId={} name={} explicitParameters={}", server.profile().id(), server.profile().name(), explicit.isPresent());
        if (!connections.admit(owner, server)) return Optional.empty();
        BooleanSupplier loginPermitted = () -> presentation.acceptsSessions() && !connections.removed(server)
                && permitted.getAsBoolean() && connections.current(server);
        var parameters = explicit.isPresent() ? explicit : connections.parameters(owner, server, loginPermitted, target);
        if (parameters.isEmpty() || !loginPermitted.getAsBoolean() || !rows.contains(server)) {
            log.debug("Open SSH session cancelled before parameters were available serverId={} name={}", server.profile().id(), server.profile().name());
            return Optional.empty();
        }
        var effective = target == null ? connections.effective(server) : target.settings();
        return Optional.of(registration.open(server.profile(), effective,
                () -> target == null ? connections.environment(server) : target.environment(),
                () -> server.isTemporary() ? null : connections.key(server), () -> server.inventoryTarget() != null,
                parameters.get(), loginPermitted, activate, session -> rows.add(server, session)));
    }

    boolean activate(ActiveSessionNode session, boolean focus) { return workspace.activate(session, focus); }
    boolean detach(ActiveSessionNode session, WindowPlacement placement, boolean focus) { return workspace.detach(session, placement, focus); }
    boolean reattach(ActiveSessionNode session, boolean focus) { return workspace.reattach(session, focus); }
    boolean canMove(ActiveSessionNode session) { return workspace.canMove(session); }
    boolean canDock(ActiveSessionNode session, Window detached) { return workspace.canDock(session, detached); }

    Window windowFor(ActiveSessionNode session) {
        var fullScreen = interaction.fullScreen().host(session.terminalPanel());
        return fullScreen != null ? fullScreen : sessionWindow(session);
    }

    JFrame sessionWindow(ActiveSessionNode session) {
        return workspace.detachedWindow(session).map(JFrame.class::cast).orElse(frame);
    }

    void focusTerminal(Window owner, ActiveSessionNode session) {
        if (owner instanceof JFrame ownerFrame) ownerFrame.setExtendedState(ownerFrame.getExtendedState() & ~java.awt.Frame.ICONIFIED);
        if (!owner.isFocused()) {
            owner.toFront();
            // An in-window request alone cannot transfer focus from a detached terminal.
            if (session.terminalPanel().isShowing() && windowFor(session) == owner) {
                session.terminalPanel().requestFocus();
            }
        }
        if (!session.terminalPanel().requestFocusInWindow()) {
            SwingUtilities.invokeLater(() -> {
                if (workspace.contains(session) && windowFor(session) == owner && session.terminalPanel().isShowing()) {
                    session.terminalPanel().requestFocusInWindow();
                }
            });
        }
    }

    void reconnect(ActiveSessionNode session, BooleanSupplier permitted) {
        var server = rows.parent(session);
        if (server != null && !connections.removed(server)) {
            session.coordinator().reconnect(() -> workspace.contains(session)
                    && !connections.removed(server) && permitted.getAsBoolean());
        }
    }

    /** Reconnects when parameters are retained. After a failed first attempt it resolves the profile and credentials again. */
    void reconnectOrRetry(ActiveSessionNode session) {
        var coordinator = session.coordinator();
        if (coordinator.canReconnect()) {
            reconnect(session, () -> true);
            return;
        }
        var server = rows.parent(session);
        if (server == null || !workspace.contains(session) || !coordinator.canRetry() || connections.removed(server)) return;
        var target = server.isTemporary() ? null : connections.resolve(server).orElse(null);
        if (target == null && !server.isTemporary()) return;
        var owner = windowFor(session);
        if (!connections.admit(owner, server)) return;
        BooleanSupplier profileCurrent = () -> presentation.acceptsSessions() && !connections.removed(server)
                && connections.current(server) && (target == null || connections.current(target));
        BooleanSupplier permitted = () -> profileCurrent.getAsBoolean() && workspace.contains(session) && coordinator.canRetry();
        var parameters = connections.parameters(owner, server, permitted, target).orElse(null);
        if (parameters == null || !permitted.getAsBoolean()) return;
        log.info("Retry SSH session requested sessionId={} title={}", session.id(), session.title());
        if (sameDestination(session, parameters, target)) {
            coordinator.connect(parameters);
            return;
        }
        // Session labels and MCP authority are bound to the original destination, so an edited profile needs a new session.
        open(owner, server, Optional.of(parameters), profileCurrent, true, target).ifPresent(replacement -> {
            if (session.commandEditor() == null) close(session);
        });
    }

    private static boolean sameDestination(ActiveSessionNode session, SshConnectionParameters parameters,
                                           SavedConnectionAdmission.Target target) {
        var coordinator = session.coordinator();
        return (target == null || target.environment() == coordinator.executionContext().environment())
                && coordinator.semanticStateSource().snapshot().identity()
                .filter(identity -> identity.remoteHost().equals(parameters.host()) && identity.remotePort() == parameters.port()
                        && identity.username().equals(parameters.username())).isPresent();
    }

    boolean requestClose(Window owner, ActiveSessionNode session) {
        if (!workspace.contains(session) || !confirmClose(owner, session) || !workspace.contains(session)) return false;
        close(session);
        return true;
    }

    /** Disconnects once the user confirms; every user-initiated disconnect passes through here. */
    void requestDisconnect(Window owner, ActiveSessionNode session) {
        if (!workspace.contains(session) || !session.coordinator().canDisconnect()) return;
        String question = "Disconnect " + session.displayLabel() + "?\n"
                + "The remote shell will end, and programs running in it may stop."
                + countdownNotice(presentation.safetyNetRunning(session));
        if (!ResizableOptionPane.confirm(owner, question, "Disconnect Session", "Disconnect", JOptionPane.WARNING_MESSAGE)) {
            log.debug("Disconnect SSH session prompt declined sessionId={} title={}", session.id(), session.title());
            return;
        }
        if (!workspace.contains(session)) return;
        log.info("Disconnect SSH session confirmed sessionId={} title={}", session.id(), session.title());
        session.coordinator().disconnect();
    }

    CompletionStage<Void> close(ActiveSessionNode session) {
        var cleanup = retire(session);
        presentation.refreshActions();
        return cleanup;
    }

    CompletionStage<Void> retire(ActiveSessionNode session) { return workspace.retire(session); }

    private boolean confirmClose(Window owner, ActiveSessionNode session) {
        boolean countdown = presentation.safetyNetRunning(session);
        if (session.coordinator().hasPendingCleanup() || session.pendingConnection() || countdown) {
            boolean confirmed = ResizableOptionPane.confirm(owner,
                    "Close active session " + session.displayLabel() + "?" + countdownNotice(countdown),
                    "Close Session", "Close Session", JOptionPane.WARNING_MESSAGE);
            if (!confirmed) {
                log.debug("Close active SSH session prompt declined sessionId={} title={}", session.id(), session.title());
                return false;
            }
            log.info("Close active SSH session confirmed sessionId={} title={}", session.id(), session.title());
        }
        return true;
    }

    private static String countdownNotice(boolean running) {
        return running ? "\nA lockout safety net is still counting down on the server. This does not stop it." : "";
    }

    private void retirementStarted(ActiveSessionNode session) {
        boolean committed = workspace.isCommitted(session);
        interaction.refreshInputWindows(session);
        rows.changed(session);
        var detached = workspace.removeDetached(session);
        if (detached != null) detached.dispose();
        if (session.commandEditor() != null) session.commandEditor().dispose();
        if (workspace.owner() == session) {
            workspace.clear();
            workspace.owner(null);
            workspace.publishSelection(null);
            if (presentation.acceptsSessions()) rows.showApplication();
        } else if (committed) {
            workspace.publishSelection(workspace.selectedSession().orElse(null));
        }
        if (interaction.searchSession() == session) interaction.closeFindDialog();
        presentation.stopPresentation(session);
        session.forEachDialog(JDialog::dispose);
    }

    private void retirementCompleted(ActiveSessionNode session, Throwable failure) {
        rows.retirementCompleted(session, failure);
        presentation.refreshActions();
    }

    private void prepareMount(ActiveSessionNode session, boolean focus) {
        if (workspace.owner() != session) interaction.fullScreen().exitFrom(frame);
        if (!focus && workspace.selectedSession().filter(previous -> previous != session && previous.terminalPanel().isFocusOwner()).isPresent()) {
            presentation.localFocus().requestFocusInWindow();
        }
        if (interaction.searchSession() != session && interaction.searchSession() != null && windowFor(interaction.searchSession()) == frame) interaction.closeFindDialog();
    }

    private void publish(ActiveSessionNode session) {
        String id = session == null ? "" : session.id();
        registry.select(id);
        rows.recordSelected(id);
    }

    private DetachedSessionWindow createWindow(ActiveSessionNode session) {
        var returnToMain = presentation.workspaceAction("Return Session to Main Window", () -> reattach(session, true));
        var close = presentation.workspaceAction("Close Session…", () -> requestClose(windowFor(session), session));
        var window = new DetachedSessionWindow(frame, session.view(), returnToMain, close);
        MainWindowKeyBindings.bindWorkspaceCommand(window, "session.window", KeyEvent.VK_B, returnToMain);
        MainWindowKeyBindings.bindWorkspaceCommand(window, "session.close", KeyEvent.VK_W, close);
        window.setTitle(session.displayLabel());
        presentation.installDetachedActions(window, session);
        return window;
    }

    private void showPlaceholder(ActiveSessionNode session) {
        var placeholder = new javax.swing.JPanel(new net.miginfocom.swing.MigLayout("insets 12, fillx", "[0,grow,fill]", ""));
        var label = new javax.swing.JLabel(session.locationLabel() + " is in a separate window");
        label.putClientProperty("html.disable", true);
        placeholder.add(label, "wrap");
        placeholder.add(new javax.swing.JButton(presentation.workspaceAction("Show Session Window", () -> activate(session, true))), "left, split 2");
        placeholder.add(new javax.swing.JButton(presentation.workspaceAction("Return Session to Main Window", () -> reattach(session, true))), "left");
        workspace.showConfiguration(placeholder);
        presentation.statusText(session.displayLabel() + " · Separate window");
    }

    private SessionWorkspace.RetirementEffects retirementEffects() {
        return new SessionWorkspace.RetirementEffects() {
            @Override public void withdraw(ActiveSessionNode session) { registry.remove(session.id()); }
            @Override public void beforeRetirement(ActiveSessionNode session) {
                presentation.untrackDisplay(session);
                interaction.fullScreen().exitFor(session.terminalPanel());
            }
            @Override public CompletionStage<Void> close(ActiveSessionNode session) {
                var sftp = presentation.closeSessionSftp(session);
                var shell = session.coordinator().closeAsync();
                return java.util.concurrent.CompletableFuture.allOf(sftp.toCompletableFuture(), shell.toCompletableFuture());
            }
            @Override public void retirementStarted(ActiveSessionNode session) { DesktopSessionLifecycle.this.retirementStarted(session); }
            @Override public void retirementCompleted(ActiveSessionNode session, Throwable failure) { DesktopSessionLifecycle.this.retirementCompleted(session, failure); }
        };
    }

    private SessionWorkspace.WindowEffects windowEffects() {
        return new SessionWorkspace.WindowEffects() {
            @Override public boolean acceptsSessions() { return presentation.acceptsSessions(); }
            @Override public boolean canActivateDocked(boolean focus) { return presentation.canActivateDocked(focus); }
            @Override public boolean canLeaveEditor() { return presentation.canLeaveEditor(); }
            @Override public boolean hasRow(ActiveSessionNode session) { return rows.contains(session); }
            @Override public void prepareMount(ActiveSessionNode session, boolean focus) { DesktopSessionLifecycle.this.prepareMount(session, focus); }
            @Override public void mounted(ActiveSessionNode session) { presentation.status(session); }
            @Override public void reveal(ActiveSessionNode session) { rows.reveal(session); }
            @Override public void publish(ActiveSessionNode session) { DesktopSessionLifecycle.this.publish(session); }
            @Override public void focus(ActiveSessionNode session, Window owner) { focusTerminal(owner == null ? windowFor(session) : owner, session); }
            @Override public void refresh() { presentation.refreshActions(); }
            @Override public void exitFullScreen(ActiveSessionNode session) { interaction.fullScreen().exitFor(session.terminalPanel()); }
            @Override public DetachedSessionWindow createWindow(ActiveSessionNode session) { return DesktopSessionLifecycle.this.createWindow(session); }
            @Override public void showPlaceholder(ActiveSessionNode session) { DesktopSessionLifecycle.this.showPlaceholder(session); }
            @Override public void validateMain() { frame.validate(); }
            @Override public void moveFailed(ActiveSessionNode session, boolean returning) {
                if (returning) presentation.problem(workspace.detachedWindow(session).<Window>map(window -> window).orElse(frame), "Return session", "SESSION_RETURN_FAILED",
                        "The session is still in its own window. Try returning it again.");
                else presentation.problem(frame, "Move session", "SESSION_MOVE_FAILED",
                        "The session is still in its previous location. Try moving it again.");
            }
        };
    }

    private DesktopSessionRegistration.Desktop registrationDesktop() {
        return new DesktopSessionRegistration.Desktop() {
            @Override public Window windowFor(ActiveSessionNode session) { return DesktopSessionLifecycle.this.windowFor(session); }
            @Override public Optional<TerminalPasteReviewRequest.Draft> reviewPaste(ActiveSessionNode session, TerminalPasteReviewRequest request) { return interaction.reviewPaste(windowFor(session), session, request); }
            @Override public void showPrompt(ActiveSessionNode session, JDialog dialog) { presentation.prompt(session, dialog); }
            @Override public void problem(Window owner, String operation, String reason, String recovery) { presentation.problem(owner, operation, reason, recovery); }
            @Override public void capture(ActiveSessionNode session) { presentation.capture(session); }
            @Override public Action fullScreenAction(ActiveSessionNode session) { return interaction.terminalFullScreenContextAction(session); }
            @Override public void installTools(ActiveSessionNode session) { presentation.installTools(session); }
            @Override public void refreshActions() { presentation.refreshActions(); }
            @Override public void refreshInputWindows(ActiveSessionNode session) { interaction.refreshInputWindows(session); }
            @Override public void rowChanged(ActiveSessionNode session) { rows.changed(session); }
            @Override public void updateKeyboardCue(ActiveSessionNode session) { interaction.updateKeyboardCue(session); }
            @Override public boolean acceptsSessions() { return presentation.acceptsSessions(); }
            @Override public boolean selected(ActiveSessionNode session) { return workspace.selectedSession().filter(current -> current == session).isPresent(); }
            @Override public void updateStatus(ActiveSessionNode session) { presentation.status(session); }
            @Override public void diagnostic(ActiveSessionNode session, UserDiagnostic diagnostic) { presentation.diagnostic(session, diagnostic); }
            @Override public void specialKeyMode(boolean sentToServer) { presentation.specialKeyMode(sentToServer); }
            @Override public void activate(ActiveSessionNode session) { DesktopSessionLifecycle.this.activate(session, true); }
            @Override public void close(ActiveSessionNode session) { DesktopSessionLifecycle.this.close(session); }
        };
    }
}
