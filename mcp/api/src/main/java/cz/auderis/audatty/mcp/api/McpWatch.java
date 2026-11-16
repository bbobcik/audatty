package cz.auderis.audatty.mcp.api;

import java.time.Instant;
import java.util.List;

public final class McpWatch {
    private McpWatch() {}
    public enum Kind { COMPLETED, OPERATOR_ATTENTION, DISCONNECTED, CANCELLED }
    public record Event(long cursor, String operationId, Kind kind, Instant observedAt,
                        String source, String confidence, McpCommandEvidence.Ref evidence) {}
    public record Page(String watchId, List<Event> events, long nextCursor, boolean gap,
                       Event terminalEvent, String reasonCode) {}
}
