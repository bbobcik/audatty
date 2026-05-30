package cz.auderis.audatty.settings;

/**
 * Describes which parts of a configuration target may be changed through Audatty.
 */
public enum ConfigurationEditCapability {
    APPLICATION_SETTINGS,
    GROUP_SETTINGS,
    SERVER_CONNECTION_FIELDS,
    AUDATTY_OVERLAY_SETTINGS,
    RUNTIME_SESSION_SETTINGS
}
