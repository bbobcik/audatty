package cz.auderis.audatty.mcp.api;

/**
 * Defines the contract for mcp application status source integrations in MCP API code.
 */

public interface McpApplicationStatusSource {

    McpApplicationStatus applicationStatus();
}
