package cz.auderis.audatty.settings;

import java.util.List;

/**
 * Persisted connection-tree group with inheritable child settings.
 */
public record ConnectionGroup(
        String id,
        String name,
        InheritableTerminalPreferences terminalPreferences,
        InheritableAuthenticationSettings authenticationSettings,
        List<ConnectionGroup> groups,
        List<SavedServerProfile> servers,
        ConfigurationSourceType sourceType
) {

    public ConnectionGroup(
            String id,
            String name,
            ConfigurationSourceType sourceType,
            InheritableTerminalPreferences terminalPreferences,
            InheritableAuthenticationSettings authenticationSettings,
            List<ConnectionGroup> groups,
            List<SavedServerProfile> servers
    ) {
        this(id, name, terminalPreferences, authenticationSettings, groups, servers, sourceType);
    }

    public ConnectionGroup {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("Connection group id must be specified");
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Connection group name must be specified");
        }
        if (terminalPreferences == null) {
            terminalPreferences = InheritableTerminalPreferences.empty();
        }
        if (authenticationSettings == null) {
            authenticationSettings = InheritableAuthenticationSettings.empty();
        }
        groups = groups == null ? List.of() : List.copyOf(groups);
        servers = servers == null ? List.of() : List.copyOf(servers);
        if (sourceType == null) {
            sourceType = ConfigurationSourceType.INTERNAL;
        }
    }

    public ConnectionGroup(
            String id,
            String name,
            InheritableTerminalPreferences terminalPreferences,
            List<ConnectionGroup> groups,
            List<SavedServerProfile> servers
    ) {
        this(id, name, terminalPreferences, null, groups, servers);
    }

    public ConnectionGroup(
            String id,
            String name,
            InheritableTerminalPreferences terminalPreferences,
            InheritableAuthenticationSettings authenticationSettings,
            List<ConnectionGroup> groups,
            List<SavedServerProfile> servers
    ) {
        this(id, name, terminalPreferences, authenticationSettings, groups, servers, null);
    }

    /**
     * Handles the root operation.
     */
    public static ConnectionGroup root() {
        return new ConnectionGroup(
                "root",
                "Connections",
                InheritableTerminalPreferences.empty(),
                InheritableAuthenticationSettings.empty(),
                List.of(),
                List.of(),
                ConfigurationSourceType.INTERNAL);
    }

    /**
     * Returns this group tree marked as belonging to the supplied source type.
     */
    public ConnectionGroup asSourceType(ConfigurationSourceType newSourceType) {
        return new ConnectionGroup(
                id,
                name,
                terminalPreferences,
                authenticationSettings,
                groups.stream()
                      .map(group -> group.asSourceType(newSourceType))
                      .toList(),
                servers,
                newSourceType);
    }
}
