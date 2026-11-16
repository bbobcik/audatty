package cz.auderis.audatty.mcp.api;

public final class McpStagedCommand {
    private McpStagedCommand() {}

    public enum Status { STAGED, QUEUED, SUBMITTED, DECLINED, STALE, UNAVAILABLE }

    public record Request(String sessionId, String command, McpCommandEvidence.Ref evidence) {}

    public record Result(String proposalId, String operationId, Status status, String reasonCode, String guidance) {}
}
