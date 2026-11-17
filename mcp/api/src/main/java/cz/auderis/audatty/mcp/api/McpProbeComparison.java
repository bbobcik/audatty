package cz.auderis.audatty.mcp.api;

import java.time.Instant;
import java.util.List;

public final class McpProbeComparison {
    private McpProbeComparison() {}
    public record Request(
            @McpArgument(description = "First explicitly selected profile.", required = true) String leftProfileId,
            @McpArgument(description = "Second explicitly selected profile.", required = true) String rightProfileId,
            @McpArgument(description = "Fixed catalog probe.", required = true) String probeId) {}
    public record Observation(String profileId, String operationId, Instant observedAt,
                              String source, String status, String reasonCode, String probeId, Integer exitCode,
                              String observationQuality, java.util.Map<String, String> observedFields) {
        public Observation(String profileId, String operationId, Instant observedAt, String source,
                           String status, String reasonCode) {
            this(profileId, operationId, observedAt, source, status, reasonCode, "", null, "UNKNOWN", java.util.Map.of());
        }
    }
    public record FieldDiff(String key, String leftValue, String rightValue) {}
    public record Result(String status, Observation left, Observation right, List<FieldDiff> fields, String reasonCode) {
        public Result(String status, Observation left, Observation right, List<FieldDiff> fields) {
            this(status, left, right, fields, status);
        }
    }
}
