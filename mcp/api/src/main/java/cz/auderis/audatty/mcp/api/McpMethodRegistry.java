package cz.auderis.audatty.mcp.api;

import java.util.List;
import java.util.Map;

/**
 * Defines the contract for mcp method registry integrations in MCP API code.
 */

public interface McpMethodRegistry {

    List<McpResourceDescriptor> listResources();

    Object readResource(String uri);

    List<McpToolDescriptor> listTools();

    Object callTool(String name, Map<String, Object> arguments);
}
