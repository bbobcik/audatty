package cz.auderis.audatty.settings;

/**
 * Identifies who owns a top-level configuration source in the connection tree.
 */
public enum ConfigurationSourceType {

    /**
     * Audatty owns and persists the full group and server subtree.
     */
    INTERNAL,

    /**
     * OpenSSH configuration owns connection fields while Audatty may persist overlays.
     */
    SSH_CONFIG,

    /** Audatty reads direct SSH profiles from a separate inventory file. */
    FILE_INVENTORY
}
