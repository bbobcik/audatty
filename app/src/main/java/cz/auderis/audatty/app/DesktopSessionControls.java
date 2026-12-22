package cz.auderis.audatty.app;

import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;
import cz.auderis.audatty.app.diagnostics.UserDiagnostic;
import cz.auderis.audatty.app.gui.WorkspaceIcon;
import cz.auderis.audatty.app.gui.config.TerminalPreferenceMapper;
import cz.auderis.audatty.app.gui.connection.ServerNode;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.app.gui.dialog.SensitiveTextDialog;
import cz.auderis.audatty.app.gui.editor.ServerSnippets;
import cz.auderis.audatty.app.gui.presentation.PresentationWindow;
import cz.auderis.audatty.app.gui.session.ActiveSessionNode;
import cz.auderis.audatty.app.gui.session.SessionAttentionSound;
import cz.auderis.audatty.app.gui.session.SessionWorkspace;
import cz.auderis.audatty.app.gui.session.TimeoutWarningSound;
import cz.auderis.audatty.app.gui.shell.MainWindowShellPanel;
import cz.auderis.audatty.app.gui.shell.PresentationKeystrokeControls;
import cz.auderis.audatty.app.gui.shell.SessionTerminalView;
import cz.auderis.audatty.app.gui.shell.StatusBarPanel;
import cz.auderis.audatty.app.gui.sftp.DesktopTransfers;
import cz.auderis.audatty.app.gui.sftp.SessionSftpPresentation;
import cz.auderis.audatty.app.session.ShellTimeout;
import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.app.gui.config.SessionSettingsDialog;
import cz.auderis.audatty.settings.EffectiveConnectionSettings;
import cz.auderis.audatty.settings.WindowPlacement;
import cz.auderis.audatty.terminal.swing.PresentationKeystrokeMode;
import cz.auderis.audatty.terminal.swing.TerminalPanelPreferences;
import cz.auderis.audatty.settings.DisplayAppearanceProfile.DisplayId;
import cz.auderis.audatty.settings.TerminalPreferences;
import java.awt.Window;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;
import javax.swing.Action;
import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.tree.DefaultMutableTreeNode;
import org.slf4j.Logger;

/** Coordinates the session toolbar, presentation, alerts, and status display. */
final class DesktopSessionControls {
    interface Desktop {
        ApplicationSettings settings();
        SessionWorkspace sessions();
        SensitiveTextVault vault();
        DesktopMenuActions commands();
        DesktopSessionInteraction interaction();
        JFrame mainFrame();
        MainWindowShellPanel shellPanel();
        StatusBarPanel statusBar();
        boolean acceptsSessions();
        void rowChanged(DefaultMutableTreeNode row);
        void refreshActionState();
        void refreshAttentionActions();
        DefaultMutableTreeNode findNode(Object target);
        Optional<ActiveSessionNode> selectedSession();
        void reconnectOrRetry(ActiveSessionNode session);
        Optional<UserDiagnostic> sessionSftpBlocker(ActiveSessionNode session);
        DesktopTransfers transfers();
        Window windowFor(ActiveSessionNode session);
        InputSequenceDesktop inputSequences();
        void showSessionDiagnostics(Window owner, ActiveSessionNode session);
        boolean canMoveSession(ActiveSessionNode session);
        boolean reattachSession(ActiveSessionNode session, boolean focus);
        boolean detachSession(ActiveSessionNode session, WindowPlacement placement, boolean focus);
        boolean requestCloseSession(Window owner, ActiveSessionNode session);
        void requestDisconnectSession(Window owner, ActiveSessionNode session);
        EffectiveConnectionSettings effectiveSettings(ServerNode server);
        TerminalPreferences displayTerminalPreferences(ServerNode server, Optional<DisplayId> display);
        Optional<DisplayId> currentDisplay(ActiveSessionNode session);
    }

    private final Desktop desktop;
    private final Logger log;
    private final SessionAttentionSound sessionAttentionSound = new SessionAttentionSound();
    private boolean displayAsleep;
    private PresentationKeystrokeControls presentationKeystrokeControls;
    private ActiveSessionNode presentingSession;
    private final SudoSequenceMemory sudoSelections = new SudoSequenceMemory(ApplicationPaths.audattyHome());
    private final java.util.Map<ActiveSessionNode, SudoDialogBinding> sudoDialogs = new java.util.HashMap<>();
    private record SudoDialogBinding(java.util.UUID requestId, SudoRequestDialog dialog) {}

    DesktopSessionControls(Desktop desktop, Logger log) {
        this.desktop = desktop;
        this.log = log;
    }

    void start() {
        presentationKeystrokeControls = new PresentationKeystrokeControls(desktop.commands().presentationModeActions());
    }

    void displayAsleep(boolean asleep) { displayAsleep = asleep; }

    void stopPresentationFor(ActiveSessionNode session) {
        if (presentingSession == session) PresentationWindow.stopPresenting();
    }

    void togglePresentationMode() {
        if (PresentationWindow.isPresenting()) {
            log.info("Presentation mode toggle requested: stop");
            PresentationWindow.stopPresenting();
            stopPresentationControls();
            return;
        }
        log.info("Presentation mode toggle requested: start");
        desktop.selectedSession().ifPresent(session -> {
            stopPresentationControls();
            presentingSession = session;
            PresentationKeystrokeMode initialMode = desktop.settings().presentationSettings().showSpecialKeys()
                    ? PresentationKeystrokeMode.SPECIAL_ONLY : PresentationKeystrokeMode.NONE;
            session.terminalPanel().setPresentationKeystrokeMode(initialMode);
            updatePresentationModeActions(initialMode);
            session.view().setPresentationControls(presentationKeystrokeControls);
            PresentationWindow.present(session.displayLabel(), session.presentationTitle(), desktop.settings().presentationSettings(),
                    session.terminalPanel(), session.appearance(), presentationPreferences(session), () -> {
                if (!PresentationWindow.isPresenting()) stopPresentationControls();
            });
            desktop.refreshActionState();
        });
    }

    private void stopPresentationControls() {
        if (presentingSession == null) return;
        presentingSession.view().setPresentationControls(null);
        presentingSession.terminalPanel().setPresentationKeystrokeMode(PresentationKeystrokeMode.NONE);
        presentingSession = null;
        desktop.commands().presentationModeAction().putValue(Action.SELECTED_KEY, false);
        updatePresentationModeActions(PresentationKeystrokeMode.NONE);
        log.debug("Presentation controls hidden");
    }

    /**
     * Coordinates the set presentation keystroke mode helper behavior for the surrounding workflow.
     */
    void setPresentationKeystrokeMode(PresentationKeystrokeMode mode) {
        ActiveSessionNode session = presentingSession;
        if (session == null) {
            return;
        }
        session.terminalPanel().setPresentationKeystrokeMode(mode);
        updatePresentationModeActions(mode);
        log.info("Presentation keystroke mode selected sessionId={} title={} mode={}", session.id(), session.title(), mode);
    }

    private void updatePresentationModeActions(PresentationKeystrokeMode mode) {
        desktop.commands().presentationModeActions().forEach((value, action) -> {
            action.putValue(Action.SELECTED_KEY, value == mode);
            action.setEnabled(presentingSession != null);
        });
    }

    void updateStatus(ActiveSessionNode session) {
        boolean ownsKeyboard = desktop.interaction().updateKeyboardCue(session);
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
        boolean ready = state == cz.auderis.audatty.ssh.SshConnectionState.CONNECTED
                && session.coordinator().captureInputTarget().getAsBoolean();
        String keyMode = session.terminalPanel().specialKeysSentToServer() ? "Keys to shell" : "Keys to Audatty";
        boolean signals = !session.coordinator().semanticStateSource().snapshot().discrepancies().isEmpty();
        String text = connection
                + (session.status().alternateScreen() ? "  ·  Alternate screen" : "")
                + (ready && ownsKeyboard ? "  ·  " + keyMode : "")
                + (signals ? "  ·  Inspect session" : "");
        String timeout = ready ? session.shellTimeoutDiagnostic() : "";
        text = timeout.isBlank() ? session.status().statusBarText(text) : timeout;
        String details = session.status().displayText() + " | " + session.coordinator().executionContext().statusText();
        if (session.armedTmuxPanes() > 0) details += " | " + ShellTimeout.describeArmed(session.armedTmuxPanes());
        desktop.statusBar().setStatus(text, timeout.isBlank() ? icon : WorkspaceIcon.WAITING, timeout.isBlank() ? details : timeout);
    }


    void installSessionTools(ActiveSessionNode session) {
        session.coordinator().setSudoRequestHandler(signal -> handleTerminalSudo(session, signal));
        var view = session.view();
        var watch = session.coordinator().attentionWatch();
        watch.onChanged(() -> {
            var row = desktop.findNode(session);
            if (row != null) desktop.rowChanged(row);
            view.refreshTools();
            desktop.refreshAttentionActions();
        });
        session.terminalPanel().addFocusStateListener(watch::foreground);
        session.coordinator().onAttentionAlert(alert -> showSessionAttention(session, alert));
        BooleanSupplier available = () -> desktop.acceptsSessions() && desktop.sessions().contains(session) && !session.isRetiring();
        // Everyday work comes first: a narrow header overflows from the end, and ending the session stays apart.
        view.setToolGroups(List.of(
                List.of(
                        new SessionTerminalView.Tool("Open SFTP", "Ctrl+Shift+S", WorkspaceIcon.FILES,
                                () -> available.getAsBoolean() && desktop.sessionSftpBlocker(session).isEmpty(),
                                () -> desktop.transfers().toggleSessionSftp(desktop.windowFor(session), session),
                                () -> desktop.transfers().sftpState(session) != SessionSftpPresentation.State.CLOSED,
                                () -> desktop.sessionSftpBlocker(session).map(UserDiagnostic::message).orElse(""),
                                () -> desktop.transfers().sftpActionLabel(session)),
                        new SessionTerminalView.Tool("Command Editor", "Ctrl+Shift+E", WorkspaceIcon.EDIT, available,
                                () -> desktop.interaction().showSessionCommandEditor(session)),
                        new SessionTerminalView.Tool("Input Sequences", "Ctrl+Shift+U", WorkspaceIcon.KEY,
                                () -> available.getAsBoolean() && session.coordinator().captureInputTarget().getAsBoolean(),
                                () -> desktop.inputSequences().showInputSequences(desktop.mainFrame(), session))),
                List.of(
                        new SessionTerminalView.Tool("Session Inspector", "Ctrl+Shift+I", WorkspaceIcon.INSPECT, available,
                                () -> desktop.showSessionDiagnostics(desktop.windowFor(session), session)),
                        new SessionTerminalView.Tool("Notify Me", "", WorkspaceIcon.NOTIFICATION,
                                () -> available.getAsBoolean() && canArmAttention(session), () -> toggleSessionAttention(session),
                                watch::armed),
                        new SessionTerminalView.Tool("Hold Shell", "", WorkspaceIcon.ALARM,
                                () -> available.getAsBoolean() && session.coordinator().canHoldShell(), session.coordinator()::holdShell,
                                null, session::shellTimeoutDiagnostic)),
                List.of(
                        new SessionTerminalView.Tool("Reconnect", "Ctrl+Shift+R", WorkspaceIcon.RECONNECT,
                                () -> available.getAsBoolean() && session.coordinator().canReconnectOrRetry(),
                                () -> desktop.reconnectOrRetry(session)),
                        new SessionTerminalView.Tool("Disconnect", "Ctrl+Shift+D", WorkspaceIcon.DISCONNECT,
                                () -> available.getAsBoolean() && session.coordinator().canDisconnect(),
                                () -> desktop.requestDisconnectSession(desktop.windowFor(session), session))),
                List.of(
                        new SessionTerminalView.Tool("Move Session Between Windows", "Ctrl+Shift+B", WorkspaceIcon.MOVE_WINDOW,
                                () -> available.getAsBoolean() && desktop.canMoveSession(session), () -> {
                                    if (desktop.sessions().detachedWindow(session).isPresent()) desktop.reattachSession(session, true);
                                    else desktop.detachSession(session, null, true);
                                }),
                        new SessionTerminalView.Tool("Close Session", "Ctrl+Shift+W", WorkspaceIcon.CLOSE, available,
                                () -> desktop.requestCloseSession(desktop.windowFor(session), session)))));
        view.setToolsVisible(desktop.shellPanel().chromeVisibility().sessionToolbar());
    }

    private void handleTerminalSudo(ActiveSessionNode session, cz.auderis.audatty.app.session.TerminalSessionCoordinator.SudoEvent event) {
        var signal = event.signal();
        var requestId = event.requestId();
        if (signal.kind() != cz.auderis.audatty.terminal.core.SudoAskpassSignal.Kind.READY) {
            var active = sudoDialogs.get(session);
            if (active != null && active.requestId().equals(requestId)) active.dialog().requestFinished();
            return;
        }
        if (!desktop.acceptsSessions() || !desktop.sessions().contains(session) || session.isRetiring()) {
            session.coordinator().cancelSudoRequest(signal.token(), requestId);
            session.coordinator().sudoDialogEnded(signal.token(), requestId);
            return;
        }
        var entries = desktop.inputSequences().effectiveSequences(session).stream().filter(choice -> choice.entry().sensitive()).toList();
        Optional<String> preferred;
        try { preferred = sudoSelections.find(signal.user(), signal.host()); }
        catch (java.io.IOException | IllegalArgumentException failure) {
            preferred = Optional.empty();
            desktop.statusBar().setStatusText(OperationDiagnostics.report(log, "Desktop sudo", "SUDO_SELECTION_READ_FAILED",
                    "The last sudo selection could not be read. Choose a sensitive sequence again."));
        }
        String destination = session.coordinator().executionContext().binding()
                .map(binding -> binding.account() + "@" + binding.host() + ":" + binding.port()).orElse("Unavailable");
        var dialog = new SudoRequestDialog(desktop.windowFor(session), destination, signal, entries, preferred,
                submission -> submitTerminalSudo(session, signal, requestId, submission),
                () -> session.coordinator().cancelSudoRequest(signal.token(), requestId),
                () -> {
                    session.coordinator().sudoDialogEnded(signal.token(), requestId);
                    var current = sudoDialogs.get(session);
                    if (current != null && current.requestId().equals(requestId)) sudoDialogs.remove(session);
                });
        sudoDialogs.put(session, new SudoDialogBinding(requestId, dialog));
        dialog.setVisible(true);
    }

    private boolean submitTerminalSudo(ActiveSessionNode session, cz.auderis.audatty.terminal.core.SudoAskpassSignal signal,
                                       java.util.UUID requestId, SudoRequestDialog.Submission submission) {
        if (!session.coordinator().isSudoRequestCurrent(signal.token(), requestId)) return false;
        var choice = submission.typed().length == 0 ? submission.selected() : null;
        if (choice != null) {
            var failure = SavedSensitiveSequenceSend.send(desktop.windowFor(session), desktop.vault(), choice,
                    () -> session.coordinator().isSudoRequestCurrent(signal.token(), requestId)
                            && choice.remainsIn(desktop.inputSequences().effectiveSequences(session)),
                    value -> session.coordinator().sendSudoResponse(signal.token(), requestId, value));
            if (failure != null) {
                desktop.statusBar().setStatusText(failure.guidance());
                return false;
            }
            try { sudoSelections.remember(signal.user(), signal.host(), choice.entry().id()); }
            catch (java.io.IOException | IllegalArgumentException selectionFailure) {
                desktop.statusBar().setStatusText(OperationDiagnostics.report(log, "Desktop sudo", "SUDO_SELECTION_SAVE_FAILED",
                        "The sudo selection could not be remembered. Choose it again next time."));
            }
            return true;
        }
        if (session.coordinator().sendSudoResponse(signal.token(), requestId, submission.typed())) return true;
        desktop.statusBar().setStatusText(OperationDiagnostics.report(log, "Desktop sudo", "SUDO_RESPONSE_REJECTED",
                "The sudo response was not sent. Check the request and try again."));
        return false;
    }

    boolean canArmAttention(ActiveSessionNode session) {
        return !session.isRetiring()
                && session.status().connectionState() == cz.auderis.audatty.ssh.SshConnectionState.CONNECTED;
    }

    private cz.auderis.audatty.settings.SessionAttentionSettings attentionSettings(ActiveSessionNode session) {
        var override = session.notificationOverride();
        return override == null ? inheritedAttention(session) : override;
    }

    boolean flashSftpCompletion(ActiveSessionNode session, ServerNode profile) {
        if (session != null) return attentionSettings(session).flash();
        if (profile != null) return desktop.effectiveSettings(profile).notifications().flash();
        return desktop.settings().systemPreferences().sessionAttention().flash();
    }

    private cz.auderis.audatty.settings.SessionAttentionSettings inheritedAttention(ActiveSessionNode session) {
        var row = desktop.findNode(session);
        if (row != null && row.getParent() instanceof DefaultMutableTreeNode parent
                && parent.getUserObject() instanceof ServerNode server) return desktop.effectiveSettings(server).notifications();
        return desktop.settings().systemPreferences().sessionAttention();
    }

    void toggleSessionAttention(ActiveSessionNode session) {
        if (!canArmAttention(session)) return;
        var watch = session.coordinator().attentionWatch();
        watch.settings(attentionSettings(session));
        watch.foreground(session.terminalPanel().isFocusOwner());
        watch.arm(!watch.armed());
    }

    void showSessionSettings(ActiveSessionNode session) {
        var current = attentionSettings(session);
        var sudoActions = new SessionSettingsDialog.SudoActions(
                () -> sudoState(session), () -> setUpDesktopSudo(session), () -> {
                    session.coordinator().desktopSudo().ifPresent(cz.auderis.audatty.app.session.SessionSudoApproval::close);
                    refreshSudoAttention(session);
                }, () -> reviewDesktopSudo(session));
        SessionSettingsDialog.show(
                desktop.windowFor(session), session.displayLabel(), current, sudoActions)
                .filter(value -> !current.equals(value) && desktop.sessions().contains(session) && !session.isRetiring())
                .ifPresent(value -> {
                    var defaults = inheritedAttention(session);
                    session.notificationOverride(defaults.equals(value) ? null : value);
                    session.coordinator().attentionWatch().settings(value);
                });
    }

    private SessionSettingsDialog.SudoState sudoState(ActiveSessionNode session) {
        if (!canArmAttention(session) || session.coordinator().executionContext().binding().isEmpty()) {
            return SessionSettingsDialog.SudoState.UNAVAILABLE;
        }
        return session.coordinator().desktopSudo().map(approval -> approval.pendingRequest().isPresent()
                        ? SessionSettingsDialog.SudoState.PENDING : SessionSettingsDialog.SudoState.ACTIVE)
                .orElse(SessionSettingsDialog.SudoState.INACTIVE);
    }

    private void showSessionAttention(ActiveSessionNode session,
                                      cz.auderis.audatty.app.session.SessionAttentionWatch.Alert alert) {
        if (!desktop.sessions().contains(session) || session.isRetiring()) return;
        if (alert.settings().flash() && com.sun.jna.Platform.isWindows()) {
            try {
                cz.auderis.audatty.app.gui.mcp.WindowsTaskbarAttention.pulse(desktop.mainFrame());
            } catch (RuntimeException | LinkageError failure) {
                desktop.statusBar().setStatusText(OperationDiagnostics.report(log, "Flash session notification",
                        "SESSION_FLASH_UNAVAILABLE", "Windows taskbar flashing is unavailable. Look for the marked session in Connections."));
            }
        }
        sessionAttentionSound.play(alert.settings().soundCue(), desktop.statusBar()::setStatusText);
    }

    void setUpDesktopSudo(ActiveSessionNode session) {
        var origin = session.coordinator().executionContext().binding().orElse(null);
        if (origin == null) return;
        var owner = desktop.windowFor(session);
        var current = session.coordinator().captureInputTarget();
        if (!ResizableOptionPane.confirm(owner,
                "Start a temporary sudo companion for " + origin.account() + "@" + origin.host() + ":" + origin.port()
                        + "?\nThe next step reviews the activation snippet for Bash or Zsh.",
                "Set Up Desktop Sudo", "Continue", JOptionPane.QUESTION_MESSAGE) || !current.getAsBoolean()) return;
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

    void refreshSudoAttention(ActiveSessionNode session) {
        var row = desktop.findNode(session);
        if (row != null) desktop.rowChanged(row);
        desktop.refreshAttentionActions();
        if (session.coordinator().desktopSudo().flatMap(approval -> approval.pendingRequest()).isPresent()) {
            desktop.statusBar().setStatusText("Sudo approval pending for " + session.displayLabel()
                    + ". Open Session Settings for that session to review it.");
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
        desktop.statusBar().setStatusText(OperationDiagnostics.report(log, "Desktop sudo approval", code, guidance));
    }

    void reviewDesktopSudo(ActiveSessionNode session) {
        var approval = session.coordinator().desktopSudo().orElse(null);
        if (approval == null) return;
        var request = approval.pendingRequest().orElse(null);
        if (request == null) return;
        var owner = desktop.windowFor(session);
        var entries = desktop.inputSequences().effectiveSequences(session).stream().filter(choice -> choice.entry().sensitive()).toList();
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
                    && approval.current(request) && VaultAccessDialog.unlock(owner, desktop.vault())
                    && approval.current(request) && entry.remainsIn(desktop.inputSequences().effectiveSequences(session))
                    ? desktop.vault().recall(entry.entry().vaultId()).orElse(null) : null;
            approval.resolve(request, value);
        } else {
            approval.resolve(request, null);
        }
    }

    void refreshShellTimeouts(TimeoutWarningSound sound) {
        if (!desktop.acceptsSessions()) return;
        for (var session : desktop.sessions().sessions()) {
            session.coordinator().attentionWatch().tick();
            var coordinator = session.coordinator();
            var warning = session.isRetiring() ? null : coordinator.shellTimeoutWarning();
            boolean foreground = session.terminalPanel().isShowing() && session.terminalPanel().isFocusOwner();
            if (warning != null && session.timeoutWarning() == null && !foreground && !displayAsleep) {
                sound.play(session.coordinator().shellTimeoutSettings().warningSound(), desktop.statusBar()::setStatusText);
            }
            if (!session.isRetiring()) coordinator.runAutomaticShellHold(displayAsleep);
            boolean available = !session.isRetiring() && session.coordinator().canHoldShell();
            session.updateHoldAvailability(available);
            String message = session.coordinator().shellTimeoutDiagnostic();
            long armed = session.coordinator().armedTmuxPanes();
            boolean held = !session.isRetiring() && session.coordinator().shellHeld();
            var changes = session.updateTimeout(warning, armed, held, message);
            if (changes.changed() || changes.holdChanged() || changes.diagnosticChanged()) {
                var row = desktop.findNode(session);
                if (row != null) desktop.rowChanged(row);
                if ((changes.diagnosticChanged() || changes.protectionChanged()) && desktop.sessions().owner() == session) updateStatus(session);
            }
        }
        desktop.commands().holdShellAction().setEnabled(desktop.selectedSession().map(session -> session.shellHoldAvailable()).orElse(false));
        desktop.refreshAttentionActions();
    }

    void refreshOpenTerminalVisuals() {
        for (var session : desktop.sessions().sessions()) {
            session.coordinator().attentionWatch().settings(attentionSettings(session));
            var server = presentationServer(session);
            if (server == null) continue;
            var policy = desktop.effectiveSettings(server).terminalPreferences();
            session.coordinator().setShellTimeoutSettings(policy.shellTimeout());
            var display = desktop.currentDisplay(session);
            applyVisuals(session, display.isPresent() ? desktop.displayTerminalPreferences(server, display) : policy);
            if (presentingSession == session) {
                PresentationWindow.updateSourceAppearance(session.terminalPanel(), session.appearance(),
                        TerminalPreferenceMapper.visuals(policy, session.terminalPanel().preferences()));
            }
        }
    }

    void refreshDisplayAppearance(ActiveSessionNode session, Optional<DisplayId> display) {
        var server = presentationServer(session);
        if (server != null) applyVisuals(session, desktop.displayTerminalPreferences(server, display));
    }

    private ServerNode presentationServer(ActiveSessionNode session) {
        var row = desktop.findNode(session);
        return row != null && row.getParent() instanceof DefaultMutableTreeNode parent
                && parent.getUserObject() instanceof ServerNode server ? server : null;
    }

    private TerminalPanelPreferences presentationPreferences(ActiveSessionNode session) {
        var current = session.terminalPanel().preferences();
        var server = presentationServer(session);
        return server == null ? current : TerminalPreferenceMapper.visuals(desktop.effectiveSettings(server).terminalPreferences(), current);
    }

    private static void applyVisuals(ActiveSessionNode session, TerminalPreferences preferences) {
        var pane = session.terminalPanel();
        var previous = pane.preferences();
        var visuals = TerminalPreferenceMapper.visuals(preferences, previous);
        if (!previous.equals(visuals)) pane.applyPreferences(visuals);
    }
}
