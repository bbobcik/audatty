package cz.auderis.audatty.app.mcp;

import cz.auderis.audatty.mcp.api.McpArgument;

/**
 * Carries mcp probe result request data across desktop application boundaries.
 */

record McpProbeResultRequest(
        @McpArgument(description = "Probe operation identifier.", required = true)
        String operationId
) {
}
