package cz.auderis.audatty.settings;

/**
 * Persisted declaration of one top-level configuration source.
 *
 * <p>Internal sources contain an Audatty-owned group tree.
 * Virtual sources describe externally-owned configuration roots and may keep the
 * loaded tree empty because their live contents are discovered at runtime.</p>
 */
public record ConfigurationSourceSettings(
        String id,
        String name,
        ConfigurationSourceType type,
        boolean enabled,
        ConnectionGroup rootGroup,
        String location
) {

    public ConfigurationSourceSettings {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("Configuration source id must be specified");
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Configuration source name must be specified");
        }
        if (type == null) {
            type = ConfigurationSourceType.INTERNAL;
        }
        if (rootGroup == null) {
            rootGroup = new ConnectionGroup(id, name, type, InheritableTerminalPreferences.empty(),
                    InheritableAuthenticationSettings.empty(), java.util.List.of(), java.util.List.of());
        }
        location = location == null ? "" : location;
    }

    public ConfigurationSourceSettings(String id, String name, ConfigurationSourceType type, boolean enabled,
                                       ConnectionGroup rootGroup) {
        this(id, name, type, enabled, rootGroup, null);
    }

    /**
     * Creates the default Audatty-owned connection source.
     */
    public static ConfigurationSourceSettings internalRoot(ConnectionGroup rootGroup) {
        ConnectionGroup group = rootGroup == null ? ConnectionGroup.root() : rootGroup.asSourceType(ConfigurationSourceType.INTERNAL);
        return new ConfigurationSourceSettings("internal", "Audatty", ConfigurationSourceType.INTERNAL, true, group);
    }

    /**
     * Creates the built-in OpenSSH configuration source declaration.
     */
    public static ConfigurationSourceSettings sshConfig() {
        return new ConfigurationSourceSettings("ssh-config", "OpenSSH config", ConfigurationSourceType.SSH_CONFIG, true,
                new ConnectionGroup("ssh-config", "OpenSSH config", ConfigurationSourceType.SSH_CONFIG,
                        InheritableTerminalPreferences.empty(), InheritableAuthenticationSettings.empty(),
                        java.util.List.of(), java.util.List.of()));
    }
}
