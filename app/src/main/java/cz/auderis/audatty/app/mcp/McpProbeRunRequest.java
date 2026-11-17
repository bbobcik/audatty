package cz.auderis.audatty.app.mcp;

import cz.auderis.audatty.mcp.api.McpArgument;

/**
 * Carries mcp probe run request data across desktop application boundaries.
 */

record McpProbeRunRequest(
        @McpArgument(description = "Saved profile identifier.", required = true)
        String profileId,
        @McpArgument(description = "Probe identifier.", required = true)
        String probeId,
        @McpArgument(description = "Legacy client label; ignored for authorization.", required = false)
        String clientId
) {
}
