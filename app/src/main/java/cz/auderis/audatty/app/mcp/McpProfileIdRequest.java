package cz.auderis.audatty.app.mcp;

import cz.auderis.audatty.mcp.api.McpArgument;

/**
 * Carries mcp profile id request data across desktop application boundaries.
 */

record McpProfileIdRequest(
        @McpArgument(description = "Saved profile identifier.", required = true)
        String profileId,
        @McpArgument(description = "Legacy client label; ignored for authorization.", required = false)
        String clientId
) {
}
