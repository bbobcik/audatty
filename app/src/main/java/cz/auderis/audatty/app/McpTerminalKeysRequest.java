package cz.auderis.audatty.app;

import java.util.List;

record McpTerminalKeysRequest(String sessionId, String clientId, List<String> keys) {

    McpTerminalKeysRequest {
        sessionId = text(sessionId);
        clientId = text(clientId);
        keys = keys == null ? List.of() : List.copyOf(keys);
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }
}
