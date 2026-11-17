package cz.auderis.audatty.app.mcp;

import cz.auderis.audatty.mcp.api.McpClientIdentity;
import cz.auderis.audatty.mcp.api.McpCommandEvidence;
import cz.auderis.audatty.mcp.api.McpStagedCommand;
import cz.auderis.audatty.mcp.api.McpWatch;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.BooleanSupplier;

/** Test-only access to exercise production stores across desktop acceptance boundaries. */
public final class McpFixtureAccess {
    private McpFixtureAccess() {}
    public static Watches watches(AppMcpSessionRegistry registry) { return new Watches(registry.watches()); }
    public static Evidence evidence(AppMcpSessionRegistry registry) { return new Evidence(registry.evidence()); }
    public static Evidence evidence(Clock clock) { return new Evidence(new McpCommandEvidenceService(clock)); }
    public static Staged staged(AppMcpSessionRegistry registry) { return new Staged(registry.stagedCommands()); }
    public static McpStagedCommand.Result stage(AppMcpSessionRegistry registry, McpStagedCommand.Request request, McpClientIdentity client) { return registry.stageCommand(request, client); }
    public static java.util.List<cz.auderis.audatty.mcp.api.McpInternalLogEntry> diagnostics(AppMcpSessionRegistry registry) { return registry.visibleDiagnostics(); }

    public record Watches(McpWatchService store) {
        public List<String> list(String session, McpClientIdentity client) { return store.list(session, client); }
        public String start(String session, String operation, McpClientIdentity client) { return store.start(session, operation, client); }
        public McpWatch.Page read(String id, long cursor, McpClientIdentity client) { return store.read(id, cursor, client); }
    }
    public record Evidence(McpCommandEvidenceService store) {
        public void register(McpCommandEvidence.Ref ref, McpClientIdentity client, BooleanSupplier permitted) { store.register(ref, client, permitted); }
        public Optional<McpCommandEvidence.Ref> approve(McpCommandEvidence.Ref ref, String text, McpClientIdentity client, Integer exit, boolean truncated) { return store.approve(ref, text, client, exit, truncated); }
        public Optional<McpCommandEvidence.Ref> approve(McpCommandEvidence.Ref ref, String text, McpClientIdentity client, Integer exit, boolean truncated, String source, String confidence, Instant observedAt) { return store.approve(ref, text, client, exit, truncated, source, confidence, observedAt); }
        public McpCommandEvidence.Result read(McpCommandEvidence.Ref ref, McpClientIdentity client) { return store.read(ref, client); }
        public List<McpCommandEvidence.Ref> list(String session, McpClientIdentity client) { return store.list(session, client); }
    }
    public record Staged(McpStagedCommandService store) {
        public McpStagedCommand.Result read(String id, McpClientIdentity client) { return store.read(id, client); }
        public McpStagedCommand.Result submit(String id, String command) { return store.submit(id, command); }
    }
}
