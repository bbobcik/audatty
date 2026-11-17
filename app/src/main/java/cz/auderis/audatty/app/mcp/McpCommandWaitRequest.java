package cz.auderis.audatty.app.mcp;

import cz.auderis.audatty.mcp.api.McpArgument;

/**
 * Carries mcp command wait request data across desktop application boundaries.
 */

record McpCommandWaitRequest(
        @McpArgument(description = "Active session identifier.", required = true)
        String sessionId,
        @McpArgument(description = "Operation ID returned by direct run or staged command status.", required = true)
        String operationId,
        @McpArgument(type = "integer", description = "Maximum wait time in milliseconds.", required = false)
        Integer timeoutMillis
) {
}
