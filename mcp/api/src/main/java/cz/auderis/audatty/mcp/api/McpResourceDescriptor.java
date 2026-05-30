package cz.auderis.audatty.mcp.api;

/**
 * Carries mcp resource descriptor data across MCP API boundaries.
 */

public record McpResourceDescriptor(
        String uri,
        String name,
        String description,
        String mimeType
) {
}
