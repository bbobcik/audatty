package cz.auderis.audatty.app;

import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;
import cz.auderis.audatty.app.gui.dialog.TerminalFindDialog;
import cz.auderis.audatty.app.gui.help.HelpDesktop;
import cz.auderis.audatty.app.gui.presentation.SessionOverviewWindow;
import cz.auderis.audatty.app.gui.session.ActiveSessionNode;
import cz.auderis.audatty.app.gui.session.CommandEditorDialog;
import cz.auderis.audatty.app.gui.session.InputTargetControl;
import cz.auderis.audatty.app.gui.session.SessionWorkspace;
import cz.auderis.audatty.app.gui.session.TerminalFullScreen;
import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.settings.WindowPlacement;
import cz.auderis.audatty.terminal.core.paste.PasteInspectionAction;
import cz.auderis.audatty.terminal.swing.TerminalPasteReviewRequest;
import java.awt.Component;
import java.awt.Font;
import java.awt.KeyboardFocusManager;
import java.awt.Window;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;
import javax.swing.Action;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.MenuSelectionManager;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;
import org.slf4j.Logger;

/** Owns terminal-facing interactions, the shared editors, and overview focus. */
final class DesktopSessionInteraction {
    interface Desktop {
        JFrame mainFrame();
        SessionWorkspace sessions();
        boolean acceptsSessions();
        boolean separateSftpForFullScreen(ActiveSessionNode session);
        ApplicationSettings settings();
        Optional<ActiveSessionNode> selectedSession();
        JFrame sessionWindow(ActiveSessionNode session);
        Action workspaceAction(String label, Runnable action);
        InputSequenceDesktop inputSequences();
        SensitiveTextVault vault();
        void focusTerminal(Window owner, ActiveSessionNode session);
        void updateStatus(ActiveSessionNode session);
        boolean activateSession(ActiveSessionNode session, boolean focus);
        WindowPlacement overviewPlacement();
        Font fixedWidthFont();
        HelpDesktop help();
        void trackSessionDialog(ActiveSessionNode session, JDialog dialog);
        void showSessionPrompt(ActiveSessionNode session, JDialog dialog);
        void problem(Component owner, String operation, String reason, String recovery);
    }

    private final Desktop desktop;
    private final Logger log;
    private final TerminalFullScreen terminalFullScreen = new TerminalFullScreen(this::reportTerminalFullScreenFailure);
    private SessionOverviewWindow sessionOverview;
    private Component focusBeforeOverview;
    private ActiveSessionNode sessionBeforeOverview;
    private CommandEditorDialog commandEditorDialog;
    private TerminalFindDialog terminalFindDialog;
    private ActiveSessionNode searchSession;

    DesktopSessionInteraction(Desktop desktop, Logger log) {
        this.desktop = desktop;
        this.log = log;
    }

    TerminalFullScreen fullScreen() { return terminalFullScreen; }
    SessionOverviewWindow overview() { return sessionOverview; }
    ActiveSessionNode searchSession() { return searchSession; }

    void closeFindForSelection(Object selected) {
        if (terminalFindDialog != null && selected != searchSession) closeFindDialog();
    }

    void observeInputFocus(JFrame frame) {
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

    void refreshKeyboardCue() {
        if (desktop.sessions() == null) return;
        for (var session : desktop.sessions().sessions()) {
            if (!session.view().isShowing()) continue;
            if (desktop.sessions().owner() == session) desktop.updateStatus(session);
            else updateKeyboardCue(session);
        }
    }

    void installWindowGestures(JFrame owner, Supplier<ActiveSessionNode> target) {
        TerminalFullScreen.installShortcut(owner, () -> canToggleTerminalFullScreen(owner, target.get()),
                () -> toggleTerminalFullScreen(owner, target.get()));
        WindowKeyGestures.install(owner, () -> {
            var session = target.get();
            return terminalVisibleIn(owner, session) ? session.terminalPanel() : null;
        }, () -> showOmniCommand(owner, target.get()), () -> desktop.settings().systemPreferences().gestureIntervalMillis());
    }

    void toggleTerminalFullScreen(JFrame owner, ActiveSessionNode target) {
        if (canToggleTerminalFullScreen(owner, target) && desktop.separateSftpForFullScreen(target)) {
            terminalFullScreen.toggle(owner, target.terminalPanel());
        }
    }

    boolean canToggleTerminalFullScreen(JFrame owner, ActiveSessionNode target) {
        return desktop.acceptsSessions() && isLiveSession(target)
                && (terminalFullScreen.isRequested(owner, target.terminalPanel()) || terminalShowingIn(owner, target));
    }

    private void reportTerminalFullScreenFailure(JFrame owner) {
        desktop.problem(owner, "Terminal Full Screen", "TERMINAL_FULL_SCREEN_FAILED",
                "The monitor could not show this terminal full screen. Try again from the terminal window.");
    }

    Action terminalFullScreenContextAction(ActiveSessionNode session) {
        var owner = desktop.sessionWindow(session);
        var label = terminalFullScreen.isRequested(owner, session.terminalPanel()) ? "Exit Full Screen" : "Enter Full Screen";
        var toggle = desktop.workspaceAction(label, () -> toggleTerminalFullScreen(owner, session));
        toggle.setEnabled(canToggleTerminalFullScreen(owner, session));
        return toggle;
    }

    private boolean terminalVisibleIn(JFrame owner, ActiveSessionNode session) {
        return isLiveSession(session) && !session.view().sftpOverlayMounted() && terminalShowingIn(owner, session);
    }

    private boolean isLiveSession(ActiveSessionNode session) {
        return session != null && desktop.sessions().contains(session) && !session.isRetiring();
    }

    private static boolean terminalShowingIn(JFrame owner, ActiveSessionNode session) {
        return session.terminalPanel().isShowing() && SwingUtilities.getWindowAncestor(session.terminalPanel()) == owner;
    }

    void showOmniCommand(JFrame owner, ActiveSessionNode target) {
        if (!desktop.acceptsSessions()) return;
        BooleanSupplier attempt = terminalVisibleIn(owner, target) ? target.coordinator().captureInputTarget() : () -> false;
        boolean bound = attempt.getAsBoolean();
        BooleanSupplier current = () -> bound && desktop.sessions().contains(target) && !target.isRetiring() && attempt.getAsBoolean();
        String destination = bound ? target.targetLabel() : "";
        var handlers = new HashMap<Character, Function<String, List<OmniCommandDialog.Item>>>();
        handlers.put('.', query -> OmniCommandDialog.match(omniSessions(), query));
        handlers.put('+', query -> OmniCommandDialog.match(omniSnippets(owner, target, current), query));
        if (desktop.help().available()) handlers.put('?', this::omniHelp);
        var dialog = new OmniCommandDialog(owner, handlers,
                () -> bound ? Optional.of(destination) : Optional.empty());
        dialog.setVisible(true);
    }

    List<OmniCommandDialog.Item> omniSessions() {
        return desktop.sessions().sessions().stream().filter(session -> !session.isRetiring())
                .sorted(java.util.Comparator.comparingLong(ActiveSessionNode::ordinal))
                .map(session -> {
                    String destination = session.destinationLabel();
                    String title = session.remoteTitle();
                    String detail = "#" + session.ordinal() + " · " + session.stateLabel()
                            + (destination.isBlank() ? "" : " · " + destination)
                            + (title.isBlank() ? "" : " · " + title);
                    return new OmniCommandDialog.Item(session.title(), title + " " + destination, detail, (dialog, _) -> {
                        if (!desktop.sessions().contains(session) || session.isRetiring()) {
                            dialog.guidance(OperationDiagnostics.report(log, "Switch session", "SESSION_UNAVAILABLE",
                                    "This session is no longer available. Search again to choose an open session."));
                            return;
                        }
                        dialog.dispose();
                        SwingUtilities.invokeLater(() -> {
                            if (session.isRetiring() || !desktop.activateSession(session, true)) dialog.restoreFocus();
                        });
                    });
                }).toList();
    }

    private List<OmniCommandDialog.Item> omniHelp(String query) {
        return desktop.help().search(query).stream()
                .map(topic -> new OmniCommandDialog.Item(topic.title(), "", "", (dialog, _) -> {
                    dialog.dispose();
                    SwingUtilities.invokeLater(() -> desktop.help().open(topic.id()));
                })).toList();
    }

    List<OmniCommandDialog.Item> omniSnippets(JFrame owner, ActiveSessionNode target, BooleanSupplier current) {
        if (!current.getAsBoolean()) return List.of();
        return desktop.inputSequences().effectiveSequences(target).stream().filter(choice -> choice.entry().sensitive())
                .map(choice -> new OmniCommandDialog.Item(choice.entry().name(), choice.origin(), choice.origin(),
                        (dialog, enter) -> sendOmniSnippet(owner, dialog, target, choice, current, enter))).toList();
    }

    private void sendOmniSnippet(JFrame owner, OmniCommandDialog dialog, ActiveSessionNode target,
                                 InputSequenceDialog.Choice choice, BooleanSupplier current, boolean enter) {
        BooleanSupplier valid = () -> current.getAsBoolean() && choice.remainsIn(desktop.inputSequences().effectiveSequences(target));
        var failure = SavedSensitiveSequenceSend.send(dialog, desktop.vault(), choice, valid, value -> {
            // The worker reads only the immutable catalog snapshot and the dialog's cancellation flag.
            var catalog = desktop.settings().configurationTree();
            var pending = dialog.beginSend();
            return target.coordinator().sendSensitiveText(value, enter, valid,
                    () -> pending.getAsBoolean() && catalog == desktop.settings().configurationTree(),
                    written -> SwingUtilities.invokeLater(() -> {
                        if (!written) {
                            var problem = SavedSensitiveSequenceSend.Failure.WRITE_NOT_COMPLETED.report();
                            if (dialog.isShowing()) dialog.sendFailed(problem.guidance());
                            return;
                        }
                        target.disposeCommunicationDialog();
                        if (!dialog.isShowing()) return;
                        dialog.dispose();
                        if (terminalVisibleIn(owner, target)) desktop.focusTerminal(owner, target);
                        else dialog.restoreFocus();
                    }));
        });
        if (failure != null) dialog.sendFailed(failure.guidance());
    }

    boolean updateKeyboardCue(ActiveSessionNode session) {
        session.view().setSnippetLocked(session.coordinator().snippetInstallationActive());
        var focus = KeyboardFocusManager.getCurrentKeyboardFocusManager();
        boolean owner = focus.getFocusOwner() == session.terminalPanel()
                && focus.getFocusedWindow() == SwingUtilities.getWindowAncestor(session.terminalPanel())
                && MenuSelectionManager.defaultManager().getSelectedPath().length == 0;
        boolean ready = session.coordinator().captureInputTarget().getAsBoolean();
        session.view().setInputState(owner, session.stateLabel(), ready);
        return owner && ready && session.terminalPanel().inputMode().keyboardAllowed()
                && !session.coordinator().snippetInstallationActive();
    }

    void showSessionOverview(JFrame frame) {
        if (sessionOverview == null) {
            sessionOverview = new SessionOverviewWindow(frame, () -> desktop.sessions().sessions().stream()
                    .sorted(java.util.Comparator.comparingLong(ActiveSessionNode::ordinal))
                    .map(session -> new SessionOverviewWindow.Entry(session.id(), session.displayLabel(), session.appearance(),
                            session.stateLabel(), session.terminalPanel(), desktop.sessions().committedSession().orElse(null) == session)).toList(),
                    id -> desktop.sessions().findSession(id).filter(session -> desktop.activateSession(session, true)).isPresent(),
                    this::restoreOverviewFocus);
            sessionOverview.setPlacement(desktop.overviewPlacement());
        }
        if (!sessionOverview.isShowing()) {
            focusBeforeOverview = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
            sessionBeforeOverview = desktop.sessions().committedSession().orElse(null);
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
                if (!previous.isShowing() || desktop.sessions().committedSession().orElse(null) != originalSession) return;
                var owner = SwingUtilities.getWindowAncestor(previous);
                if (owner != null && !owner.isFocused()) {
                    owner.toFront();
                    previous.requestFocus();
                } else previous.requestFocusInWindow();
            });
        }
    }

    void showCommandEditor(JFrame frame) {
        log.info("Command editor requested");
        var sessionEditor = desktop.selectedSession().map(session -> session.commandEditor());
        if (sessionEditor.isPresent()) {
            sessionEditor.get().setFixedWidthFont(desktop.fixedWidthFont());
            sessionEditor.get().showDialog();
            return;
        }
        if (commandEditorDialog == null) {
            commandEditorDialog = new CommandEditorDialog(frame, new InputTargetControl(desktop::selectedSession));
        }
        commandEditorDialog.setFixedWidthFont(desktop.fixedWidthFont());
        commandEditorDialog.showDialog();
    }

    void showSessionCommandEditor(ActiveSessionNode session) {
        if (!desktop.sessions().contains(session) || !desktop.acceptsSessions()) return;
        if (session.commandEditor() == null) {
            var target = new InputTargetControl(() -> desktop.sessions().findSession(session.id()));
            session.setCommandEditor(new CommandEditorDialog(desktop.mainFrame(), target));
            desktop.trackSessionDialog(session, session.commandEditor());
        }
        session.commandEditor().setFixedWidthFont(desktop.fixedWidthFont());
        session.commandEditor().showDialog();
    }

    /**
     * Shows the show command editor UI or diagnostic view.
     */
    void showCommandEditor(Window frame, ActiveSessionNode session, BooleanSupplier isCurrent, String text) {
        if (!isCurrent.getAsBoolean()) return;
        InputTargetControl target = new InputTargetControl(desktop::selectedSession);
        target.bind(Optional.of(session));
        openCommandEditor(session, new CommandEditorDialog(frame, target), text);
    }

    void showSnippetCommandEditor(Window frame, ActiveSessionNode session, BooleanSupplier current, String text) {
        if (current.getAsBoolean()) openCommandEditor(session,
                new CommandEditorDialog(frame, InputTargetControl.pinned(session, current), current), text);
    }

    private void openCommandEditor(ActiveSessionNode session, CommandEditorDialog editor, String text) {
        log.info("Command editor requested with initial text lineCount={} characterCount={}", lineCount(text), text == null ? 0 : text.length());
        desktop.trackSessionDialog(session, editor);
        editor.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        editor.setFixedWidthFont(desktop.fixedWidthFont());
        editor.replaceTextAndShow(text);
    }

    /**
     * Coordinates the review paste helper behavior for the surrounding workflow.
     */
    Optional<TerminalPasteReviewRequest.Draft> reviewPaste(Window frame, ActiveSessionNode session,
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
                request, isCurrent, desktop.fixedWidthFont());
        desktop.showSessionPrompt(session, dialog);
        if (!isCurrent.getAsBoolean()) {
            return Optional.empty();
        }
        var draft = dialog.result();
        draft.filter(edited -> request.allowEditorHandoff() && edited.action() == PasteInspectionAction.OPEN_IN_COMMAND_EDITOR)
                .ifPresent(edited -> showCommandEditor(frame, session, isCurrent, edited.text()));
        log.info("Paste inspection review completed action={}",
                draft.map(TerminalPasteReviewRequest.Draft::action).orElse(PasteInspectionAction.CANCEL));
        return draft;
    }

    void closeFindDialog() {
        if (terminalFindDialog != null) {
            terminalFindDialog.dispose();
            terminalFindDialog = null;
            searchSession = null;
        }
    }

    void showTerminalFindDialog(JFrame frame, ActiveSessionNode session) {
        if (terminalFindDialog != null && terminalFindDialog.isDisplayable() && searchSession == session) {
            terminalFindDialog.toFront();
            return;
        }
        closeFindDialog();
        searchSession = session;
        terminalFindDialog = new TerminalFindDialog(frame, session.title(), session.terminalPanel());
        terminalFindDialog.setVisible(true);
    }

    int lineCount(String text) {
        return text == null || text.isEmpty() ? 0 : (int) text.chars()
                                                              .filter(character -> character == '\n')
                                                              .count() + 1;
    }

    /**
     * Coordinates the private key file helper behavior for the surrounding workflow.
     */
    void refreshInputWindows(ActiveSessionNode session) {
        session.view().refreshTools();
        if (commandEditorDialog != null) commandEditorDialog.refreshTarget();
        desktop.inputSequences().refreshTarget();
        session.forEachDialog(dialog -> {
            if (dialog instanceof CommandEditorDialog editor && editor != commandEditorDialog) editor.refreshTarget();
        });
    }
}
