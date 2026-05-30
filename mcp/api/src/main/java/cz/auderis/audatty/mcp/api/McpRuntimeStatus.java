package cz.auderis.audatty.mcp.api;

/**
 * Carries mcp runtime status data across MCP API boundaries.
 */

public record McpRuntimeStatus(
        McpRuntimeState state,
        String bindAddress,
        int port,
        String message
) {

    public McpRuntimeStatus {
        if (state == null) {
            state = McpRuntimeState.STOPPED;
        }
        if (bindAddress == null) {
            bindAddress = "";
        }
        if (message == null) {
            message = "";
        }
    }
}
