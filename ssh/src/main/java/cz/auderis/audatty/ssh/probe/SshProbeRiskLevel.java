package cz.auderis.audatty.ssh.probe;

/**
 * Enumerates ssh probe risk level values used by SSH probe behavior.
 */

public enum SshProbeRiskLevel {
    READ_ONLY,
    LOCAL_LOAD,
    REMOTE_STATE_CHANGE
}
