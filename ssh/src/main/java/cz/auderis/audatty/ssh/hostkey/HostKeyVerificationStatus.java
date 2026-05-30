package cz.auderis.audatty.ssh.hostkey;

/**
 * Enumerates host key verification status values used by host-key verification behavior.
 */

public enum HostKeyVerificationStatus {
    KNOWN_MATCH,
    TRUSTED_NEW_KEY,
    UNKNOWN_REJECTED,
    CHANGED_KEY
}
