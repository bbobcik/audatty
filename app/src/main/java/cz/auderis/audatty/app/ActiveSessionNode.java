package cz.auderis.audatty.app;

import cz.auderis.audatty.terminal.swing.TerminalPanel;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;

import javax.swing.JDialog;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CompletionStage;

/**
 * Provides active session node behavior for desktop application code.
 */
@Getter
@Setter(value = AccessLevel.PACKAGE)
final class ActiveSessionNode {
    final String id;
    final String title;
    final String presentationTitle;
    final TerminalPanel terminalPanel;
    final TerminalSessionCoordinator coordinator;
    volatile TerminalSessionStatus status;
    boolean pendingConnection;
    CompletionStage<Void> retirement;
    boolean retirementFailed;
    final Set<JDialog> dialogs = new HashSet<>();
    volatile String remoteTitle = "";
    JDialog liveCommunicationDialog;

    ActiveSessionNode(String id, String title, String presentationTitle, TerminalPanel terminalPanel, TerminalSessionCoordinator coordinator) {
        this.id = id;
        this.title = title;
        this.presentationTitle = presentationTitle == null ? "" : presentationTitle;
        this.terminalPanel = terminalPanel;
        this.coordinator = coordinator;
        this.status = TerminalSessionStatus.disconnected(false);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String toString() {
        String state = isRetiring() ? retirementFailed ? "CLOSE FAILED" : "CLOSING" : status.connectionState().name();
        return title + (remoteTitle.isBlank() ? "" : " \u2014 " + remoteTitle) + " [" + state + "]";
    }

    boolean isRetiring() {
        return retirement != null;
    }
}
