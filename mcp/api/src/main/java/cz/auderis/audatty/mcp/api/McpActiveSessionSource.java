package cz.auderis.audatty.mcp.api;

import java.util.List;

/**
 * Defines the contract for mcp active session source integrations in MCP API code.
 */

public interface McpActiveSessionSource {

    List<McpActiveSessionSummary> listActiveSessions();
}
