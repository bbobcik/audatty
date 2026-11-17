package cz.auderis.audatty.app;

import cz.auderis.audatty.mcp.api.McpProbeRunResult;
import cz.auderis.audatty.ssh.probe.SshProbeResult;
import cz.auderis.audatty.ssh.probe.StandardProbeCatalog;

import java.time.Instant;
import java.util.Set;

final class ProbeObservationProjector {
    private ProbeObservationProjector() {}

    static McpProbeRunResult stamp(McpProbeRunResult result, Instant observedAt) {
        return new McpProbeRunResult(result.accepted(), result.reasonCode(), result.operationId(), result.profileId(),
                result.probeId(), result.status(), result.durationMillis(), result.exitCode(),
                result.stdoutBytes(), result.stderrBytes(), result.parsedFields(), observedAt,
                observed(result) ? "OBSERVED" : "UNKNOWN");
    }

    static boolean observed(McpProbeRunResult result) {
        return result.accepted() && StandardProbeCatalog.observed(result.probeId(), result.status(), result.exitCode(),
                result.stdoutBytes(), result.stderrBytes(), result.parsedFields());
    }

    static boolean observed(SshProbeResult result) {
        return StandardProbeCatalog.observed(result.probeId(), result.status().name(),
                result.exitCode().isPresent() ? result.exitCode().getAsInt() : null,
                result.stdoutBytes(), result.stderrBytes(), result.parsedFields());
    }

    static String comparisonReason(String first, String second, boolean observed, Set<String> fields, Set<String> other) {
        if (!first.equals(second)) return "DEFINITION_MISMATCH";
        if (!observed) return "OBSERVATION_UNKNOWN";
        return fields.equals(other) ? "COMPARED" : "FIELD_SET_MISMATCH";
    }
}
