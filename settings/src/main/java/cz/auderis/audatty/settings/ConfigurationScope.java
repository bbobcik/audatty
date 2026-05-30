package cz.auderis.audatty.settings;

/**
 * Names a settings applicability target for modular configuration groups and tabs.
 */
public enum ConfigurationScope {
    APPLICATION,
    INTERNAL_GROUP,
    VIRTUAL_GROUP,
    INTERNAL_SERVER,
    VIRTUAL_SERVER,
    SESSION
}
