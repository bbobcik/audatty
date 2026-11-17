package cz.auderis.audatty.app.mcp;

import cz.auderis.audatty.mcp.api.McpArgument;

/**
 * Carries mcp session wait request data across desktop application boundaries.
 */

record McpSessionWaitRequest(
        @McpArgument(description = "Active session identifier.", required = true)
        String sessionId,
        @McpArgument(description = "Desired connection state.", required = true)
        String state,
        @McpArgument(description = "Maximum wait time in milliseconds.")
        Integer timeoutMillis
) {
}
