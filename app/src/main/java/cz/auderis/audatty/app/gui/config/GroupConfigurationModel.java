package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.settings.ConfigurationSourceType;
import cz.auderis.audatty.settings.InheritableAuthenticationSettings;
import cz.auderis.audatty.settings.InheritableTerminalPreferences;

/**
 * Mutable view model used by configuration tabs that edit a connection group.
 */
public interface GroupConfigurationModel {

    default String sourceStatus() {
        return "";
    }

    /**
     * Returns the stable group identifier.
     */
    String id();

    /**
     * Returns the editable display name.
     */
    String name();

    /**
     * Updates the display name after validation.
     */
    void name(String name);

    /**
     * Returns terminal preferences inherited by descendant groups and servers.
     */
    InheritableTerminalPreferences terminalPreferences();

    /**
     * Stores terminal preferences inherited by descendant groups and servers.
     */
    void terminalPreferences(InheritableTerminalPreferences terminalPreferences);

    /**
     * Returns authentication inheritance settings.
     */
    InheritableAuthenticationSettings authenticationSettings();

    /**
     * Stores authentication inheritance settings.
     */
    void authenticationSettings(InheritableAuthenticationSettings authenticationSettings);

    /**
     * Returns the owning configuration source type.
     */
    ConfigurationSourceType sourceType();

    /**
     * Returns true when the node is persisted in Audatty settings.
     */
    boolean persisted();
}
