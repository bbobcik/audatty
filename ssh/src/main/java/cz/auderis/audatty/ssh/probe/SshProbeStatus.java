package cz.auderis.audatty.ssh.probe;

/**
 * Enumerates ssh probe status values used by SSH probe behavior.
 */

public enum SshProbeStatus {
    NOT_RUN,
    SUCCEEDED,
    WARNING,
    FAILED,
    TIMED_OUT,
    UNKNOWN
}
