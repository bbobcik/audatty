package cz.auderis.audatty.ssh;

/**
 * Enumerates ssh connection state values used by SSH transport behavior.
 */

public enum SshConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    DISCONNECTING,
    FAILED
}
