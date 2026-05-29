package cz.auderis.audatty.app;

record McpControlGrantRequest(String sessionId, String clientId) {

    McpControlGrantRequest {
        sessionId = text(sessionId);
        clientId = text(clientId);
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }
}
