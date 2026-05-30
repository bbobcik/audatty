package cz.auderis.audatty.mcp.api;

/**
 * Bounded result for an MCP request that changes or waits on active session state.
 */
public record McpSessionOperationResult(
        boolean accepted,
        String reasonCode,
        String operationId,
        String sessionId,
        String profileId,
        String state
) {

    public McpSessionOperationResult {
        reasonCode = reasonCode == null || reasonCode.isBlank() ? "UNKNOWN" : reasonCode;
        operationId = operationId == null ? "" : operationId;
        sessionId = sessionId == null ? "" : sessionId;
        profileId = profileId == null ? "" : profileId;
        state = state == null ? "" : state;
    }
}
