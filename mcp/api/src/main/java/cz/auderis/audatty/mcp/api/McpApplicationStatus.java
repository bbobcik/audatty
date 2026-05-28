package cz.auderis.audatty.mcp.api;

public record McpApplicationStatus(
        String appName,
        String appVersion,
        McpRuntimeState mcpState
) {
}
