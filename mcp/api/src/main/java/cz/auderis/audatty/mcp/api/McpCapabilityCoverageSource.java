package cz.auderis.audatty.mcp.api;

import java.util.List;

/**
 * Defines the contract for mcp capability coverage source integrations in MCP API code.
 */

public interface McpCapabilityCoverageSource {

    List<McpCapabilityCoverage> listCapabilities();
}
