package cz.auderis.audatty.mcp.api;

import java.util.Map;

/**
 * Carries mcp tool descriptor data across MCP API boundaries.
 */

public record McpToolDescriptor(
        String name,
        String description,
        Map<String, Object> inputSchema,
        McpToolAnnotations annotations
) {
}
