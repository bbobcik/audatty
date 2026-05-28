package cz.auderis.audatty.mcp.api;

import java.util.Map;

public record McpToolDescriptor(
        String name,
        String description,
        Map<String, Object> inputSchema,
        McpToolAnnotations annotations
) {
}
