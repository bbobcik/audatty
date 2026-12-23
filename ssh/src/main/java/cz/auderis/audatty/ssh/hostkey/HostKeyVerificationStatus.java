package cz.auderis.audatty.ssh.hostkey;

/**
 * Enumerates host key verification status values used by host-key verification behavior.
 */

public enum HostKeyVerificationStatus {
    KNOWN_MATCH,
    TRUSTED_NEW_KEY,
    TRUSTED_HOST_CERTIFICATE,
    HOST_CERTIFICATE_REJECTED,
    UNKNOWN_REJECTED,
    CHANGED_KEY,
    SESSION_KEY_MATCH
}
