package cz.auderis.audatty.mcp.api;

public record McpConnectionProfileSummary(
        String id,
        String name,
        String host,
        int port,
        String username,
        String authentication
) {
}
