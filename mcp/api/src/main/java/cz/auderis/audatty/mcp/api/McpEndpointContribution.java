package cz.auderis.audatty.mcp.api;

import java.util.List;
import java.util.Map;

/**
 * Defines the contract for mcp endpoint contribution integrations in MCP API code.
 */

public interface McpEndpointContribution {

    List<McpResourceDescriptor> resources();

    List<McpToolDescriptor> tools();

    Object readResource(String uri);

    Object callTool(String name, Map<String, Object> arguments);
}
