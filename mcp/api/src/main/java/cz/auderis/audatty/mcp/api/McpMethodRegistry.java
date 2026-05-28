package cz.auderis.audatty.mcp.api;

import java.util.List;

public interface McpMethodRegistry {

    List<McpResourceDescriptor> listResources();

    Object readResource(String uri);

    List<McpToolDescriptor> listTools();

    Object callTool(String name);
}
