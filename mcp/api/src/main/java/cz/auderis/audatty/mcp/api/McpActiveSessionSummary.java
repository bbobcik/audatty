package cz.auderis.audatty.mcp.api;

import java.time.Instant;

/**
 * Carries mcp active session summary data across MCP API boundaries.
 */

public record McpActiveSessionSummary(
        String sessionId,
        String savedServerId,
        String displayTitle,
        String connectionState,
        long connectionDurationMillis,
        Instant sessionStartTimestamp,
        boolean selected,
        boolean alternateScreen,
        boolean specialKeyMode,
        String remoteHost,
        int remotePort,
        String username,
        McpSessionSemanticSnapshot semanticSnapshot
) {
}
