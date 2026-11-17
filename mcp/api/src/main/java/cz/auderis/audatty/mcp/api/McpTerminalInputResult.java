package cz.auderis.audatty.mcp.api;

/**
 * Result of an MCP terminal input operation.
 *
 * @param accepted       whether input was accepted for delivery to the terminal session
 * @param reasonCode     stable machine-readable outcome code
 * @param sessionId      target session identifier
 * @param characterCount number of submitted text characters or key names
 * @param byteCount      number of encoded bytes sent to the SSH session
 */
public record McpTerminalInputResult(
        boolean accepted,
        String reasonCode,
        String sessionId,
        int characterCount,
        int byteCount,
        String operationId,
        String message
) {
    public McpTerminalInputResult(boolean accepted, String reasonCode, String sessionId, int characterCount,
                                  int byteCount, String operationId) {
        this(accepted, reasonCode, sessionId, characterCount, byteCount, operationId, "");
    }

    public McpTerminalInputResult(boolean accepted, String reasonCode, String sessionId, int characterCount, int byteCount) {
        this(accepted, reasonCode, sessionId, characterCount, byteCount, "");
    }
}
