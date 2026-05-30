package cz.auderis.audatty.app;

import cz.auderis.audatty.mcp.api.McpArgument;

/**
 * Carries mcp profile id request data across desktop application boundaries.
 */

record McpProfileIdRequest(
        @McpArgument(description = "Saved profile identifier.", required = true)
        String profileId,
        @McpArgument(description = "MCP client identity label.")
        String clientId
) {
}
