package cz.auderis.audatty.app.mcp;

import cz.auderis.audatty.app.probe.ProbeObservationProjector;
import cz.auderis.audatty.mcp.api.McpProbeComparison.FieldDiff;
import cz.auderis.audatty.mcp.api.McpProbeComparison.Observation;
import cz.auderis.audatty.mcp.api.McpProbeComparison.Result;
import cz.auderis.audatty.mcp.api.McpProbeRunResult;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

final class McpProbeCompareService {
    private McpProbeCompareService() {}

    static Result compare(McpProbeRunResult left, Instant leftAt, McpProbeRunResult right, Instant rightAt) {
        var first = observation(left, leftAt);
        var second = observation(right, rightAt);
        String reason = ProbeObservationProjector.comparisonReason(left.probeId(), right.probeId(),
                "OBSERVED".equals(first.observationQuality()) && "OBSERVED".equals(second.observationQuality()),
                left.parsedFields().keySet(), right.parsedFields().keySet());
        if (!"COMPARED".equals(reason)) return new Result("INCOMPARABLE", first, second, List.of(), reason);
        var changes = left.parsedFields().keySet().stream().sorted()
                .filter(key -> !Objects.equals(left.parsedFields().get(key), right.parsedFields().get(key)))
                .map(key -> new FieldDiff(key, left.parsedFields().get(key), right.parsedFields().get(key))).toList();
        return new Result("COMPARED", first, second, changes);
    }

    static Observation observation(McpProbeRunResult result, Instant observedAt) {
        var observation = result.observationQuality() == null ? ProbeObservationProjector.stamp(result, observedAt) : result;
        return new Observation(result.profileId(), result.operationId(), observation.observedAt(), "SSH_NO_PTY_PROBE",
                result.status(), result.reasonCode(), result.probeId(), result.exitCode(), observation.observationQuality(),
                "OBSERVED".equals(observation.observationQuality()) ? result.parsedFields() : java.util.Map.of());
    }
}
