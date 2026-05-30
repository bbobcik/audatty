package cz.auderis.audatty.mcp.api;

import java.util.List;

/**
 * Redacted MCP description of a probe that can run through a no-PTY SSH exec channel.
 */
public record McpProbeDefinitionSummary(
        String id,
        String name,
        String description,
        long timeoutMillis,
        String riskLevel,
        String parserId,
        List<String> requiredCommands
) {

    public McpProbeDefinitionSummary {
        id = id == null ? "" : id;
        name = name == null ? "" : name;
        description = description == null ? "" : description;
        timeoutMillis = Math.max(0, timeoutMillis);
        riskLevel = riskLevel == null ? "" : riskLevel;
        parserId = parserId == null ? "" : parserId;
        requiredCommands = requiredCommands == null ? List.of() : List.copyOf(requiredCommands);
    }
}
