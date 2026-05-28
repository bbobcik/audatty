package cz.auderis.audatty.settings;

public record ApplicationSettings(
        String applicationName,
        String lastHost,
        int lastPort,
        String lastUsername,
        String lastPrivateKeyFile,
        int scrollbackSize,
        TerminalPreferences terminalPreferences,
        ConnectionGroup rootGroup,
        McpSettings mcpSettings
) {

    public ApplicationSettings {
        if (applicationName == null || applicationName.isBlank()) {
            throw new IllegalArgumentException("Application name must be specified");
        }
        if (lastHost == null) {
            lastHost = "";
        }
        if (lastPort <= 0 || lastPort > 65_535) {
            throw new IllegalArgumentException("Last SSH port must be between 1 and 65535");
        }
        if (lastUsername == null) {
            lastUsername = "";
        }
        if (lastPrivateKeyFile == null) {
            lastPrivateKeyFile = "";
        }
        if (scrollbackSize < 0) {
            throw new IllegalArgumentException("Scrollback size must not be negative");
        }
        if (terminalPreferences == null) {
            terminalPreferences = TerminalPreferences.defaults().withScrollbackSize(scrollbackSize);
        }
        if (rootGroup == null) {
            rootGroup = ConnectionGroup.root();
        }
        if (!"root".equals(rootGroup.id())) {
            throw new IllegalArgumentException("Root connection group id must be root");
        }
        if (mcpSettings == null) {
            mcpSettings = McpSettings.defaults();
        }
        scrollbackSize = terminalPreferences.scrollbackSize();
    }

    public static ApplicationSettings defaults() {
        return new ApplicationSettings(
                "Audatty",
                "",
                22,
                "",
                "",
                1_000,
                TerminalPreferences.defaults(),
                ConnectionGroup.root(),
                McpSettings.defaults());
    }

    public ApplicationSettings(
            String applicationName,
            String lastHost,
            int lastPort,
            String lastUsername,
            String lastPrivateKeyFile,
            int scrollbackSize,
            TerminalPreferences terminalPreferences
    ) {
        this(applicationName, lastHost, lastPort, lastUsername, lastPrivateKeyFile, scrollbackSize, terminalPreferences, null, null);
    }

    public ApplicationSettings(
            String applicationName,
            String lastHost,
            int lastPort,
            String lastUsername,
            String lastPrivateKeyFile,
            int scrollbackSize,
            TerminalPreferences terminalPreferences,
            ConnectionGroup rootGroup
    ) {
        this(applicationName, lastHost, lastPort, lastUsername, lastPrivateKeyFile, scrollbackSize, terminalPreferences, rootGroup, null);
    }

    public ApplicationSettings(
            String applicationName,
            String lastHost,
            int lastPort,
            String lastUsername,
            String lastPrivateKeyFile,
            int scrollbackSize
    ) {
        this(applicationName, lastHost, lastPort, lastUsername, lastPrivateKeyFile, scrollbackSize, null, null, null);
    }
}
