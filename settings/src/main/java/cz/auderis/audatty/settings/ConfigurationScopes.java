package cz.auderis.audatty.settings;

import java.util.Set;

/**
 * Provides named reusable scope sets for modular settings groups.
 */
public final class ConfigurationScopes {

    private ConfigurationScopes() {
    }

    /**
     * Returns the scope set for application-only settings.
     */
    public static Set<ConfigurationScope> applicationOnly() {
        return Set.of(ConfigurationScope.APPLICATION);
    }

    /**
     * Returns the scope set for runtime-session-only settings.
     */
    public static Set<ConfigurationScope> sessionOnly() {
        return Set.of(ConfigurationScope.SESSION);
    }

    /**
     * Returns the scope set for all group settings.
     */
    public static Set<ConfigurationScope> groups() {
        return Set.of(ConfigurationScope.INTERNAL_GROUP, ConfigurationScope.VIRTUAL_GROUP);
    }

    /**
     * Returns the scope set for Audatty-owned group settings.
     */
    public static Set<ConfigurationScope> internalGroupsOnly() {
        return Set.of(ConfigurationScope.INTERNAL_GROUP);
    }

    /**
     * Returns the scope set for externally-owned group sources.
     */
    public static Set<ConfigurationScope> virtualGroupsOnly() {
        return Set.of(ConfigurationScope.VIRTUAL_GROUP);
    }

    /**
     * Returns the scope set for all server settings.
     */
    public static Set<ConfigurationScope> servers() {
        return Set.of(ConfigurationScope.INTERNAL_SERVER, ConfigurationScope.VIRTUAL_SERVER);
    }

    /**
     * Returns the scope set for Audatty-owned server connection settings.
     */
    public static Set<ConfigurationScope> internalServersOnly() {
        return Set.of(ConfigurationScope.INTERNAL_SERVER);
    }

    /**
     * Returns the scope set for Audatty-owned overlay settings on virtual servers.
     */
    public static Set<ConfigurationScope> virtualServersOnly() {
        return Set.of(ConfigurationScope.VIRTUAL_SERVER);
    }

    /**
     * Returns all known configuration scopes.
     */
    public static Set<ConfigurationScope> all() {
        return Set.of(ConfigurationScope.values());
    }

    /**
     * Returns all scopes except virtual servers.
     */
    public static Set<ConfigurationScope> allExcludingVirtualServers() {
        return Set.of(
                ConfigurationScope.APPLICATION,
                ConfigurationScope.INTERNAL_GROUP,
                ConfigurationScope.VIRTUAL_GROUP,
                ConfigurationScope.INTERNAL_SERVER,
                ConfigurationScope.SESSION);
    }
}
