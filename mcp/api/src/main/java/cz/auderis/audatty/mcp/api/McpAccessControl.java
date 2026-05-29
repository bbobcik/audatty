package cz.auderis.audatty.mcp.api;

/**
 * Administrative control surface for local MCP access state.
 */
public interface McpAccessControl {

    /**
     * Revokes application-run MCP access approvals so clients must authorize again.
     */
    void resetApprovals();
}
