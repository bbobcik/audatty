package cz.auderis.audatty.app.mcp;

import cz.auderis.audatty.mcp.api.McpArgument;

record McpCommandCancelRequest(
        @McpArgument(description = "Session that issued the command.", required = true) String sessionId,
        @McpArgument(description = "Operation whose active waits should be released.", required = false) String operationId
) {}
