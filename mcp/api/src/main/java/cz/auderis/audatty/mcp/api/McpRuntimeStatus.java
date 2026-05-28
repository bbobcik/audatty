package cz.auderis.audatty.mcp.api;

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
