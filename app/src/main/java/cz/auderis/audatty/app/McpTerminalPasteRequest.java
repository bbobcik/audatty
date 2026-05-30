package cz.auderis.audatty.app;

import cz.auderis.audatty.mcp.api.McpArgument;

/**
 * Carries mcp terminal paste request data across desktop application boundaries.
 */

record McpTerminalPasteRequest(
        @McpArgument(description = "Active session identifier.", required = true)
        String sessionId,
        @McpArgument(description = "MCP client identity label.")
        String clientId,
        @McpArgument(description = "Text to send through the paste path.", required = true)
        String text
) {
}
