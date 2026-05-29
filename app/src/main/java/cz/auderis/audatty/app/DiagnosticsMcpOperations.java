package cz.auderis.audatty.app;

import com.google.inject.Inject;
import cz.auderis.audatty.app.logging.AudattyLogging;
import cz.auderis.audatty.app.logging.InternalLogRecord;
import cz.auderis.audatty.mcp.api.McpArgument;
import cz.auderis.audatty.mcp.api.McpInternalLogEntry;
import cz.auderis.audatty.mcp.api.McpOperations;
import cz.auderis.audatty.mcp.api.McpPresentationStatus;
import cz.auderis.audatty.mcp.api.McpResource;
import cz.auderis.audatty.mcp.api.McpSessionDiagnostics;
import cz.auderis.audatty.mcp.api.McpSessionSemanticSnapshot;
import cz.auderis.audatty.mcp.api.McpTerminalHealth;
import cz.auderis.audatty.mcp.api.McpTool;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.Map;

@Slf4j
final class DiagnosticsMcpOperations implements McpOperations {

    static final String LOGS_RESOURCE_URI = "audatty://logs/internal";
    static final String PRESENTATION_STATUS_RESOURCE_URI = "audatty://presentation/status";

    private static final int MAX_LOG_ENTRIES = 200;

    private final AppMcpSessionRegistry sessionRegistry;

    @Inject
    DiagnosticsMcpOperations(AppMcpSessionRegistry sessionRegistry) {
        this.sessionRegistry = sessionRegistry;
    }

    @McpResource(
            uri = LOGS_RESOURCE_URI,
            name = "Internal diagnostics log",
            description = "Recent redacted internal diagnostic log entries.")
    List<McpInternalLogEntry> readInternalLogs() {
        log.info("MCP internal log resource requested maxEntries={}", MAX_LOG_ENTRIES);
        List<InternalLogRecord> messages = AudattyLogging.internalLogBuffer().snapshot().chronologicalMessages();
        int fromIndex = Math.max(0, messages.size() - MAX_LOG_ENTRIES);
        return messages.subList(fromIndex, messages.size()).stream()
                .map(record -> new McpInternalLogEntry(
                        record.timestamp(),
                        record.level().name(),
                        record.message(),
                        !record.throwableText().isBlank()))
                .toList();
    }

    @McpResource(
            uri = PRESENTATION_STATUS_RESOURCE_URI,
            name = "Presentation status",
            description = "Current presentation-mode status.")
    McpPresentationStatus readPresentationStatus() {
        boolean presenting = PresentationWindow.isPresenting();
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
            openWorldHint = false,
            arguments = @McpArgument(name = "sessionId", description = "Active session identifier."))
    McpSessionSemanticSnapshot readSessionSemanticSnapshot(Map<String, Object> arguments) {
        String sessionId = textArgument(arguments, "sessionId");
        log.info("MCP session semantic snapshot tool invoked sessionId={}", sessionId);
        return sessionRegistry.semanticSnapshot(sessionId);
    }

    @McpTool(
            name = "diagnostics.connection.read",
            description = "Read passive connection diagnostics for one session.",
            title = "Read connection diagnostics",
            readOnlyHint = true,
            destructiveHint = false,
            idempotentHint = true,
            openWorldHint = false,
            arguments = @McpArgument(name = "sessionId", description = "Active session identifier."))
    McpSessionDiagnostics readConnectionDiagnostics(Map<String, Object> arguments) {
        String sessionId = textArgument(arguments, "sessionId");
        log.info("MCP connection diagnostics tool invoked sessionId={}", sessionId);
        return sessionRegistry.connectionDiagnostics(sessionId);
    }

    @McpTool(
            name = "diagnostics.terminal_health.read",
            description = "Read passive terminal health for one session.",
            title = "Read terminal health",
            readOnlyHint = true,
            destructiveHint = false,
            idempotentHint = true,
            openWorldHint = false,
            arguments = @McpArgument(name = "sessionId", description = "Active session identifier."))
    McpTerminalHealth readTerminalHealth(Map<String, Object> arguments) {
        String sessionId = textArgument(arguments, "sessionId");
        log.info("MCP terminal health tool invoked sessionId={}", sessionId);
        return sessionRegistry.terminalHealth(sessionId);
    }

    private String textArgument(Map<String, Object> arguments, String name) {
        Object value = arguments == null ? null : arguments.get(name);
        return value == null ? "" : String.valueOf(value);
    }
}
