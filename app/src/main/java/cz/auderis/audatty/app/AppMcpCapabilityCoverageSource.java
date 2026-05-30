package cz.auderis.audatty.app;

import cz.auderis.audatty.mcp.api.McpCapabilityCoverage;
import cz.auderis.audatty.mcp.api.McpCapabilityCoverageSource;

import java.util.List;

/**
 * Provides app mcp capability coverage source behavior for desktop application code.
 */

final class AppMcpCapabilityCoverageSource implements McpCapabilityCoverageSource {

    /**
     * {@inheritDoc}
     */
    @Override
    public List<McpCapabilityCoverage> listCapabilities() {
        return List.of(
                covered("APP-STATUS", "Application status", "application", "application.status"),
                covered("SAVED-SERVERS", "MCP-enabled saved server summaries", "connection-manager", "connections.profiles.list"),
                covered("ACTIVE-SESSIONS", "MCP-enabled active session summaries", "session", "sessions.active.list"),
                covered("SESSION-SEMANTICS", "Redacted session semantic counters", "session", "sessions.semantic.get"),
                partial("CONNECTION-DIAGNOSTICS", "Connection step diagnostics", "diagnostics", "diagnostics.connection.read"),
                partial("TERMINAL-HEALTH", "Terminal parser and render health", "diagnostics", "diagnostics.terminal_health.read"),
                planned("SFTP-ACTIVITY", "SFTP transfer activity", "file-transfer", "read-only candidate"),
                covered("PRESENTATION-STATUS", "Presentation status", "presentation", "audatty://presentation/status"),
                covered("INTERNAL-LOGS", "Internal diagnostics log", "diagnostics", "audatty://logs/internal"),
                covered("SESSION-LIFECYCLE", "Open, close, reconnect, select, and wait for sessions", "control", "sessions.open, sessions.close, sessions.reconnect, sessions.select, sessions.wait_for_state"),
                covered("SESSION-CONTROL-GRANT", "Exclusive MCP session control grant", "control", "sessions.control_grant.request"),
                partialControl("TERMINAL-INPUT", "Send terminal input", "control", "terminal.text.send, terminal.keys.send, terminal.paste.send, terminal.command.run, terminal.command.wait"),
                deferred("SENSITIVE-INPUT", "Send sensitive input", "control", "requires credential and redaction policy approval"),
                partialControl("REMOTE-PROBES", "Run structured remote probes", "diagnostics", "probes.list, probes.run, probes.result.read"));
    }

    private static McpCapabilityCoverage covered(String code, String name, String category, String notes) {
        return new McpCapabilityCoverage(code, name, category, "COVERED", "READ_ONLY", notes);
    }

    private static McpCapabilityCoverage partial(String code, String name, String category, String notes) {
        return new McpCapabilityCoverage(code, name, category, "PARTIAL", "READ_ONLY", notes);
    }

    private static McpCapabilityCoverage planned(String code, String name, String category, String notes) {
        return new McpCapabilityCoverage(code, name, category, "PLANNED", "READ_ONLY", notes);
    }

    private static McpCapabilityCoverage partialControl(String code, String name, String category, String notes) {
        return new McpCapabilityCoverage(code, name, category, "PARTIAL", "CONTROL_PLANE", notes);
    }

    private static McpCapabilityCoverage deferred(String code, String name, String category, String notes) {
        return new McpCapabilityCoverage(code, name, category, "DEFERRED", "CONTROL_PLANE", notes);
    }
}
