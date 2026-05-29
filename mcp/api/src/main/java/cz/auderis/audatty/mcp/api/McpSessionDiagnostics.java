package cz.auderis.audatty.mcp.api;

/**
 * Passive session diagnostic summary derived from the semantic session snapshot.
 */
public record McpSessionDiagnostics(
        String sessionId,
        String connectionState,
        String shellState,
        String currentDirectoryPath,
        int semanticDiscrepancyCount,
        int recentTerminalEventCount,
        int recentLocalActivityCount
) {
}
