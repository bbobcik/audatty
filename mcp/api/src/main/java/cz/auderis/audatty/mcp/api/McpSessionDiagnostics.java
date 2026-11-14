package cz.auderis.audatty.mcp.api;

import java.time.Instant;
import java.util.List;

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
        int recentLocalActivityCount,
        List<RouteStep> recentRouteSteps
) {
    /** Historical transport observations with peer-provided strings omitted. */
    public record RouteStep(String stage, int hop, String status, Instant observedAt) {}
}
