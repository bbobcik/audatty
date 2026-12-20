package cz.auderis.audatty.app.gui.session;

import cz.auderis.audatty.app.session.ShellTimeout;
import cz.auderis.audatty.app.session.TerminalSessionStatus;
import cz.auderis.audatty.app.session.TerminalSessionCoordinator;
import cz.auderis.audatty.app.gui.diagnostics.LiveCommunicationDialog;
import cz.auderis.audatty.app.gui.shell.SessionTerminalView;
import cz.auderis.audatty.app.gui.shell.SessionAppearance;
import cz.auderis.audatty.app.gui.connection.ConnectionNodeKey;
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
public final class ActiveSessionNode {
    private final String id;
    private final long ordinal;
    private final String title;
    private final String presentationTitle;
    private final TerminalPanel terminalPanel;
    private final TerminalSessionCoordinator coordinator;
    private final SessionTerminalView view;
    @Setter(AccessLevel.PUBLIC)
    private cz.auderis.audatty.settings.SessionAttentionSettings notificationOverride;
    private String roleLabel = "";
    private volatile TerminalSessionStatus status;
    private boolean pendingConnection;
    private ConnectionNodeKey sequenceProfile;
    @Getter(AccessLevel.NONE)
    CompletionStage<Void> retirement;
    boolean retirementFailed;
    @Getter(AccessLevel.NONE)
    private final Set<JDialog> dialogs = new HashSet<>();
    private CommandEditorDialog commandEditor;
    private volatile String remoteTitle = "";
    private ShellTimeout.Warning timeoutWarning;
    private boolean shellHoldAvailable;
    private boolean shellHeld;
    private long armedTmuxPanes;
    private String shellTimeoutDiagnostic = "";
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private LiveCommunicationDialog liveCommunicationDialog;

    public ActiveSessionNode(String id, long ordinal, String title, String presentationTitle,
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

    public String stateLabel() {
        return isRetiring() ? retirementFailed ? "CLOSE FAILED" : "CLOSING" : status.connectionState().name();
    }

    public String displayLabel() {
        return title + " #" + ordinal + (roleLabel.isBlank() ? "" : " · " + roleLabel);
    }

    public String roleLabel() {
        return roleLabel;
    }

    public void setRoleLabel(String role) {
        roleLabel = role;
        view.setSessionIdentity(displayLabel(), destinationLabel());
    }

    public long ordinal() {
        return ordinal;
    }

    public SessionTerminalView view() {
        return view;
    }

    public SessionAppearance appearance() {
        return switch (coordinator.executionContext().environment()) {
            case PRODUCTION -> new SessionAppearance("PROD", true);
            case TEST -> new SessionAppearance("TEST", false);
            case DEVELOPMENT -> new SessionAppearance("DEV", false);
            case UNSPECIFIED -> new SessionAppearance("", false);
        };
    }

    public String destinationLabel() {
        return coordinator.semanticStateSource().snapshot().identity()
                .map(identity -> identity.username() + "@" + identity.remoteHost() + ":" + identity.remotePort())
                .orElse("");
    }

    public String locationLabel() {
        String destination = destinationLabel();
        return displayLabel() + (destination.isBlank() ? "" : " · " + destination);
    }

    public String targetLabel() {
        String environment = appearance().environmentText();
        return locationLabel() + (environment.isBlank() ? "" : " · " + environment);
    }

    public void updateStatus(TerminalSessionStatus value) { status = value; }
    public void updateRemoteTitle(String value) { remoteTitle = value; }
    public void setConnectionPending(boolean value) { pendingConnection = value; }
    public void setSequenceProfile(ConnectionNodeKey value) { sequenceProfile = value; }
    public void setCommandEditor(CommandEditorDialog value) { commandEditor = value; }
    public boolean retirementFailed() { return retirementFailed; }

    public boolean isRetiring() {
        return retirement != null;
    }

    public void trackDialog(JDialog dialog) { dialogs.add(dialog); }

    public void untrackDialog(JDialog dialog) { dialogs.remove(dialog); }

    public void forEachDialog(Consumer<JDialog> action) { Set.copyOf(dialogs).forEach(action); }

    public boolean hasVisibleModalDialog() {
        return dialogs.stream().anyMatch(dialog -> dialog.isShowing() && dialog.isModal());
    }

    public void disposeCommunicationDialog() {
        if (liveCommunicationDialog != null) liveCommunicationDialog.dispose();
    }

    public LiveCommunicationDialog communicationDialog() { return liveCommunicationDialog; }

    public void registerCommunicationDialog(LiveCommunicationDialog dialog) { liveCommunicationDialog = dialog; }

    public boolean clearCommunicationDialog(LiveCommunicationDialog expected) {
        if (liveCommunicationDialog != expected) return false;
        liveCommunicationDialog = null;
        return true;
    }

    public void updateHoldAvailability(boolean available) {
        if (available != shellHoldAvailable) {
            shellHoldAvailable = available;
            view.refreshTools();
        }
    }

    public record TimeoutChanges(boolean changed, boolean holdChanged, boolean protectionChanged, boolean diagnosticChanged) {}

    public TimeoutChanges updateTimeout(ShellTimeout.Warning warning, long armed, boolean held, String message) {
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
        if (diagnosticChanged) {
            shellTimeoutDiagnostic = message;
            view.refreshTools();
        }
        return new TimeoutChanges(changed, holdChanged, protectionChanged, diagnosticChanged);
    }
}
