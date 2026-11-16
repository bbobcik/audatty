package cz.auderis.audatty.mcp.api;

/**
 * Defines the contract for mcp approval handler integrations in MCP API code.
 */

public interface McpApprovalHandler {

    enum Decision { DENY, ALLOW_ONCE, ALLOW_FOR_LISTENER_RUN }

    Decision approve(String clientDescription);
}
