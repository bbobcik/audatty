package cz.auderis.audatty.app.mcp;

import cz.auderis.audatty.mcp.api.McpArgument;

/**
 * Carries mcp control grant request data across desktop application boundaries.
 */

record McpControlGrantRequest(
        @McpArgument(description = "Active session identifier.")
        String sessionId,
        @McpArgument(description = "Legacy client label; ignored for authorization.", required = false)
        String clientId) {

    McpControlGrantRequest {
        sessionId = text(sessionId);
        clientId = text(clientId);
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }
}
