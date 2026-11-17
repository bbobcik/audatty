package cz.auderis.audatty.mcp.api;

public final class McpDevJob {
    private McpDevJob() {}
    public enum State { OPENING, READY, RUNNING, COMPLETED, BLOCKED, STOPPED, OUTCOME_UNKNOWN, UNAVAILABLE }
    public record OpenRequest(String sessionId, String relativeDirectory) {}
    public record Result(String instanceId, String operationId, State state, String reasonCode,
                         McpCommandEvidence.Ref evidence, Integer exitStatus, long stdoutBytes, long stderrBytes,
                         boolean stdoutTruncated, boolean stderrTruncated, boolean countsFinal) {
        public Result(String instanceId, String operationId, State state, String reasonCode,
                      McpCommandEvidence.Ref evidence) {
            this(instanceId, operationId, state, reasonCode, evidence, null, 0, 0, false, false, false);
        }

        public Result withEvidence(McpCommandEvidence.Ref reference) {
            return new Result(instanceId, operationId, state, reasonCode, reference, exitStatus,
                    stdoutBytes, stderrBytes, stdoutTruncated, stderrTruncated, countsFinal);
        }
    }
}
