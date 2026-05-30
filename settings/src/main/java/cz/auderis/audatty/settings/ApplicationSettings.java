package cz.auderis.audatty.settings;

import java.util.List;

/**
 * Root persisted application settings document.
 *
 * <p>The record preserves compatibility with older settings files by supplying
 * defaults for fields introduced after the first implementation phases.</p>
 */
public record ApplicationSettings(
        String applicationName,
        String lastHost,
        int lastPort,
        String lastUsername,
        String lastPrivateKeyFile,
        int scrollbackSize,
        TerminalPreferences terminalPreferences,
        ConnectionGroup rootGroup,
        McpSettings mcpSettings,
        List<InputSequence> inputSequences,
        PresentationSettings presentationSettings,
        List<SensitiveTextEntry> sensitiveTextEntries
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
        if (inputSequences == null) {
            inputSequences = List.of();
        } else {
            inputSequences = List.copyOf(inputSequences);
        }
        if (presentationSettings == null) {
            presentationSettings = PresentationSettings.defaults();
        }
        if (sensitiveTextEntries == null) {
            sensitiveTextEntries = List.of();
        } else {
            sensitiveTextEntries = List.copyOf(sensitiveTextEntries);
        }
        scrollbackSize = terminalPreferences.scrollbackSize();
    }
    /**
     * Handles the defaults operation.
     */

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
                McpSettings.defaults(),
                List.of(),
                PresentationSettings.defaults(),
                List.of());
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
        this(applicationName, lastHost, lastPort, lastUsername, lastPrivateKeyFile, scrollbackSize, terminalPreferences, null, null, null, null, null);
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
        this(applicationName, lastHost, lastPort, lastUsername, lastPrivateKeyFile, scrollbackSize, terminalPreferences, rootGroup, null, null, null, null);
    }

    public ApplicationSettings(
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
        this(applicationName, lastHost, lastPort, lastUsername, lastPrivateKeyFile, scrollbackSize, terminalPreferences, rootGroup, mcpSettings, null, null, null);
    }

    public ApplicationSettings(
            String applicationName,
            String lastHost,
            int lastPort,
            String lastUsername,
            String lastPrivateKeyFile,
            int scrollbackSize
    ) {
        this(applicationName, lastHost, lastPort, lastUsername, lastPrivateKeyFile, scrollbackSize, null, null, null, null, null, null);
    }
    /**
     * Handles the with input sequences operation.
     */

    public ApplicationSettings withInputSequences(List<InputSequence> newInputSequences) {
        return new ApplicationSettings(
                applicationName,
                lastHost,
                lastPort,
                lastUsername,
                lastPrivateKeyFile,
                scrollbackSize,
                terminalPreferences,
                rootGroup,
                mcpSettings,
                newInputSequences,
                presentationSettings,
                sensitiveTextEntries);
    }
    /**
     * Handles the with sensitive text entries operation.
     */

    public ApplicationSettings withSensitiveTextEntries(List<SensitiveTextEntry> newSensitiveTextEntries) {
        return new ApplicationSettings(
                applicationName,
                lastHost,
                lastPort,
                lastUsername,
                lastPrivateKeyFile,
                scrollbackSize,
                terminalPreferences,
                rootGroup,
                mcpSettings,
                inputSequences,
                presentationSettings,
                newSensitiveTextEntries);
    }
}
