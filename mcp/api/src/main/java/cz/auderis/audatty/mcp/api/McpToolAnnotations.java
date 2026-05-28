package cz.auderis.audatty.mcp.api;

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
