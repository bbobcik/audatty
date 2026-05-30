package cz.auderis.audatty.app;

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

    /**
     * {@inheritDoc}
     */
    @Inject
    AppMcpApplicationStatusSource(Provider<McpRuntime> mcpRuntimeProvider) {
        this.mcpRuntimeProvider = mcpRuntimeProvider;
    }

    @Override
    public McpApplicationStatus applicationStatus() {
        return new McpApplicationStatus(
                "Audatty",
                appVersion(),
                mcpRuntimeProvider.get()
                                  .status()
                                  .state());
    }

    private String appVersion() {
        String implementationVersion = AppMcpApplicationStatusSource.class.getPackage()
                                                                          .getImplementationVersion();
        return implementationVersion == null ? "0.1.0-SNAPSHOT" : implementationVersion;
    }
}
