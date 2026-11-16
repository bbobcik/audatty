package cz.auderis.audatty.app;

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
        if (!comparable(left) || !comparable(right) || !left.probeId().equals(right.probeId())
                || !left.parsedFields().keySet().equals(right.parsedFields().keySet())) {
            return new Result("INCOMPARABLE", first, second, List.of());
        }
        var changes = left.parsedFields().keySet().stream().sorted()
                .filter(key -> !Objects.equals(left.parsedFields().get(key), right.parsedFields().get(key)))
                .map(key -> new FieldDiff(key, left.parsedFields().get(key), right.parsedFields().get(key))).toList();
        return new Result("COMPARED", first, second, changes);
    }

    static Observation observation(McpProbeRunResult result, Instant observedAt) {
        return new Observation(result.profileId(), result.operationId(), observedAt, "SSH_NO_PTY_PROBE",
                result.status(), result.reasonCode());
    }

    private static boolean comparable(McpProbeRunResult result) {
        return result.accepted() && "SUCCEEDED".equals(result.status()) && !result.parsedFields().isEmpty();
    }
}
