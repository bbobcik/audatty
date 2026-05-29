package cz.auderis.audatty.mcp.api;

import java.util.List;

/**
 * Passive terminal health and feature summary derived from the semantic session snapshot.
 */
public record McpTerminalHealth(
        String sessionId,
        Integer terminalColumns,
        Integer terminalRows,
        Boolean alternateScreen,
        boolean bracketedPaste,
        boolean focusReporting,
        String mouseMode,
        String parserPluginId,
        List<String> recentTerminalEventTypes
) {
    public McpTerminalHealth {
        recentTerminalEventTypes = recentTerminalEventTypes == null ? List.of() : List.copyOf(recentTerminalEventTypes);
    }
}
