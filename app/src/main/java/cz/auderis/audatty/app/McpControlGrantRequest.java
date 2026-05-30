package cz.auderis.audatty.app;

import cz.auderis.audatty.mcp.api.McpArgument;

/**
 * Carries mcp control grant request data across desktop application boundaries.
 */

record McpControlGrantRequest(
        @McpArgument(description = "Active session identifier.")
        String sessionId,
        @McpArgument(description = "Stable MCP client label.", required = false)
        String clientId) {

    McpControlGrantRequest {
        sessionId = text(sessionId);
        clientId = text(clientId);
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }
}
