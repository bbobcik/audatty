package cz.auderis.audatty.ssh.hostkey;

/**
 * Enumerates host key decision values used by host-key verification behavior.
 */

public enum HostKeyDecision {
    TRUST_AND_STORE,
    REJECT
}
