package cz.auderis.audatty.mcp.api;

import java.util.List;

/**
 * Defines the contract for mcp connection profile source integrations in MCP API code.
 */

public interface McpConnectionProfileSource {

    List<McpConnectionProfileSummary> listConnectionProfiles();
}
