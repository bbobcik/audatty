package cz.auderis.audatty.settings;

import java.util.List;
import java.util.UUID;

public record SavedServerProfile(
        String id,
        String name,
        String host,
        int port,
        String username,
        SavedServerAuthentication authentication,
        String privateKeyFile,
        String startupCommand,
        String presentationTitle,
        InheritableTerminalPreferences terminalPreferences,
        boolean mcpAccessEnabled,
        AntiIdleSettings antiIdleSettings,
        SshKeepaliveSettings keepaliveSettings,
        List<PortForwardingRule> portForwardingRules
) {

    public SavedServerProfile {
        if (id == null || id.isBlank()) {
            id = UUID.randomUUID().toString();
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Saved server name must be specified");
        }
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("Saved server host must be specified");
        }
        if (port <= 0 || port > 65_535) {
            throw new IllegalArgumentException("Saved server port must be between 1 and 65535");
        }
        if (username == null) {
            username = "";
        }
        if (privateKeyFile == null) {
            privateKeyFile = "";
        }
        if (startupCommand == null) {
            startupCommand = "";
        }
        if (presentationTitle == null) {
            presentationTitle = "";
        }
        if (terminalPreferences == null) {
            terminalPreferences = InheritableTerminalPreferences.empty();
        }
        if (antiIdleSettings == null) {
            antiIdleSettings = AntiIdleSettings.disabled();
        }
        if (keepaliveSettings == null) {
            keepaliveSettings = SshKeepaliveSettings.disabled();
        }
        if (portForwardingRules == null) {
            portForwardingRules = List.of();
        } else {
            portForwardingRules = List.copyOf(portForwardingRules);
        }
    }

    public static SavedServerProfile password(String name, String host, int port, String username) {
        return new SavedServerProfile(
                UUID.randomUUID().toString(),
                name,
                host,
                port,
                username,
                SavedServerAuthentication.PASSWORD,
                "",
                "",
                "",
                InheritableTerminalPreferences.empty(),
                false,
                AntiIdleSettings.disabled(),
                SshKeepaliveSettings.disabled(),
                List.of());
    }

    public SavedServerProfile(
            String id,
            String name,
            String host,
            int port,
            String username,
            SavedServerAuthentication authentication,
            String privateKeyFile,
            String startupCommand,
            InheritableTerminalPreferences terminalPreferences
    ) {
        this(id, name, host, port, username, authentication, privateKeyFile, startupCommand, "", terminalPreferences, false, null, null, null);
    }

    public SavedServerProfile(
            String id,
            String name,
            String host,
            int port,
            String username,
            SavedServerAuthentication authentication,
            String privateKeyFile,
            String startupCommand,
            InheritableTerminalPreferences terminalPreferences,
            boolean mcpAccessEnabled
    ) {
        this(id, name, host, port, username, authentication, privateKeyFile, startupCommand, "", terminalPreferences, mcpAccessEnabled, null, null, null);
    }

    public SavedServerProfile(
            String id,
            String name,
            String host,
            int port,
            String username,
            SavedServerAuthentication authentication,
            String privateKeyFile,
            String startupCommand,
            InheritableTerminalPreferences terminalPreferences,
            boolean mcpAccessEnabled,
            AntiIdleSettings antiIdleSettings
    ) {
        this(id, name, host, port, username, authentication, privateKeyFile, startupCommand, "", terminalPreferences, mcpAccessEnabled, antiIdleSettings, null, null);
    }

    public SavedServerProfile(
            String id,
            String name,
            String host,
            int port,
            String username,
            SavedServerAuthentication authentication,
            String privateKeyFile,
            String startupCommand,
            InheritableTerminalPreferences terminalPreferences,
            boolean mcpAccessEnabled,
            AntiIdleSettings antiIdleSettings,
            SshKeepaliveSettings keepaliveSettings
    ) {
        this(id, name, host, port, username, authentication, privateKeyFile, startupCommand, "", terminalPreferences, mcpAccessEnabled, antiIdleSettings, keepaliveSettings, null);
    }

    public SavedServerProfile(
            String id,
            String name,
            String host,
            int port,
            String username,
            SavedServerAuthentication authentication,
            String privateKeyFile,
            String startupCommand,
            InheritableTerminalPreferences terminalPreferences,
            boolean mcpAccessEnabled,
            AntiIdleSettings antiIdleSettings,
            SshKeepaliveSettings keepaliveSettings,
            List<PortForwardingRule> portForwardingRules
    ) {
        this(id, name, host, port, username, authentication, privateKeyFile, startupCommand, "", terminalPreferences, mcpAccessEnabled, antiIdleSettings, keepaliveSettings, portForwardingRules);
    }
}
