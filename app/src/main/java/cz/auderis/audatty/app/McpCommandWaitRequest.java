package cz.auderis.audatty.app;

import cz.auderis.audatty.mcp.api.McpArgument;

/**
 * Carries mcp command wait request data across desktop application boundaries.
 */

record McpCommandWaitRequest(
        @McpArgument(description = "Active session identifier.", required = true)
        String sessionId,
        @McpArgument(description = "Maximum wait time in milliseconds.")
        Integer timeoutMillis
) {
}
