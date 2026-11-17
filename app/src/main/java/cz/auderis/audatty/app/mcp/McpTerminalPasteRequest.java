package cz.auderis.audatty.app.mcp;

import cz.auderis.audatty.mcp.api.McpArgument;

/**
 * Carries mcp terminal paste request data across desktop application boundaries.
 */

record McpTerminalPasteRequest(
        @McpArgument(description = "Active session identifier.", required = true)
        String sessionId,
        @McpArgument(description = "Legacy client label; ignored for authorization.", required = false)
        String clientId,
        @McpArgument(description = "Text to send through the paste path.", required = true)
        String text
) {
}
