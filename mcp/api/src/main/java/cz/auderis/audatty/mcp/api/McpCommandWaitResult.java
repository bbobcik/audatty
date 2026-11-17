package cz.auderis.audatty.mcp.api;

import java.time.Instant;

/**
 * Best-effort command completion observation for interactive terminal commands.
 */
public record McpCommandWaitResult(
        boolean completed,
        String reasonCode,
        String sessionId,
        String confidence,
        Integer exitStatus,
        Instant observedAt,
        String operationId,
        String executionState,
        String waitDisposition
) {

    public McpCommandWaitResult {
        reasonCode = reasonCode == null || reasonCode.isBlank() ? "UNKNOWN" : reasonCode;
        sessionId = sessionId == null ? "" : sessionId;
        confidence = confidence == null || confidence.isBlank() ? "LOW" : confidence;
    }
}
