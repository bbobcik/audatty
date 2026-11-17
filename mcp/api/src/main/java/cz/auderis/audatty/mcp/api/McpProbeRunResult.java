package cz.auderis.audatty.mcp.api;

import java.util.Map;

/**
 * Redacted MCP result for a probe run.
 *
 * <p>Raw stdout and stderr are intentionally excluded; callers receive bounded
 * byte counts and parsed fields only.</p>
 */
public record McpProbeRunResult(
        boolean accepted,
        String reasonCode,
        String operationId,
        String profileId,
        String probeId,
        String status,
        Long durationMillis,
        Integer exitCode,
        int stdoutBytes,
        int stderrBytes,
        Map<String, String> parsedFields,
        java.time.Instant observedAt,
        String observationQuality
) {
    public McpProbeRunResult(boolean accepted, String reasonCode, String operationId, String profileId, String probeId,
                             String status, Long durationMillis, Integer exitCode, int stdoutBytes, int stderrBytes,
                             Map<String, String> parsedFields) {
        this(accepted, reasonCode, operationId, profileId, probeId, status, durationMillis, exitCode,
                stdoutBytes, stderrBytes, parsedFields, null, null);
    }


    public McpProbeRunResult {
        reasonCode = reasonCode == null || reasonCode.isBlank() ? "UNKNOWN" : reasonCode;
        operationId = operationId == null ? "" : operationId;
        profileId = profileId == null ? "" : profileId;
        probeId = probeId == null ? "" : probeId;
        status = status == null ? "" : status;
        stdoutBytes = Math.max(0, stdoutBytes);
        stderrBytes = Math.max(0, stderrBytes);
        parsedFields = parsedFields == null ? Map.of() : Map.copyOf(parsedFields);
    }
}
