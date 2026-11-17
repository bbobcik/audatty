package cz.auderis.audatty.app.mcp;

import cz.auderis.audatty.mcp.api.McpArgument;

import java.util.List;

/**
 * Carries mcp terminal keys request data across desktop application boundaries.
 */

record McpTerminalKeysRequest(
        @McpArgument(description = "Active session identifier.")
        String sessionId,
        @McpArgument(description = "Legacy client label; ignored for authorization.", required = false)
        String clientId,
        @McpArgument(type = "array", description = "Normalized key names such as ENTER, Ctrl+B, or LEFT.")
        List<String> keys) {

    McpTerminalKeysRequest {
        sessionId = text(sessionId);
        clientId = text(clientId);
        keys = keys == null ? List.of() : List.copyOf(keys);
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }
}
