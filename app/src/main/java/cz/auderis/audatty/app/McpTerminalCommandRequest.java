package cz.auderis.audatty.app;

record McpTerminalCommandRequest(String sessionId, String clientId, String command) {

    McpTerminalCommandRequest {
        sessionId = text(sessionId);
        clientId = text(clientId);
        command = text(command);
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }
}
