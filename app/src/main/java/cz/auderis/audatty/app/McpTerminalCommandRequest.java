package cz.auderis.audatty.app;

import cz.auderis.audatty.mcp.api.McpArgument;

/**
 * Carries mcp terminal command request data across desktop application boundaries.
 */

record McpTerminalCommandRequest(
        @McpArgument(description = "Active session identifier.")
        String sessionId,
        @McpArgument(description = "Legacy client label; ignored for authorization.", required = false)
        String clientId,
        @McpArgument(description = "Command text to submit. A trailing line break is added when missing.")
        String command) {

    McpTerminalCommandRequest {
        sessionId = text(sessionId);
        clientId = text(clientId);
        command = text(command);
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }
}
