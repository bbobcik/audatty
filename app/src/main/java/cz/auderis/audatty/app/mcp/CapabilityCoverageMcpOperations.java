package cz.auderis.audatty.app.mcp;

import com.google.inject.Inject;
import cz.auderis.audatty.mcp.api.McpCapabilityCoverage;
import cz.auderis.audatty.mcp.api.McpCapabilityCoverageSource;
import cz.auderis.audatty.mcp.api.McpOperations;
import cz.auderis.audatty.mcp.api.McpResource;
import cz.auderis.audatty.mcp.api.McpTool;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

import java.util.List;

/**
 * Provides capability coverage mcp operations behavior for desktop application code.
 */

@RequiredArgsConstructor(access = AccessLevel.PACKAGE, onConstructor_ = @Inject)
final class CapabilityCoverageMcpOperations implements McpOperations {

    static final String CAPABILITIES_RESOURCE_URI = "audatty://capabilities/mcp-coverage";
    static final String CAPABILITIES_TOOL_NAME = "capabilities.mcp_coverage.list";

    private final McpCapabilityCoverageSource coverageSource;

    @McpResource(
            uri = CAPABILITIES_RESOURCE_URI,
            name = "MCP capability coverage",
            description = "Audatty capability inventory and current MCP exposure status.")
    List<McpCapabilityCoverage> readCapabilityCoverage() {
        return coverageSource.listCapabilities();
    }

    @McpTool(
            name = CAPABILITIES_TOOL_NAME,
            description = "List Audatty capability inventory and current MCP exposure status.",
            title = "List MCP capability coverage",
            readOnlyHint = true,
            destructiveHint = false,
            idempotentHint = true,
            openWorldHint = false)
    List<McpCapabilityCoverage> listCapabilityCoverage() {
        return coverageSource.listCapabilities();
    }
}
