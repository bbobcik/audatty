package cz.auderis.audatty.app;

import cz.auderis.audatty.mcp.api.McpArgument;

record McpSessionIdRequest(
        @McpArgument(description = "Active session identifier.")
        String sessionId) {

    McpSessionIdRequest {
        sessionId = sessionId == null ? "" : sessionId;
    }
}
