package cz.auderis.audatty.app.mcp;

import com.google.inject.Inject;
import cz.auderis.audatty.mcp.api.McpConnectionProfileSource;
import cz.auderis.audatty.mcp.api.McpConnectionProfileSummary;
import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.settings.ApplicationSettingsStore;
import cz.auderis.audatty.settings.ConnectionGroup;
import cz.auderis.audatty.settings.SavedServerAuthentication;
import cz.auderis.audatty.settings.SavedServerProfile;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Provides app mcp connection profile source behavior for desktop application code.
 */

@Slf4j
final class AppMcpConnectionProfileSource implements McpConnectionProfileSource {

    private final ApplicationSettingsStore settingsStore;

    /**
     * {@inheritDoc}
     */
    @Inject
    AppMcpConnectionProfileSource(ApplicationSettingsStore settingsStore) {
        this.settingsStore = settingsStore;
    }

    @Override
    public List<McpConnectionProfileSummary> listConnectionProfiles() {
        log.trace("Listing MCP-visible connection profiles");
        try {
            ApplicationSettings settings = settingsStore.load();
            List<McpConnectionProfileSummary> summaries = new ArrayList<>();
            collect(settings.rootGroup(), SavedServerAuthentication.PASSWORD, summaries);
            log.info("MCP-visible connection profiles listed count={}", summaries.size());
            return List.copyOf(summaries);
        } catch (IOException exception) {
            log.warn("Cannot load settings for MCP connection profile summary", exception);
            throw new UncheckedIOException("Cannot load settings for MCP connection profile summary", exception);
        }
    }

    private void collect(
            ConnectionGroup group,
            SavedServerAuthentication inheritedAuthentication,
            List<McpConnectionProfileSummary> summaries
    ) {
        SavedServerAuthentication groupAuthentication = group.authenticationSettings()
                                                             .authentication();
        SavedServerAuthentication effectiveAuthentication = groupAuthentication == null ? inheritedAuthentication : groupAuthentication;
        for (SavedServerProfile profile : group.servers()) {
            if (profile.mcpAccessEnabled()) {
                summaries.add(toSummary(profile, effectiveAuthentication));
            }
        }
        group.groups()
             .forEach(child -> collect(child, effectiveAuthentication, summaries));
    }

    /**
     * Converts the current state into the to summary representation.
     */
    private McpConnectionProfileSummary toSummary(SavedServerProfile profile, SavedServerAuthentication inheritedAuthentication) {
        SavedServerAuthentication authentication = profile.authentication();
        SavedServerAuthentication effectiveAuthentication = authentication == null ? inheritedAuthentication : authentication;
        return new McpConnectionProfileSummary(
                profile.id(),
                profile.name(),
                profile.host(),
                profile.port(),
                profile.username(),
                effectiveAuthentication.name(),
                profile.mcpAccessPreset()
                       .name());
    }
}
