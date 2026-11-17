package cz.auderis.audatty.app.mcp;

import cz.auderis.audatty.mcp.api.McpArgument;

/**
 * Carries mcp session id request data across desktop application boundaries.
 */

record McpSessionIdRequest(
        @McpArgument(description = "Active session identifier.")
        String sessionId) {

    McpSessionIdRequest {
        sessionId = sessionId == null ? "" : sessionId;
    }
}
