package cz.auderis.audatty.app.probe;

import cz.auderis.audatty.mcp.api.McpProbeRunResult;
import cz.auderis.audatty.ssh.probe.SshProbeResult;
import cz.auderis.audatty.ssh.probe.StandardProbeCatalog;

import java.time.Instant;
import java.util.Set;

public final class ProbeObservationProjector {
    private ProbeObservationProjector() {}

    public static McpProbeRunResult stamp(McpProbeRunResult result, Instant observedAt) {
        return new McpProbeRunResult(result.accepted(), result.reasonCode(), result.operationId(), result.profileId(),
                result.probeId(), result.status(), result.durationMillis(), result.exitCode(),
                result.stdoutBytes(), result.stderrBytes(), result.parsedFields(), observedAt,
                observed(result) ? "OBSERVED" : "UNKNOWN");
    }

    public static boolean observed(McpProbeRunResult result) {
        return result.accepted() && StandardProbeCatalog.observed(result.probeId(), result.status(), result.exitCode(),
                result.stdoutBytes(), result.stderrBytes(), result.parsedFields());
    }

    public static boolean observed(SshProbeResult result) {
        return StandardProbeCatalog.observed(result.probeId(), result.status().name(),
                result.exitCode().isPresent() ? result.exitCode().getAsInt() : null,
                result.stdoutBytes(), result.stderrBytes(), result.parsedFields());
    }

    public static String comparisonReason(String first, String second, boolean observed, Set<String> fields, Set<String> other) {
        if (!first.equals(second)) return "DEFINITION_MISMATCH";
        if (!observed) return "OBSERVATION_UNKNOWN";
        return fields.equals(other) ? "COMPARED" : "FIELD_SET_MISMATCH";
    }
}
