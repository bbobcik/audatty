package cz.auderis.audatty.mcp.api;

public final class McpDevJob {
    private McpDevJob() {}
    public enum State { OPENING, READY, RUNNING, COMPLETED, BLOCKED, STOPPED, OUTCOME_UNKNOWN, UNAVAILABLE }
    public record OpenRequest(String sessionId, String relativeDirectory) {}
    public record Result(String instanceId, String operationId, State state, String reasonCode,
                         McpCommandEvidence.Ref evidence) {}
}
