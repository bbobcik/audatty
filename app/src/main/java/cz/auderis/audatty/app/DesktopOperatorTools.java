package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.gui.sftp.DesktopTransfers;
import cz.auderis.audatty.app.diagnostics.RawCommunicationCaptureBuffer;
import cz.auderis.audatty.app.diagnostics.UserDiagnostic;
import cz.auderis.audatty.app.gui.connection.ConnectionInventory;
import cz.auderis.audatty.app.gui.connection.ConnectionNodeKey;
import cz.auderis.audatty.app.gui.connection.ServerNode;
import cz.auderis.audatty.app.gui.connection.SessionConnectionParameters;
import cz.auderis.audatty.app.gui.diagnostics.DiagnosticsDialog;
import cz.auderis.audatty.app.gui.diagnostics.LiveCommunicationDialog;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.app.gui.editor.ServerSnippetDialog;
import cz.auderis.audatty.app.gui.editor.ServerSnippets;
import cz.auderis.audatty.app.gui.forwarding.NamedForwarding;
import cz.auderis.audatty.app.gui.forwarding.NamedForwardingDialog;
import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;
import cz.auderis.audatty.app.gui.connection.PlatformDetectionDialog;
import cz.auderis.audatty.app.gui.probe.CanaryProbeDialog;
import cz.auderis.audatty.app.gui.probe.CanaryProbeRun;
import cz.auderis.audatty.app.gui.probe.HumanProbeDialog;
import cz.auderis.audatty.app.gui.session.ActiveSessionNode;
import cz.auderis.audatty.app.gui.session.SessionInspector;
import cz.auderis.audatty.app.gui.session.SessionWorkspace;
import cz.auderis.audatty.app.logging.AudattyLogging;
import cz.auderis.audatty.app.mcp.AppMcpSessionRegistry;
import cz.auderis.audatty.app.snippets.SnippetFailure;
import cz.auderis.audatty.app.snippets.SnippetLibrary;
import cz.auderis.audatty.mcp.api.McpAccessControl;
import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.settings.EffectiveConnectionSettings;
import cz.auderis.audatty.settings.SavedServerProfile;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import cz.auderis.audatty.ssh.SshForwardingRegistry;
import cz.auderis.audatty.ssh.hostkey.KnownHostsStore;
import cz.auderis.audatty.ssh.probe.SshProbeDefinition;
import cz.auderis.audatty.ssh.probe.SshProbeExecutor;
import cz.auderis.audatty.ssh.probe.SshProbeStatus;
import cz.auderis.audatty.ssh.probe.StandardProbeCatalog;
import java.awt.Component;
import java.awt.Font;
import java.awt.Window;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.JScrollPane;
import javax.swing.WindowConstants;
import javax.swing.tree.DefaultMutableTreeNode;
import org.slf4j.Logger;

/** Owns desktop inspection, diagnostics, probes, and tunnel dialogs. */
final class DesktopOperatorTools {
    interface Desktop {
        boolean acceptsSessions();
        SessionWorkspace sessions();
        ApplicationSettings settings();
        Optional<DefaultMutableTreeNode> uniqueProfileRow(ConnectionNodeKey key);
        Optional<ActiveSessionNode> selectedSession();
        Optional<Object> selectedUserObject();
        Optional<ServerNode> profileFor(Object target);
        boolean activateSession(ActiveSessionNode session, boolean focus);
        DefaultMutableTreeNode findNode(Object target);
        DefaultMutableTreeNode root();
        ConnectionNodeKey connectionKey(Object target);
        EffectiveConnectionSettings effectiveSettings(ServerNode server);
        Optional<SshConnectionParameters> parameters(Window owner, ServerNode server, BooleanSupplier permitted);
        Window windowFor(ActiveSessionNode session);
        void reconnectOrRetry(ActiveSessionNode session);
        Font fixedWidthFont();
        DesktopTransfers transfers();
        DesktopSessionInteraction interaction();
        void placeCapture(JDialog dialog);
        void problem(Component owner, String operation, String reason, String recovery);
    }

    private final Desktop desktop;
    private final NamedForwarding namedForwarding;
    private final SshForwardingRegistry forwardingRegistry;
    private final SshProbeExecutor probeExecutor;
    private final KnownHostsStore knownHosts;
    private final McpAccessControl mcpAccessControl;
    private final AppMcpSessionRegistry mcpSessionRegistry;
    private final SnippetLibrary snippetLibrary;
    private final Logger log;
    private final HumanProbeDialog.History probeHistory = new HumanProbeDialog.History();
    private JDialog tunnelOverview;

    DesktopOperatorTools(Desktop desktop, NamedForwarding namedForwarding, SshForwardingRegistry forwardingRegistry,
                         SshProbeExecutor probeExecutor, KnownHostsStore knownHosts, McpAccessControl mcpAccessControl,
                         AppMcpSessionRegistry mcpSessionRegistry, SnippetLibrary snippetLibrary, Logger log) {
        this.desktop = desktop;
        this.namedForwarding = namedForwarding;
        this.forwardingRegistry = forwardingRegistry;
        this.probeExecutor = probeExecutor;
        this.knownHosts = knownHosts;
        this.mcpAccessControl = mcpAccessControl;
        this.mcpSessionRegistry = mcpSessionRegistry;
        this.snippetLibrary = snippetLibrary;
        this.log = log;
    }

    void showTunnelOverview(JFrame owner) {
        if (tunnelOverview != null && tunnelOverview.isDisplayable()) {
            tunnelOverview.toFront();
            return;
        }
        tunnelOverview = cz.auderis.audatty.app.gui.diagnostics.TunnelOverviewDialog.show(owner,
                new cz.auderis.audatty.app.gui.diagnostics.TunnelOverviewDialog.Actions(
                forwardingRegistry::snapshot, forwardingRegistry::setEnabled,
                row -> tunnelSession(row).isPresent(), row -> {
                    boolean live = forwardingRegistry.snapshot().stream().anyMatch(current -> current.id().equals(row.id()));
                    return live && tunnelSession(row).filter(session -> desktop.activateSession(session, true)).isPresent();
                }));
    }

    private Optional<ActiveSessionNode> tunnelSession(cz.auderis.audatty.ssh.SshForwardingRegistry.Snapshot row) {
        return desktop.sessions().sessions().stream().filter(session -> !session.isRetiring())
                .filter(session -> session.coordinator().executionContext().binding()
                        .filter(binding -> binding.attemptId().equals(row.ownerAttempt())).isPresent()).findFirst();
    }

    /**
     * Ensures the actions exist before it is used.
     */
    void showDiagnostics(JFrame frame) {
        log.info("Diagnostics requested");
        DiagnosticsDialog.showDialog(frame, AudattyLogging.internalLogBuffer(), desktop.fixedWidthFont());
    }

    void showIncidentEvidence(JFrame frame) {
        desktop.selectedSession().ifPresent(session -> {
            DefaultMutableTreeNode node = desktop.findNode(session);
            if (node != null && node.getParent() instanceof DefaultMutableTreeNode parent
                    && parent.getUserObject() instanceof ServerNode server) {
                String profileKey = desktop.connectionKey(server).externalForm();
                var identity = session.coordinator().semanticStateSource().snapshot().identity();
                var summaries = identity.map(target -> probeHistory.forTarget(new HumanProbeDialog.Target(
                        profileKey, target.remoteHost(), target.remotePort(), target.username())).stream()
                        .map(value -> new IncidentEvidence.ProbeSummary(profileKey, target.remoteHost(), target.remotePort(),
                                target.username(), value.observedAt(), value.result())).toList()).orElseGet(List::of);
                IncidentEvidenceDialog.show(frame, session, profileKey, summaries, desktop.fixedWidthFont());
            }
        });
    }

    void showLiveCommunication(JFrame frame) {
        log.info("Live communication diagnostics requested");
        desktop.selectedSession().ifPresent(session -> {
            LiveCommunicationDialog existingDialog = session.communicationDialog();
            if (existingDialog != null && existingDialog.isDisplayable()) {
                if (session.coordinator().isRawCaptureActive()) {
                    existingDialog.setFixedWidthFont(desktop.fixedWidthFont());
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
                    captureBuffer, desktop.fixedWidthFont());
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
    void resetMcpAccess(JFrame frame) {
        log.info("Reset AI access requested from Tools menu");
        mcpAccessControl.resetApprovals();
        mcpSessionRegistry.resetControlGrants();
        ResizableOptionPane.showMessageDialog(frame, "AI access approval has been reset. MCP clients must request access again.", "Reset AI Access", JOptionPane.INFORMATION_MESSAGE);
    }

    /**
     * Shows the show session diagnostics UI or diagnostic view.
     */
    void showSessionDiagnostics(JFrame frame) {
        log.info("Session diagnostics requested");
        desktop.selectedSession().ifPresent(session -> showSessionDiagnostics(frame, session));
    }

    void showSessionDiagnostics(Window frame, ActiveSessionNode session) {
        showSessionDialog(session,
                SessionInspector.create(frame, session.targetLabel(), session.coordinator().semanticStateSource(),
                        session.coordinator()::sshProtocolDetails,
                        () -> desktop.transfers().sessionSftpBlocker(session),
                        () -> desktop.transfers().openInspectorSftp(frame, session, null),
                        directory -> desktop.transfers().openInspectorSftp(frame, session, directory), desktop.fixedWidthFont()));
    }

    void showConnectionProbes(JFrame frame) {
        var server = desktop.selectedUserObject().flatMap(desktop::profileFor).orElse(null);
        if (server == null) {
            ResizableOptionPane.showMessageDialog(frame, "Select a saved profile or one of its sessions.",
                    "Connection Probes", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        var source = server;
        var reviewed = source.profile();
        var target = new HumanProbeDialog.Target(desktop.connectionKey(source).externalForm(), reviewed.host(),
                reviewed.port(), reviewed.username());
        HumanProbeDialog.show(frame, target, probeExecutor, probeHistory, () -> desktop.parameters(frame, source, () -> true),
                () -> desktop.acceptsSessions() && desktop.findNode(source) != null && source.profile() == reviewed);
    }

    /**
     * What the platform probe gave.
     *
     * @param release such as {@code rocky 9.4}, or empty without a usable answer
     * @param cause why the connection failed, as it was logged, or null
     */
    record Release(String release, String cause) {}

    /** Takes over what was read from a connection. */
    @FunctionalInterface
    interface PlatformOffer {
        void offer(JFrame frame, ServerNode server, SavedServerProfile reviewed, Release release);
    }

    void detectPlatform(JFrame frame, PlatformOffer offer) {
        var server = desktop.selectedUserObject().flatMap(desktop::profileFor).orElse(null);
        if (server == null) {
            desktop.problem(frame, "Detect platform", "NO_SAVED_TARGET", "Select a saved profile or one of its sessions.");
            return;
        }
        var reviewed = server.profile();
        var parameters = desktop.parameters(frame, server, () -> true).orElse(null);
        if (parameters == null) return;
        var probe = StandardProbeCatalog.definitions().stream()
                .filter(definition -> definition.id().equals("platform-release")).findFirst().orElseThrow();
        PlatformDetectionDialog.run(frame, reviewed.username() + "@" + reviewed.host() + ":" + reviewed.port(),
                () -> readRelease(parameters, probe),
                release -> {
                    if (desktop.acceptsSessions()) offer.offer(frame, server, reviewed, release);
                });
    }

    private Release readRelease(SshConnectionParameters parameters, SshProbeDefinition probe) {
        try {
            var result = probeExecutor.execute(parameters, probe, () -> !Thread.currentThread().isInterrupted());
            var release = result.status() == SshProbeStatus.SUCCEEDED ? result.parsedFields().getOrDefault("release", "") : "";
            return new Release(release, null);
        } catch (IOException | RuntimeException failure) {
            // A cancelled detection is not a failure, and nobody reads its answer.
            var cause = Thread.currentThread().isInterrupted() ? null : OperationDiagnostics.forFailure(log,
                    "Detect platform", failure, "The connection or the check failed.");
            return new Release("", cause);
        }
    }

    void showCanaryProbes(JFrame frame) {
        CanaryProbeDialog.show(frame, ConnectionInventory.capture(desktop.root()), selected ->
                ConnectionInventory.resolve(desktop.root(), selected).flatMap(node -> {
                    var server = (ServerNode) node.getUserObject();
                    var profile = server.profile();
                    var effective = desktop.effectiveSettings(server);
                    var pin = probeHostFingerprint(profile);
                    if (profile.username().isBlank() || pin.isEmpty()) {
                        return Optional.empty();
                    }
                    var destination = new HumanProbeDialog.Target(selected.key().externalForm(), profile.host(),
                            profile.port(), profile.username());
                    var target = new CanaryProbeRun.Target(destination, selected.name(), pin.orElseThrow());
                    return Optional.of(new CanaryProbeDialog.Reviewed(target, () -> desktop.acceptsSessions()
                            && ConnectionInventory.resolve(desktop.root(), selected).filter(current -> current == node).isPresent()
                            && server.profile() == profile && desktop.effectiveSettings(server).equals(effective)
                            && probeHostFingerprint(profile).equals(pin), permitted -> desktop.parameters(frame, server, permitted)));
                }), probeExecutor);
    }

    private Optional<String> probeHostFingerprint(SavedServerProfile profile) {
        try {
            return knownHosts.find(profile.host(), profile.port()).map(pin -> pin.keyDetails().fingerprint());
        } catch (IOException | RuntimeException unavailable) {
            return Optional.empty();
        }
    }

    void showNamedTunnels(JFrame frame) {
        var server = desktop.selectedUserObject().flatMap(desktop::profileFor).orElse(null);
        if (server == null) {
            NamedForwardingDialog.show(frame, namedForwarding, "", "", "", List.of(), Optional::empty, () -> false);
            return;
        }
        var reviewed = server.profile();
        var rules = reviewed.portForwardingRules().stream()
                .map(rule -> new cz.auderis.audatty.ssh.SshPortForwardingRule(rule.name(), SessionConnectionParameters.forwardingKind(rule.kind()),
                        rule.enabled(), rule.bindHost(), rule.bindPort(), rule.targetHost(), rule.targetPort())).toList();
        BooleanSupplier current = () -> desktop.acceptsSessions() && desktop.findNode(server) != null && server.profile() == reviewed;
        var identity = profileIdentity(server);
        NamedForwardingDialog.show(frame, namedForwarding, identity.key(),
                NamedForwardingDialog.profileLabel(identity, savedProfileIdentities(server)), identity.destination(), rules,
                () -> desktop.parameters(frame, server, current), current);
    }

    private List<NamedForwardingDialog.ProfileIdentity> savedProfileIdentities(ServerNode selected) {
        var node = desktop.findNode(selected);
        if (node == null || !(node.getRoot() instanceof DefaultMutableTreeNode root)) {
            return List.of();
        }
        return java.util.Collections.list(root.preorderEnumeration()).stream()
                .map(value -> ((DefaultMutableTreeNode) value).getUserObject())
                .filter(value -> value instanceof ServerNode server && !server.isTemporary())
                .map(value -> profileIdentity((ServerNode) value))
                .toList();
    }

    private NamedForwardingDialog.ProfileIdentity profileIdentity(ServerNode server) {
        var profile = server.profile();
        var node = desktop.findNode(server);
        // The group path, without the invisible root and the profile itself.
        String group = node == null ? "" : java.util.Arrays.stream(node.getPath())
                .skip(1).limit(Math.max(0, node.getLevel() - 1L))
                .map(Object::toString).collect(java.util.stream.Collectors.joining(" / "));
        return new NamedForwardingDialog.ProfileIdentity(desktop.connectionKey(server).externalForm(), profile.name(), group,
                profile.username() + "@" + profile.host() + ":" + profile.port());
    }

    static void showSessionDialog(ActiveSessionNode session, JDialog dialog) {
        trackSessionDialog(session, dialog);
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        dialog.setModal(false);
        dialog.setVisible(true);
    }

    void showSessionFailure(Window frame, ActiveSessionNode session, UserDiagnostic diagnostic) {
        if (!desktop.sessions().contains(session) || !desktop.acceptsSessions()) return;
        var window = new JDialog(frame, session.displayLabel() + " · " + diagnostic.title());
        var message = new javax.swing.JTextArea(session.targetLabel() + "\n\n" + diagnostic.message(), 5, 44);
        message.setEditable(false);
        message.setLineWrap(true);
        message.setWrapStyleWord(true);
        message.setCaretPosition(0);
        message.getAccessibleContext().setAccessibleName("Connection failure");
        var actions = new javax.swing.JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.TRAILING));
        var reveal = new javax.swing.JButton("Show affected session");
        reveal.addActionListener(event -> {
            if (desktop.sessions().findSession(session.id()).filter(current -> current == session).isPresent() && desktop.activateSession(session, true)) {
                window.dispose();
            }
        });
        var dismiss = new javax.swing.JButton("Dismiss");
        dismiss.addActionListener(event -> window.dispose());
        if (session.coordinator().canReconnectOrRetry()) {
            var retry = new javax.swing.JButton("Retry");
            retry.addActionListener(event -> {
                window.dispose();
                desktop.reconnectOrRetry(session);
            });
            actions.add(retry);
        }
        actions.add(reveal);
        actions.add(dismiss);
        window.add(new JScrollPane(message), java.awt.BorderLayout.CENTER);
        window.add(actions, java.awt.BorderLayout.SOUTH);
        window.getRootPane().registerKeyboardAction(event -> window.dispose(),
                javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0), javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW);
        window.getRootPane().setDefaultButton(dismiss);
        // The text area would otherwise take the first focus and swallow Enter.
        window.setFocusTraversalPolicy(new javax.swing.LayoutFocusTraversalPolicy() {
            @Override public java.awt.Component getInitialComponent(Window ignored) { return dismiss; }
        });
        window.setAutoRequestFocus(session.terminalPanel().isFocusOwner());
        HelpSurfaces.attach(window, diagnostic.helpSurface());
        window.pack();
        window.setLocationRelativeTo(frame);
        log.warn("Session notification sessionId={} label={}. {}", session.id(), session.displayLabel(), diagnostic.safeLogMessage());
        showSessionDialog(session, window);
    }

    static void trackSessionDialog(ActiveSessionNode session, JDialog dialog) {
        session.trackDialog(dialog);
        dialog.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent event) {
                session.untrackDialog(dialog);
            }
        });
    }

    static void showSessionPrompt(ActiveSessionNode session, JDialog dialog) {
        session.trackDialog(dialog);
        try {
            dialog.setVisible(true);
        } finally {
            session.untrackDialog(dialog);
            dialog.dispose();
        }
    }

    void showServerSnippet(JFrame frame, ActiveSessionNode session, ServerSnippets.Task initial) {
        var current = session.coordinator().captureInputTarget();
        if (!current.getAsBoolean()) {
            desktop.problem(frame, "Review server snippet", "SESSION_NOT_CONNECTED", "Connect the target session and try again.");
            return;
        }
        ServerSnippetDialog.ContextSource context = () -> {
            if (!current.getAsBoolean()) throw DesktopSnippetVariables.staleTarget();
            return DesktopSnippetVariables.capture(desktop.settings(), session, desktop::uniqueProfileRow);
        };
        String script = ServerSnippetDialog.choose(frame, session.targetLabel(), initial, snippetLibrary, context,
                this::logSnippetFailure, selected -> {
                    if (!current.getAsBoolean()) {
                        var failure = DesktopSnippetVariables.staleTarget();
                        desktop.problem(frame, "Install server snippets", failure.reason(), failure.getMessage());
                        return;
                    }
                    try {
                        var wizard = new cz.auderis.audatty.app.gui.editor.SnippetInstallWizard(frame, session.targetLabel(),
                                selected, snippetLibrary, context,
                                listener -> session.coordinator().beginSnippetInstallation(current, listener, () -> {
                                    desktop.interaction().updateKeyboardCue(session);
                                    var window = desktop.windowFor(session); if (window != null) window.repaint();
                                }), this::logSnippetFailure);
                        trackSessionDialog(session, wizard.dialog());
                        wizard.open();
                    } catch (IllegalStateException unavailable) {
                        var failure = new SnippetFailure("SNIPPET_INSTALL_BUSY", null, 0,
                                "Wait for pending input, approvals, or shell holds to finish, then reopen the wizard.");
                        logSnippetFailure(failure);
                        desktop.problem(frame, "Install server snippets", failure.reason(), failure.getMessage());
                    }
                });
        if (script == null) return;
        if (!current.getAsBoolean()) {
            SnippetFailure failure = DesktopSnippetVariables.staleTarget();
            desktop.problem(frame, "Review server snippet", failure.reason(), failure.getMessage());
            return;
        }
        desktop.interaction().showSnippetCommandEditor(frame, session, current, script);
    }

    private void logSnippetFailure(SnippetFailure failure) {
        log.warn("Review server snippet reason={} recovery={}", failure.reason(), failure.getMessage());
    }

    void showTerminalCapture(ActiveSessionNode session) {
        if (!desktop.sessions().contains(session) || session.isRetiring()) return;
        TerminalCaptureDialog.show(desktop.windowFor(session), session.terminalPanel(), session.title(), desktop.fixedWidthFont(),
                dialog -> desktop.placeCapture(dialog));
    }
}
