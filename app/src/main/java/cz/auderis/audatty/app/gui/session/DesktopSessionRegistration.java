package cz.auderis.audatty.app.gui.session;

import cz.auderis.audatty.app.gui.connection.ConnectionNodeKey;
import cz.auderis.audatty.app.mcp.AppMcpSessionRegistry;
import cz.auderis.audatty.app.policy.TerminalFeaturePolicyService;
import cz.auderis.audatty.app.semantic.SessionFeaturePolicyState;
import cz.auderis.audatty.app.semantic.SessionIdentity;
import cz.auderis.audatty.app.session.ExecutionContext;
import cz.auderis.audatty.settings.EffectiveConnectionSettings;
import cz.auderis.audatty.settings.SavedServerProfile;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import cz.auderis.audatty.ssh.SshShellSessionConnector;
import cz.auderis.audatty.terminal.swing.TerminalPasteReviewRequest;
import cz.auderis.audatty.app.diagnostics.UserDiagnostic;
import org.slf4j.Logger;

import javax.swing.Action;
import javax.swing.JDialog;
import javax.swing.SwingUtilities;
import java.awt.Window;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Creates and registers one desktop session before its deferred connection attempt. */
public final class DesktopSessionRegistration {
    public interface Desktop {
        Window windowFor(ActiveSessionNode session);
        Optional<TerminalPasteReviewRequest.Draft> reviewPaste(ActiveSessionNode session, TerminalPasteReviewRequest request);
        void showPrompt(ActiveSessionNode session, JDialog dialog);
        void problem(Window owner, String operation, String reason, String recovery);
        void capture(ActiveSessionNode session);
        Action fullScreenAction(ActiveSessionNode session);
        void installTools(ActiveSessionNode session);
        void refreshActions();
        void refreshInputWindows(ActiveSessionNode session);
        void rowChanged(ActiveSessionNode session);
        void updateKeyboardCue(ActiveSessionNode session);
        boolean acceptsSessions();
        boolean selected(ActiveSessionNode session);
        void updateStatus(ActiveSessionNode session);
        void diagnostic(ActiveSessionNode session, UserDiagnostic diagnostic);
        void specialKeyMode(boolean sentToServer);
        void activate(ActiveSessionNode session);
        void close(ActiveSessionNode session);
    }

    private final SessionWorkspace workspace;
    private final SessionTerminalFactory terminals;
    private final SshShellSessionConnector connector;
    private final TerminalFeaturePolicyService featurePolicy;
    private final AppMcpSessionRegistry registry;
    private final Desktop desktop;
    private final Logger log;

    public DesktopSessionRegistration(SessionWorkspace workspace, SessionTerminalFactory terminals,
                               SshShellSessionConnector connector, TerminalFeaturePolicyService featurePolicy,
                               AppMcpSessionRegistry registry, Desktop desktop, Logger log) {
        this.workspace = workspace;
        this.terminals = terminals;
        this.connector = connector;
        this.featurePolicy = featurePolicy;
        this.registry = registry;
        this.desktop = desktop;
        this.log = log;
    }

    public ActiveSessionNode open(SavedServerProfile profile, EffectiveConnectionSettings effective,
                           Supplier<ExecutionContext.Environment> environment, Supplier<ConnectionNodeKey> sequenceProfile,
                           BooleanSupplier inventory, SshConnectionParameters parameters,
                           BooleanSupplier loginPermitted, boolean activate, Consumer<ActiveSessionNode> addRow) {
        var session = terminals.create(profile, effective, environment, connector, featurePolicy);
        var panel = session.terminalPanel();
        var coordinator = session.coordinator();
        var key = sequenceProfile.get();
        if (key != null) session.setSequenceProfile(key);
        coordinator.setShellTimeoutSettings(effective.terminalPreferences().shellTimeout());
        panel.setEditablePasteReviewer(request -> desktop.reviewPaste(session, request));
        var remote = new RemoteTerminalRequests(workspace::contains, desktop::showPrompt, desktop::problem, log);
        panel.setHyperlinkActivationHandler(activation -> remote.activateHyperlink(desktop.windowFor(session), session, activation));
        panel.setCaptureRequestHandler(() -> desktop.capture(session));
        panel.setContextMenuAction(() -> desktop.fullScreenAction(session));
        coordinator.setClipboardRequestHandler((request, current) -> remote.approveClipboardRequest(desktop.windowFor(session), session, request, current));
        panel.addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent event) {
                if (SwingUtilities.isLeftMouseButton(event) && panel.isShowing()
                        && workspace.contains(session) && workspace.committedSession().orElse(null) != session) {
                    workspace.commitSelection(session);
                    desktop.refreshActions();
                }
            }
        });
        workspace.register(session);
        desktop.installTools(session);
        session.setConnectionPending(true);
        log.info("SSH session node created sessionId={} title={} host={} port={} username={}", session.id(), session.title(), parameters.host(), parameters.port(), parameters.username());
        coordinator.recordIdentity(new SessionIdentity(session.id(), profile.id(), session.title(), parameters.host(), parameters.port(), parameters.username()));
        session.view().setSessionLabel(session.displayLabel() + " · " + session.destinationLabel());
        coordinator.recordSessionStarted(activate);
        coordinator.recordParserPlugin(effective.terminalPreferences().parserPluginId());
        var identity = connector.terminalIdentity();
        coordinator.recordTerminalIdentity(identity.term(), identity.environment().keySet().stream().sorted().toList());
        coordinator.recordFeaturePolicy(SessionFeaturePolicyState.conservative(effective.terminalPreferences().pastePolicy().name()));
        coordinator.recordSpecialKeyMode(panel.specialKeysSentToServer());
        if (!inventory.getAsBoolean()) registry.register(session.id(), profile.id(), session.title(), parameters.host(), parameters.port(), parameters.username());
        registry.updateSemanticStateSource(session.id(), coordinator.semanticStateSource());
        registry.updateTerminalInputTarget(session.id(), coordinator);
        coordinator.setWatchEvents(event -> registry.publishWatch(session.id(), event));
        coordinator.setStatusConsumer(status -> {
            session.updateStatus(status);
            desktop.refreshInputWindows(session);
            registry.updateStatus(session.id(), status.connectionState(), status.alternateScreen(), panel.specialKeysSentToServer());
            desktop.rowChanged(session);
            if (session.view().isShowing()) desktop.updateKeyboardCue(session);
            if (desktop.acceptsSessions() && desktop.selected(session)) {
                desktop.updateStatus(session);
                desktop.refreshActions();
            }
        });
        coordinator.setDiagnosticConsumer(diagnostic -> desktop.diagnostic(session, diagnostic));
        panel.addTitleListener(title -> {
            session.updateRemoteTitle(title);
            desktop.rowChanged(session);
        });
        panel.addSpecialKeyModeListener(sentToServer -> {
            coordinator.recordSpecialKeyMode(sentToServer);
            log.info("Special key routing changed sessionId={} sentToServer={}", session.id(), sentToServer);
            registry.updateStatus(session.id(), session.status().connectionState(), session.status().alternateScreen(), sentToServer);
            if (desktop.selected(session)) {
                desktop.specialKeyMode(sentToServer);
                desktop.updateStatus(session);
            }
        });
        addRow.accept(session);
        if (activate) desktop.activate(session);
        SwingUtilities.invokeLater(() -> {
            session.setConnectionPending(false);
            if (!desktop.acceptsSessions() || !workspace.contains(session)) return;
            if (!loginPermitted.getAsBoolean()) {
                desktop.close(session);
                return;
            }
            log.info("Connecting SSH session sessionId={} host={} port={} username={}", session.id(), parameters.host(), parameters.port(), parameters.username());
            coordinator.connect(parameters);
        });
        return session;
    }
}
