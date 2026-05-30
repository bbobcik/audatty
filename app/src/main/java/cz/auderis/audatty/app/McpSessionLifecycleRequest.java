package cz.auderis.audatty.app;

import cz.auderis.audatty.mcp.api.McpArgument;

/**
 * Carries mcp session lifecycle request data across desktop application boundaries.
 */

record McpSessionLifecycleRequest(
        @McpArgument(description = "Active session identifier.", required = true)
        String sessionId,
        @McpArgument(description = "MCP client identity label.")
        String clientId
) {
}
