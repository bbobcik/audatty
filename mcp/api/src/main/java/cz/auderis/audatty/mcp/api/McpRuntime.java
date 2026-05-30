package cz.auderis.audatty.mcp.api;

/**
 * Defines the contract for mcp runtime integrations in MCP API code.
 */

public interface McpRuntime {

    void start();

    void stop();

    McpRuntimeStatus status();
}
