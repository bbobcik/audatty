package cz.auderis.audatty.ssh.probe;

import java.time.Duration;
import java.util.Map;
import java.util.OptionalInt;

/**
 * Redaction-aware result summary for a no-PTY SSH probe.
 *
 * <p>Raw stdout and stderr are measured but not retained in this carrier.</p>
 */
public record SshProbeResult(
        String probeId,
        SshProbeStatus status,
        Duration duration,
        OptionalInt exitCode,
        int stdoutBytes,
        int stderrBytes,
        boolean rawOutputAvailable,
        Map<String, String> parsedFields
) {

    public SshProbeResult {
        if (probeId == null || probeId.isBlank()) {
            throw new IllegalArgumentException("Probe result ID must be specified");
        }
        status = status == null ? SshProbeStatus.NOT_RUN : status;
        duration = duration == null ? Duration.ZERO : duration;
        if (duration.isNegative()) {
            throw new IllegalArgumentException("Probe duration must not be negative");
        }
        exitCode = exitCode == null ? OptionalInt.empty() : exitCode;
        stdoutBytes = Math.max(0, stdoutBytes);
        stderrBytes = Math.max(0, stderrBytes);
        parsedFields = parsedFields == null ? Map.of() : Map.copyOf(parsedFields);
    }

    public static SshProbeResult completed(
            SshProbeDefinition definition,
            int exitCode,
            Duration duration,
            int stdoutBytes,
            int stderrBytes,
            Map<String, String> parsedFields
    ) {
        SshProbeStatus status = exitCode == 0 ? SshProbeStatus.SUCCEEDED : SshProbeStatus.FAILED;
        return new SshProbeResult(
                definition.id(),
                status,
                duration,
                OptionalInt.of(exitCode),
                stdoutBytes,
                stderrBytes,
                true,
                parsedFields);
    }

    /**
     * Handles the timed out operation.
     */
    public static SshProbeResult timedOut(SshProbeDefinition definition, Duration duration) {
        return new SshProbeResult(
                definition.id(),
                SshProbeStatus.TIMED_OUT,
                duration,
                OptionalInt.empty(),
                0,
                0,
                false,
                Map.of());
    }

}
