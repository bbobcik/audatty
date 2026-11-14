package cz.auderis.audatty.mcp.api;

/**
 * Defines the contract for mcp runtime integrations in MCP API code.
 */

public interface McpRuntime {

    void start();
    /** Starts token mode with a caller-owned value that the caller clears after return. */
    default void startWithToken(char[] token) {
        throw new UnsupportedOperationException("This MCP runtime does not support token mode.");
    }

    void stop();

    McpRuntimeStatus status();
}
