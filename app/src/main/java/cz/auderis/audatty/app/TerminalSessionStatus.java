package cz.auderis.audatty.app;

import cz.auderis.audatty.ssh.SshConnectionState;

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

    public static TerminalSessionStatus disconnected(boolean alternateScreen) {
        return new TerminalSessionStatus(SshConnectionState.DISCONNECTED, "DISCONNECTED", alternateScreen);
    }

    public String displayText() {
        return message + (alternateScreen ? " | ALT SCREEN" : " | MAIN SCREEN");
    }
}
