package cz.auderis.audatty.app;

record McpSessionIdRequest(String sessionId) {

    McpSessionIdRequest {
        sessionId = sessionId == null ? "" : sessionId;
    }
}
