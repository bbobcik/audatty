package cz.auderis.audatty.mcp.api;

import java.util.List;

public interface McpEndpointContribution {

    List<McpResourceDescriptor> resources();

    List<McpToolDescriptor> tools();

    Object readResource(String uri);

    Object callTool(String name);
}
