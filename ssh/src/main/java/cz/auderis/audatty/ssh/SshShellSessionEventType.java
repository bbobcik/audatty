package cz.auderis.audatty.ssh;

public enum SshShellSessionEventType {
    STATE,
    CONNECTION_STEP,
    OUTPUT,
    CLOSED,
    FAILURE
}
