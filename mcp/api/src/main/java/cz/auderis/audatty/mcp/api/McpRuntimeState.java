package cz.auderis.audatty.mcp.api;

/**
 * Enumerates mcp runtime state values used by MCP API behavior.
 */

public enum McpRuntimeState {
    DISABLED,
    STARTING,
    RUNNING,
    FAILED,
    STOPPED
}
