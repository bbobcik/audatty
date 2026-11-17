package cz.auderis.audatty.app.mcp;

import cz.auderis.audatty.mcp.api.McpArgument;

/**
 * Carries mcp terminal command request data across desktop application boundaries.
 */

record McpTerminalCommandRequest(
        @McpArgument(description = "Active session identifier.")
        String sessionId,
        @McpArgument(description = "Legacy client label; ignored for authorization.", required = false)
        String clientId,
        @McpArgument(description = "One printable UTF-8 line of at most 4 KiB, without a trailing line break.")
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
