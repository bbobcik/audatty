package cz.auderis.audatty.mcp.api;

import java.time.Instant;

/**
 * Redacted internal log entry exposed through MCP diagnostics.
 */
public record McpInternalLogEntry(
        Instant timestamp,
        String level,
        String message,
        boolean hasThrowable
) {
}
