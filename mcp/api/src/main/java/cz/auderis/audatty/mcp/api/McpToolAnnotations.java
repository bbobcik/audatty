package cz.auderis.audatty.mcp.api;

/**
 * Carries mcp tool annotations data across MCP API boundaries.
 */

public record McpToolAnnotations(
        String title,
        boolean readOnlyHint,
        boolean destructiveHint,
        boolean idempotentHint,
        boolean openWorldHint
) {

    public McpToolAnnotations {
        if (title == null) {
            title = "";
        }
    }
}
