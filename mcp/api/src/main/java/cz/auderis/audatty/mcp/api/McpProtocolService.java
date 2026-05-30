package cz.auderis.audatty.mcp.api;

import java.util.Map;

/**
 * Defines the contract for mcp protocol service integrations in MCP API code.
 */

public interface McpProtocolService {

    Object handle(Map<String, Object> request);
}
