package cz.auderis.audatty.app;

record McpTerminalTextRequest(String sessionId, String clientId, String text) {

    McpTerminalTextRequest {
        sessionId = text(sessionId);
        clientId = text(clientId);
        text = text(text);
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }
}
