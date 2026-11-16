package cz.auderis.audatty.mcp.api;

import java.util.List;

public final class McpIncidentHandoff {
    private McpIncidentHandoff() {}
    public record Request(String sessionId, List<McpCommandEvidence.Ref> commandRefs,
                          List<String> probeOperationIds, String note) {}
    public record Receipt(String handoffId, String status, String reasonCode, String guidance) {}
}
