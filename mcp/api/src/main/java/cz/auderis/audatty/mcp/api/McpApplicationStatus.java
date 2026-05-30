package cz.auderis.audatty.mcp.api;

/**
 * Carries mcp application status data across MCP API boundaries.
 */

public record McpApplicationStatus(
        String appName,
        String appVersion,
        McpRuntimeState mcpState
) {
}
