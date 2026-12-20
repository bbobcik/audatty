package cz.auderis.audatty.settings;

import com.fasterxml.jackson.annotation.JsonProperty;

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
        ConfigurationTree configurationTree,
        @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
        ConnectionGroup rootGroup,
        McpSettings mcpSettings,
        @JsonProperty(access = JsonProperty.Access.WRITE_ONLY) List<InputSequence> inputSequences,
        PresentationSettings presentationSettings,
        @JsonProperty(access = JsonProperty.Access.WRITE_ONLY) List<SensitiveTextEntry> sensitiveTextEntries,
        UiLayoutSettings uiLayoutSettings,
        SystemPreferences systemPreferences
) {

    public ApplicationSettings(String applicationName, String lastHost, int lastPort, String lastUsername,
                               String lastPrivateKeyFile, int scrollbackSize, TerminalPreferences terminalPreferences,
                               ConfigurationTree configurationTree, ConnectionGroup rootGroup, McpSettings mcpSettings,
                               List<InputSequence> inputSequences, PresentationSettings presentationSettings,
                               List<SensitiveTextEntry> sensitiveTextEntries, UiLayoutSettings uiLayoutSettings) {
        this(applicationName, lastHost, lastPort, lastUsername, lastPrivateKeyFile, scrollbackSize, terminalPreferences,
                configurationTree, rootGroup, mcpSettings, inputSequences, presentationSettings, sensitiveTextEntries,
                uiLayoutSettings, null);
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
        this(applicationName, lastHost, lastPort, lastUsername, lastPrivateKeyFile, scrollbackSize, terminalPreferences, null, null, null, null, null, null, null);
    }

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
            terminalPreferences = TerminalPreferences.defaults()
                                                     .withScrollbackSize(scrollbackSize);
        }
        if (configurationTree == null) {
            configurationTree = rootGroup == null ? ConfigurationTree.defaults() : ConfigurationTree.fromLegacyRoot(rootGroup);
        }
        rootGroup = configurationTree.internalRootGroup();
        if (!"root".equals(rootGroup.id())) {
            throw new IllegalArgumentException("Root connection group id must be root");
        }
        if (mcpSettings == null) {
            mcpSettings = McpSettings.defaults();
        }
        var applicationScope = ScopedInputSequences.Scope.application();
        if (configurationTree.inputSequenceCatalog() == null) {
            configurationTree = configurationTree.withInputSequenceCatalog(ScopedInputSequences.empty()
                    .with(applicationScope, ScopedInputSequences.migrate(inputSequences, sensitiveTextEntries)));
        }
        var global = configurationTree.inputSequenceCatalog().entries(applicationScope);
        inputSequences = global.stream().filter(entry -> !entry.sensitive())
                .map(entry -> new InputSequence(entry.id(), entry.name(), entry.text())).toList();
        sensitiveTextEntries = global.stream().filter(ScopedInputSequences.Entry::sensitive)
                .map(entry -> new SensitiveTextEntry(entry.vaultId(), entry.name())).toList();
        if (presentationSettings == null) {
            presentationSettings = PresentationSettings.defaults();
        }
        if (uiLayoutSettings == null) {
            uiLayoutSettings = UiLayoutSettings.defaults();
        }
        if (systemPreferences == null) {
            systemPreferences = SystemPreferences.defaults();
        }
        scrollbackSize = terminalPreferences.scrollbackSize();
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
        this(applicationName, lastHost, lastPort, lastUsername, lastPrivateKeyFile, scrollbackSize, terminalPreferences, null, rootGroup, null, null, null, null, null);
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
        this(applicationName, lastHost, lastPort, lastUsername, lastPrivateKeyFile, scrollbackSize, terminalPreferences, null, rootGroup, mcpSettings, null, null, null, null);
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
            McpSettings mcpSettings,
            List<InputSequence> inputSequences,
            PresentationSettings presentationSettings,
            List<SensitiveTextEntry> sensitiveTextEntries
    ) {
        this(applicationName, lastHost, lastPort, lastUsername, lastPrivateKeyFile, scrollbackSize, terminalPreferences,
                null, rootGroup, mcpSettings, inputSequences, presentationSettings, sensitiveTextEntries, null);
    }

    public ApplicationSettings(
            String applicationName,
            String lastHost,
            int lastPort,
            String lastUsername,
            String lastPrivateKeyFile,
            int scrollbackSize
    ) {
        this(applicationName, lastHost, lastPort, lastUsername, lastPrivateKeyFile, scrollbackSize, null, null, null, null, null, null, null, null);
    }

    public ApplicationSettings(
            String applicationName,
            String lastHost,
            int lastPort,
            String lastUsername,
            String lastPrivateKeyFile,
            int scrollbackSize,
            TerminalPreferences terminalPreferences,
            ConfigurationTree configurationTree,
            McpSettings mcpSettings,
            List<InputSequence> inputSequences,
            PresentationSettings presentationSettings,
            List<SensitiveTextEntry> sensitiveTextEntries
    ) {
        this(applicationName, lastHost, lastPort, lastUsername, lastPrivateKeyFile, scrollbackSize, terminalPreferences,
                configurationTree, null, mcpSettings, inputSequences, presentationSettings, sensitiveTextEntries, null);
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
                TerminalPreferences.DEFAULT_SCROLLBACK_ROWS,
                TerminalPreferences.defaults(),
                ConfigurationTree.defaults(),
                ConnectionGroup.root(),
                McpSettings.defaults(),
                List.of(),
                PresentationSettings.defaults(),
                List.of(),
                UiLayoutSettings.defaults());
    }

    /**
     * Handles the with input sequences operation.
     */
    public ApplicationSettings withInputSequences(List<InputSequence> newInputSequences) {
        return withLegacySequences(newInputSequences, sensitiveTextEntries);
    }

    /**
     * Handles the with sensitive text entries operation.
     */
    public ApplicationSettings withSensitiveTextEntries(List<SensitiveTextEntry> newSensitiveTextEntries) {
        return withLegacySequences(inputSequences, newSensitiveTextEntries);
    }

    private ApplicationSettings withLegacySequences(List<InputSequence> normal, List<SensitiveTextEntry> sensitive) {
        var catalog = configurationTree.inputSequenceCatalog().with(ScopedInputSequences.Scope.application(),
                ScopedInputSequences.migrate(normal, sensitive));
        return withConfigurationTree(configurationTree.withInputSequenceCatalog(catalog));
    }

    /**
     * Returns a copy with updated implicit GUI layout settings.
     */
    public ApplicationSettings withUiLayoutSettings(UiLayoutSettings newUiLayoutSettings) {
        return new ApplicationSettings(
                applicationName,
                lastHost,
                lastPort,
                lastUsername,
                lastPrivateKeyFile,
                scrollbackSize,
                terminalPreferences,
                configurationTree,
                rootGroup,
                mcpSettings,
                inputSequences,
                presentationSettings,
                sensitiveTextEntries,
                newUiLayoutSettings, systemPreferences);
    }

    public ApplicationSettings withConfigurationTree(ConfigurationTree tree) {
        return new ApplicationSettings(applicationName, lastHost, lastPort, lastUsername, lastPrivateKeyFile,
                scrollbackSize, terminalPreferences, tree, rootGroup, mcpSettings, inputSequences, presentationSettings,
                sensitiveTextEntries, uiLayoutSettings, systemPreferences);
    }

    public ApplicationSettings withSystemPreferences(SystemPreferences preferences) {
        return new ApplicationSettings(applicationName, lastHost, lastPort, lastUsername, lastPrivateKeyFile,
                scrollbackSize, terminalPreferences, configurationTree, rootGroup, mcpSettings, inputSequences,
                presentationSettings, sensitiveTextEntries, uiLayoutSettings, preferences);
    }
}
