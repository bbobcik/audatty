package cz.auderis.audatty.ssh;

/**
 * Enumerates ssh shell session event type values used by SSH transport behavior.
 */

public enum SshShellSessionEventType {
    STATE,
    CONNECTION_STEP,
    OUTPUT,
    CLOSED,
    FAILURE
}
