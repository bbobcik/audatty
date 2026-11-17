package cz.auderis.audatty.app.mcp;

import com.google.inject.Inject;
import cz.auderis.audatty.mcp.api.McpInternalLogEntry;
import cz.auderis.audatty.mcp.api.McpOperations;
import cz.auderis.audatty.mcp.api.McpPresentationStatus;
import cz.auderis.audatty.mcp.api.McpResource;
import cz.auderis.audatty.mcp.api.McpSessionDiagnostics;
import cz.auderis.audatty.mcp.api.McpSessionSemanticSnapshot;
import cz.auderis.audatty.mcp.api.McpTerminalHealth;
import cz.auderis.audatty.mcp.api.McpTool;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.util.List;

/**
 * Provides diagnostics mcp operations behavior for desktop application code.
 */

@Slf4j
@RequiredArgsConstructor(access = AccessLevel.PACKAGE, onConstructor_ = @Inject)
final class DiagnosticsMcpOperations implements McpOperations {

    static final String LOGS_RESOURCE_URI = "audatty://logs/internal";
    static final String PRESENTATION_STATUS_RESOURCE_URI = "audatty://presentation/status";

    private final AppMcpSessionRegistry sessionRegistry;
    private final PresentationStatusSource presentation;

    /**
     * Reads the read internal logs data from the current source.
     */
    @McpResource(
            uri = LOGS_RESOURCE_URI,
            name = "Internal diagnostics log",
            description = "Recent structured connection diagnostics for MCP-visible sessions.")
    List<McpInternalLogEntry> readInternalLogs() {
        return sessionRegistry.visibleDiagnostics();
    }

    @McpResource(
            uri = PRESENTATION_STATUS_RESOURCE_URI,
            name = "Presentation status",
            description = "Current presentation-mode status.")
    McpPresentationStatus readPresentationStatus() {
        boolean presenting = presentation.isPresenting();
        log.info("MCP presentation status resource requested presenting={}", presenting);
        return new McpPresentationStatus(presenting);
    }

    @McpTool(
            name = "sessions.semantic.get",
            description = "Read one session semantic snapshot.",
            title = "Read session semantic snapshot",
            readOnlyHint = true,
            destructiveHint = false,
            idempotentHint = true,
            openWorldHint = false)
    McpSessionSemanticSnapshot readSessionSemanticSnapshot(McpSessionIdRequest request) {
        log.info("MCP session semantic snapshot tool invoked sessionId={}", request.sessionId());
        return sessionRegistry.semanticSnapshot(request.sessionId());
    }

    @McpTool(
            name = "diagnostics.connection.read",
            description = "Read passive connection diagnostics for one session.",
            title = "Read connection diagnostics",
            readOnlyHint = true,
            destructiveHint = false,
            idempotentHint = true,
            openWorldHint = false)
    McpSessionDiagnostics readConnectionDiagnostics(McpSessionIdRequest request) {
        log.info("MCP connection diagnostics tool invoked sessionId={}", request.sessionId());
        return sessionRegistry.connectionDiagnostics(request.sessionId());
    }

    @McpTool(
            name = "diagnostics.terminal_health.read",
            description = "Read passive terminal health for one session.",
            title = "Read terminal health",
            readOnlyHint = true,
            destructiveHint = false,
            idempotentHint = true,
            openWorldHint = false)
    McpTerminalHealth readTerminalHealth(McpSessionIdRequest request) {
        log.info("MCP terminal health tool invoked sessionId={}", request.sessionId());
        return sessionRegistry.terminalHealth(request.sessionId());
    }
}
