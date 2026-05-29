package cz.auderis.audatty.mcp.api;

/**
 * Current presentation-mode state exposed to MCP clients.
 */
public record McpPresentationStatus(
        boolean presenting
) {
}
