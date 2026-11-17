package cz.auderis.audatty.app;

import cz.auderis.audatty.app.session.ShellTimeout;
import cz.auderis.audatty.app.session.TerminalSessionStatus;
import cz.auderis.audatty.app.session.TerminalSessionCoordinator;
import cz.auderis.audatty.app.gui.diagnostics.LiveCommunicationDialog;
import cz.auderis.audatty.app.gui.shell.SessionTerminalView;
import cz.auderis.audatty.app.gui.shell.SessionAppearance;
import cz.auderis.audatty.app.gui.connection.ConnectionNodeKey;
import cz.auderis.audatty.app.gui.session.ShellTimeoutIndicator;
import cz.auderis.audatty.terminal.swing.TerminalPanel;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;

import javax.swing.JDialog;
import java.util.HashSet;
import java.util.Set;
import java.util.Objects;
import java.util.concurrent.CompletionStage;
import java.util.function.Consumer;

/**
 * Provides active session node behavior for desktop application code.
 */
@Getter
@Setter(value = AccessLevel.PACKAGE)
final class ActiveSessionNode {
    final String id;
    final long ordinal;
    final String title;
    final String presentationTitle;
    final TerminalPanel terminalPanel;
    final TerminalSessionCoordinator coordinator;
    private final SessionTerminalView view;
    private String roleLabel = "";
    volatile TerminalSessionStatus status;
    boolean pendingConnection;
    ConnectionNodeKey sequenceProfile;
    CompletionStage<Void> retirement;
    boolean retirementFailed;
    @Getter(AccessLevel.NONE)
    private final Set<JDialog> dialogs = new HashSet<>();
    CommandEditorDialog commandEditor;
    volatile String remoteTitle = "";
    ShellTimeout.Warning timeoutWarning;
    boolean shellHoldAvailable;
    boolean shellHeld;
    long armedTmuxPanes;
    String shellTimeoutDiagnostic = "";
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private LiveCommunicationDialog liveCommunicationDialog;

    ActiveSessionNode(String id, long ordinal, String title, String presentationTitle,
                      TerminalPanel terminalPanel, TerminalSessionCoordinator coordinator) {
        this.id = id;
        this.ordinal = ordinal;
        this.title = title;
        this.presentationTitle = presentationTitle == null ? "" : presentationTitle;
        this.terminalPanel = terminalPanel;
        this.coordinator = coordinator;
        this.view = new SessionTerminalView(displayLabel(), terminalPanel);
        this.view.onInputModeChanged(terminalPanel::setInputMode);
        this.view.setAppearance(appearance());
        this.status = TerminalSessionStatus.disconnected(false);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String toString() {
        return displayLabel() + (remoteTitle.isBlank() ? "" : " \u2014 " + remoteTitle) + " [" + stateLabel() + "]";
    }

    String stateLabel() {
        return isRetiring() ? retirementFailed ? "CLOSE FAILED" : "CLOSING" : status.connectionState().name();
    }

    String displayLabel() {
        return title + " #" + ordinal + (roleLabel.isBlank() ? "" : " · " + roleLabel);
    }

    String roleLabel() {
        return roleLabel;
    }

    void setRoleLabel(String role) {
        roleLabel = role;
        view.setSessionLabel(locationLabel());
    }

    long ordinal() {
        return ordinal;
    }

    SessionTerminalView view() {
        return view;
    }

    SessionAppearance appearance() {
        return switch (coordinator.executionContext().environment()) {
            case PRODUCTION -> new SessionAppearance("PROD", true);
            case TEST -> new SessionAppearance("TEST", false);
            case DEVELOPMENT -> new SessionAppearance("DEV", false);
            case UNSPECIFIED -> new SessionAppearance("", false);
        };
    }

    String destinationLabel() {
        return coordinator.semanticStateSource().snapshot().identity()
                .map(identity -> identity.username() + "@" + identity.remoteHost() + ":" + identity.remotePort())
                .orElse("");
    }

    String locationLabel() {
        String destination = destinationLabel();
        return displayLabel() + (destination.isBlank() ? "" : " · " + destination);
    }

    String targetLabel() {
        String environment = appearance().environmentText();
        return locationLabel() + (environment.isBlank() ? "" : " · " + environment);
    }

    boolean isRetiring() {
        return retirement != null;
    }

    void trackDialog(JDialog dialog) { dialogs.add(dialog); }

    void untrackDialog(JDialog dialog) { dialogs.remove(dialog); }

    void forEachDialog(Consumer<JDialog> action) { Set.copyOf(dialogs).forEach(action); }

    boolean hasVisibleModalDialog() {
        return dialogs.stream().anyMatch(dialog -> dialog.isShowing() && dialog.isModal());
    }

    void disposeCommunicationDialog() {
        if (liveCommunicationDialog != null) liveCommunicationDialog.dispose();
    }

    LiveCommunicationDialog communicationDialog() { return liveCommunicationDialog; }

    void registerCommunicationDialog(LiveCommunicationDialog dialog) { liveCommunicationDialog = dialog; }

    boolean clearCommunicationDialog(LiveCommunicationDialog expected) {
        if (liveCommunicationDialog != expected) return false;
        liveCommunicationDialog = null;
        return true;
    }

    void updateHoldAvailability(boolean available) {
        if (available != shellHoldAvailable) {
            shellHoldAvailable = available;
            view.refreshTools();
        }
    }

    record TimeoutChanges(boolean changed, boolean holdChanged, boolean protectionChanged, boolean diagnosticChanged) {}

    TimeoutChanges updateTimeout(ShellTimeout.Warning warning, long armed, boolean held, String message) {
        boolean holdChanged = held != shellHeld;
        shellHeld = held;
        boolean protectionChanged = armed != armedTmuxPanes;
        boolean changed = !Objects.equals(warning, timeoutWarning) || protectionChanged;
        if (changed) {
            timeoutWarning = warning;
            armedTmuxPanes = armed;
            view.setShellTimeout(warning == null ? null : warning.text(),
                    warning == null ? null : ShellTimeout.describe(warning)
                            + (armed > 0 ? " · " + ShellTimeout.describeArmed(armed) : ""),
                    warning == null ? null : ShellTimeoutIndicator.icon(warning));
        }
        boolean diagnosticChanged = !message.equals(shellTimeoutDiagnostic);
        if (changed || holdChanged || diagnosticChanged) shellTimeoutDiagnostic = message;
        return new TimeoutChanges(changed, holdChanged, protectionChanged, diagnosticChanged);
    }
}
