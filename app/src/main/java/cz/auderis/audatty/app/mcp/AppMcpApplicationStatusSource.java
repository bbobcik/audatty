package cz.auderis.audatty.app.mcp;

import com.google.inject.Inject;
import com.google.inject.Provider;
import cz.auderis.audatty.mcp.api.McpApplicationStatus;
import cz.auderis.audatty.mcp.api.McpApplicationStatusSource;
import cz.auderis.audatty.mcp.api.McpRuntime;

/**
 * Provides app mcp application status source behavior for desktop application code.
 */

final class AppMcpApplicationStatusSource implements McpApplicationStatusSource {

    private final Provider<McpRuntime> mcpRuntimeProvider;
    private final AppVersionSource version;

    /**
     * {@inheritDoc}
     */
    @Inject
    AppMcpApplicationStatusSource(Provider<McpRuntime> mcpRuntimeProvider, AppVersionSource version) {
        this.mcpRuntimeProvider = mcpRuntimeProvider;
        this.version = version;
    }

    @Override
    public McpApplicationStatus applicationStatus() {
        return new McpApplicationStatus(
                "Audatty",
                version.version(),
                mcpRuntimeProvider.get()
                                  .status()
                                  .state());
    }
}
