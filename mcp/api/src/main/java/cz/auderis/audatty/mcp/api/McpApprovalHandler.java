package cz.auderis.audatty.mcp.api;

/**
 * Defines the contract for mcp approval handler integrations in MCP API code.
 */

public interface McpApprovalHandler {

    boolean approve(String remoteAddress);
}
