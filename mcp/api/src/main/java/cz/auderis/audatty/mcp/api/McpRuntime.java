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

    enum PermanentTokenState { ABSENT, CONFIGURED, UNREADABLE }

    default PermanentTokenState permanentTokenState() { return PermanentTokenState.ABSENT; }

    /** Returns the new value once. The caller clears it after use. */
    default char[] generatePermanentToken() throws java.io.IOException {
        throw new java.io.IOException("Permanent token management is unavailable.");
    }

    default void revokePermanentToken() throws java.io.IOException {
        throw new java.io.IOException("Permanent token management is unavailable.");
    }

    void stop();

    McpRuntimeStatus status();
}
