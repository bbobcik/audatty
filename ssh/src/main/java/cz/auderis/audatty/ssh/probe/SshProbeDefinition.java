package cz.auderis.audatty.ssh.probe;

import java.time.Duration;
import java.util.List;

/**
 * Definition of a bounded no-PTY SSH diagnostic probe.
 *
 * <p>Probe commands are explicit operational actions and are not injected into
 * the user's interactive shell.</p>
 */
public record SshProbeDefinition(
        String id,
        String name,
        String description,
        String command,
        Duration timeout,
        SshProbeRiskLevel riskLevel,
        String parserId,
        List<String> requiredCommands
) {

    private static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(5);

    public SshProbeDefinition {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("Probe ID must be specified");
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Probe name must be specified");
        }
        description = description == null ? "" : description;
        if (command == null || command.isBlank()) {
            throw new IllegalArgumentException("Probe command must be specified");
        }
        timeout = timeout == null ? DEFAULT_TIMEOUT : timeout;
        if (timeout.isZero() || timeout.isNegative()) {
            throw new IllegalArgumentException("Probe timeout must be positive");
        }
        riskLevel = riskLevel == null ? SshProbeRiskLevel.READ_ONLY : riskLevel;
        parserId = parserId == null || parserId.isBlank() ? "raw-summary" : parserId;
        requiredCommands = requiredCommands == null ? List.of() : List.copyOf(requiredCommands);
    }

    public static SshProbeDefinition readOnly(
            String id,
            String name,
            String description,
            String command,
            List<String> requiredCommands
    ) {
        return new SshProbeDefinition(
                id,
                name,
                description,
                command,
                DEFAULT_TIMEOUT,
                SshProbeRiskLevel.READ_ONLY,
                "raw-summary",
                requiredCommands);
    }

}
