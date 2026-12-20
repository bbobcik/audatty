package cz.auderis.audatty.app.session;

import cz.auderis.audatty.ssh.SshConnectionState;

/**
 * Carries terminal session status data across desktop application boundaries.
 */

public record TerminalSessionStatus(
        SshConnectionState connectionState,
        String message,
        boolean alternateScreen
) {

    public TerminalSessionStatus {
        if (connectionState == null) {
            throw new IllegalArgumentException("Connection state must be specified");
        }
        message = message == null || message.isBlank() ? connectionState.name() : message;
    }

    /**
     * Handles the disconnected operation.
     */
    public static TerminalSessionStatus disconnected(boolean alternateScreen) {
        return new TerminalSessionStatus(SshConnectionState.DISCONNECTED, "DISCONNECTED", alternateScreen);
    }

    /** Give recovery guidance priority over keyboard cues when no shell is connected. */
    public String statusBarText(String normalText) {
        return (connectionState == SshConnectionState.DISCONNECTED || connectionState == SshConnectionState.FAILED)
                && !message.equals(connectionState.name())
                ? message : normalText;
    }

    /**
     * Handles the display text operation.
     */
    public String displayText() {
        return message + (alternateScreen ? " | ALT SCREEN" : " | MAIN SCREEN");
    }
}
