package cz.auderis.audatty.mcp.api;

/**
 * Carries mcp capability coverage data across MCP API boundaries.
 */

public record McpCapabilityCoverage(
        String code,
        String name,
        String category,
        String mcpCoverage,
        String exposure,
        String notes
) {

    public McpCapabilityCoverage {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("MCP capability code must be specified");
        }
        name = name == null ? "" : name;
        category = category == null ? "" : category;
        mcpCoverage = mcpCoverage == null ? "NONE" : mcpCoverage;
        exposure = exposure == null ? "READ_ONLY" : exposure;
        notes = notes == null ? "" : notes;
    }
}
