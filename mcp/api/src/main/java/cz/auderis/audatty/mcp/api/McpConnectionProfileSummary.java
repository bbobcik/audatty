package cz.auderis.audatty.mcp.api;

/**
 * Redacted saved-profile summary exposed through MCP.
 *
 * <p>Credentials and private key paths are intentionally excluded.</p>
 */
public record McpConnectionProfileSummary(
        String id,
        String name,
        String host,
        int port,
        String username,
        String authentication,
        String mcpAccessPreset
) {

    public McpConnectionProfileSummary(
            String id,
            String name,
            String host,
            int port,
            String username,
            String authentication
    ) {
        this(id, name, host, port, username, authentication, "");
    }
}
