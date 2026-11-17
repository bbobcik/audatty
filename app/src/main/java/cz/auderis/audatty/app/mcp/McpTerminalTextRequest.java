package cz.auderis.audatty.app.mcp;

import cz.auderis.audatty.mcp.api.McpArgument;

/**
 * Carries mcp terminal text request data across desktop application boundaries.
 */

record McpTerminalTextRequest(
        @McpArgument(description = "Active session identifier.")
        String sessionId,
        @McpArgument(description = "Legacy client label; ignored for authorization.", required = false)
        String clientId,
        @McpArgument(description = "Text to send to the terminal session.")
        String text) {

    McpTerminalTextRequest {
        sessionId = text(sessionId);
        clientId = text(clientId);
        text = text(text);
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }
}
