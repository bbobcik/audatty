package cz.auderis.audatty.ssh.hostkey;

public enum HostKeyVerificationStatus {
    KNOWN_MATCH,
    TRUSTED_NEW_KEY,
    UNKNOWN_REJECTED,
    CHANGED_KEY
}
