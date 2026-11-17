package cz.auderis.audatty.app.mcp;

import com.google.inject.Inject;
import cz.auderis.audatty.mcp.api.McpConnectionProfileSource;
import cz.auderis.audatty.mcp.api.McpConnectionProfileSummary;
import cz.auderis.audatty.mcp.api.McpOperations;
import cz.auderis.audatty.mcp.api.McpResource;
import cz.auderis.audatty.mcp.api.McpTool;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

import java.util.List;

/**
 * Provides connection manager mcp operations behavior for desktop application code.
 */

@RequiredArgsConstructor(access = AccessLevel.PACKAGE, onConstructor_ = @Inject)
final class ConnectionManagerMcpOperations implements McpOperations {

    static final String CONNECTIONS_RESOURCE_URI = "audatty://connection-manager/profiles";
    static final String CONNECTIONS_TOOL_NAME = "connectionManager.profiles.list";

    private final McpConnectionProfileSource profileSource;

    @McpResource(
            uri = CONNECTIONS_RESOURCE_URI,
            name = "MCP-enabled saved servers",
            description = "Saved server profiles that allow MCP access.")
    List<McpConnectionProfileSummary> readConnectionProfiles() {
        return profileSource.listConnectionProfiles();
    }

    @McpTool(
            name = CONNECTIONS_TOOL_NAME,
            description = "List saved server profiles that allow MCP access.",
            title = "List MCP-enabled saved servers",
            readOnlyHint = true,
            destructiveHint = false,
            idempotentHint = true,
            openWorldHint = false)
    List<McpConnectionProfileSummary> listConnectionProfiles() {
        return profileSource.listConnectionProfiles();
    }
}
