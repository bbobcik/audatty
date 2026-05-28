package cz.auderis.audatty.mcp.api;

public record McpResourceDescriptor(
        String uri,
        String name,
        String description,
        String mimeType
) {
}
