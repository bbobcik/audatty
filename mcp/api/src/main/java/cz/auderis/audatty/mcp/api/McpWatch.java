package cz.auderis.audatty.mcp.api;

import java.time.Instant;
import java.util.List;

public final class McpWatch {
    private McpWatch() {}
    public enum Kind { COMPLETED, OPERATOR_ATTENTION, DISCONNECTED, CANCELLED }
    public record Event(long cursor, String operationId, Kind kind, Instant observedAt,
                        String source, String confidence, McpCommandEvidence.Ref evidence,
                        String evidenceStatus) {
        public Event(long cursor, String operationId, Kind kind, Instant observedAt,
                     String source, String confidence, McpCommandEvidence.Ref evidence) {
            this(cursor, operationId, kind, observedAt, source, confidence, evidence,
                    evidence == null ? "UNAVAILABLE" : "REVIEW_REQUIRED");
        }
    }
    public record Page(String watchId, List<Event> events, long nextCursor, boolean gap,
                       Event terminalEvent, String reasonCode) {}
}
