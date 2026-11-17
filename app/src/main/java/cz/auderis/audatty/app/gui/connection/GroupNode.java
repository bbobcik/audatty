package cz.auderis.audatty.app.gui.connection;

import cz.auderis.audatty.app.gui.config.GroupConfigurationModel;
import cz.auderis.audatty.settings.ConfigurationSourceType;
import cz.auderis.audatty.settings.InheritableAuthenticationSettings;
import cz.auderis.audatty.settings.InheritableTerminalPreferences;
import lombok.Getter;
import lombok.Setter;

/**
 * Provides group node behavior for desktop application code.
 */
@Getter
@Setter
public final class GroupNode implements GroupConfigurationModel {
    private final String id;
    private final ConfigurationSourceType sourceType;
    private final boolean persisted;
    private String name;
    private InheritableTerminalPreferences terminalPreferences;
    private InheritableAuthenticationSettings authenticationSettings;
    private String sourceStatus = "";

    public void sourceStatus(String status) {
        this.sourceStatus = status;
    }

    @Override
    public String sourceStatus() {
        return sourceStatus;
    }

    public GroupNode(String id, String name, InheritableTerminalPreferences terminalPreferences, InheritableAuthenticationSettings authenticationSettings) {
        this(id, name, terminalPreferences, authenticationSettings, ConfigurationSourceType.INTERNAL, true);
    }

    public GroupNode(String id, String name, InheritableTerminalPreferences terminalPreferences, InheritableAuthenticationSettings authenticationSettings, ConfigurationSourceType sourceType, boolean persisted) {
        this.id = id;
        this.name = name;
        this.terminalPreferences = terminalPreferences;
        this.authenticationSettings = authenticationSettings;
        this.sourceType = sourceType == null ? ConfigurationSourceType.INTERNAL : sourceType;
        this.persisted = persisted;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String toString() {
        return name;
    }
}
