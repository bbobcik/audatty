package cz.auderis.audatty.mcp.api;

/** A bounded excerpt disclosed by a local operator to one MCP principal. */
public final class McpCommandEvidence {
    private McpCommandEvidence() {}

    public enum Status { AVAILABLE, PENDING_REVIEW, RANGE_UNAVAILABLE, UNAVAILABLE }

    public record Ref(
            @McpArgument(description = "Active session identifier.", required = true) String sessionId,
            @McpArgument(description = "Command operation identifier.", required = true) String operationId,
            @McpArgument(description = "Shared evidence identifier, when known.") String evidenceId) {}

    public record Result(Status status, Ref ref, String text, Integer exitStatus,
                         String source, String confidence, boolean truncated, java.time.Instant observedAt,
                         String reasonCode) {
        public Result(Status status, Ref ref, String text, Integer exitStatus,
                      String source, String confidence, boolean truncated) {
            this(status, ref, text, exitStatus, source, confidence, truncated, null, status.name());
        }
    }
}
