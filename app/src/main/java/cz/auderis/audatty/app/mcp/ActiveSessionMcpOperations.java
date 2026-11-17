package cz.auderis.audatty.app.mcp;

import com.google.inject.Inject;
import cz.auderis.audatty.mcp.api.McpActiveSessionSource;
import cz.auderis.audatty.mcp.api.McpActiveSessionSummary;
import cz.auderis.audatty.mcp.api.McpOperations;
import cz.auderis.audatty.mcp.api.McpResource;
import cz.auderis.audatty.mcp.api.McpTool;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

import java.util.List;

/**
 * Provides active session mcp operations behavior for desktop application code.
 */

@RequiredArgsConstructor(access = AccessLevel.PACKAGE, onConstructor_ = @Inject)
final class ActiveSessionMcpOperations implements McpOperations {

    static final String ACTIVE_SESSIONS_RESOURCE_URI = "audatty://sessions/active";
    static final String ACTIVE_SESSIONS_TOOL_NAME = "sessions.active.list";

    private final McpActiveSessionSource sessionSource;

    @McpResource(
            uri = ACTIVE_SESSIONS_RESOURCE_URI,
            name = "Active sessions",
            description = "Active terminal sessions whose saved profiles allow MCP access.")
    List<McpActiveSessionSummary> readActiveSessions() {
        return sessionSource.listActiveSessions();
    }

    @McpTool(
            name = ACTIVE_SESSIONS_TOOL_NAME,
            description = "List active terminal sessions whose saved profiles allow MCP access.",
            title = "List active sessions",
            readOnlyHint = true,
            destructiveHint = false,
            idempotentHint = true,
            openWorldHint = false)
    List<McpActiveSessionSummary> listActiveSessions() {
        return sessionSource.listActiveSessions();
    }
}
