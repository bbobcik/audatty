package cz.auderis.audatty.app;

import com.google.inject.Inject;
import cz.auderis.audatty.mcp.api.McpOperations;
import cz.auderis.audatty.mcp.api.McpProbeDefinitionSummary;
import cz.auderis.audatty.mcp.api.McpProbeRunResult;
import cz.auderis.audatty.mcp.api.McpTool;
import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.settings.ApplicationSettingsStore;
import cz.auderis.audatty.settings.ConnectionGroup;
import cz.auderis.audatty.settings.SavedServerAuthentication;
import cz.auderis.audatty.settings.SavedServerProfile;
import cz.auderis.audatty.ssh.SshAuthentication;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import cz.auderis.audatty.ssh.SshKeepalivePolicy;
import cz.auderis.audatty.ssh.probe.SshProbeDefinition;
import cz.auderis.audatty.ssh.probe.SshProbeExecutor;
import cz.auderis.audatty.ssh.probe.SshProbeResult;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Provides probe mcp operations behavior for desktop application code.
 */

@Slf4j
final class ProbeMcpOperations implements McpOperations {

    private static final List<SshProbeDefinition> PROBES = List.of(
            SshProbeDefinition.readOnly("whoami", "Current user", "Read the remote username.", "whoami", List.of("whoami")),
            SshProbeDefinition.readOnly("pwd", "Current directory", "Read the no-PTY default working directory.", "pwd", List.of("pwd")),
            SshProbeDefinition.readOnly("uname", "Kernel summary", "Read a short operating-system summary.", "uname -a", List.of("uname")));

    private final ApplicationSettingsStore settingsStore;
    private final SshProbeExecutor probeExecutor;
    private static final int MAX_RETAINED_RESULTS = 128;
    private static final long MAX_RETAINED_BYTES = 256 * 1024L;
    private static final Duration RETENTION = Duration.ofMinutes(15);

    private record RetainedProbe(McpProbeRunResult result, Instant expiresAt, long bytes) {}

    private final LinkedHashMap<String, RetainedProbe> results = new LinkedHashMap<>();
    private final Clock clock;
    private long retainedBytes;

    @Inject
    ProbeMcpOperations(ApplicationSettingsStore settingsStore, SshProbeExecutor probeExecutor) {
        this(settingsStore, probeExecutor, Clock.systemUTC());
    }

    ProbeMcpOperations(ApplicationSettingsStore settingsStore, SshProbeExecutor probeExecutor, Clock clock) {
        this.settingsStore = settingsStore;
        this.probeExecutor = probeExecutor;
        this.clock = clock;
    }

    /**
     * Coordinates the list probes helper behavior for the surrounding workflow.
     */
    @McpTool(
            name = "probes.list",
            description = "List built-in read-only SSH probes.",
            title = "List probes",
            readOnlyHint = true,
            destructiveHint = false,
            idempotentHint = true,
            openWorldHint = false)
    List<McpProbeDefinitionSummary> listProbes() {
        log.info("MCP probes list tool invoked count={}", PROBES.size());
        return PROBES.stream()
                     .map(this::toSummary)
                     .toList();
    }

    private McpProbeDefinitionSummary toSummary(SshProbeDefinition definition) {
        return new McpProbeDefinitionSummary(
                definition.id(),
                definition.name(),
                definition.description(),
                definition.timeout()
                          .toMillis(),
                definition.riskLevel()
                          .name(),
                definition.parserId(),
                definition.requiredCommands());
    }

    /**
     * Coordinates the run probe helper behavior for the surrounding workflow.
     */
    @McpTool(
            name = "probes.run",
            description = "Run one read-only probe against an MCP-enabled saved profile using no-PTY SSH exec.",
            title = "Run probe",
            readOnlyHint = false,
            destructiveHint = false,
            idempotentHint = false,
            openWorldHint = true)
    McpProbeRunResult runProbe(McpProbeRunRequest request) {
        String operationId = UUID.randomUUID().toString();
        log.info("MCP probe run tool invoked operationId={} profileId={} probeId={} clientId={}",
                operationId,
                request.profileId(),
                request.probeId(),
                request.clientId());
        Optional<SshProbeDefinition> definition = probe(request.probeId());
        if (definition.isEmpty()) {
            return new McpProbeRunResult(false, "PROBE_NOT_FOUND", operationId, request.profileId(), request.probeId(),
                    "NOT_RUN", null, null, 0, 0, Map.of());
        }
        Optional<SavedServerProfile> profile = profile(request.profileId());
        if (profile.isEmpty()) {
            return new McpProbeRunResult(false, "PROFILE_NOT_FOUND", operationId, request.profileId(), request.probeId(),
                    "NOT_RUN", null, null, 0, 0, Map.of());
        }
        if (!profile.get()
                    .mcpAccessPreset()
                    .allowsProbes()) {
            return new McpProbeRunResult(false, "CAPABILITY_DENIED", operationId, request.profileId(), request.probeId(),
                    "NOT_RUN", null, null, 0, 0, Map.of());
        }
        Optional<SshConnectionParameters> parameters = connectionParameters(profile.get());
        if (parameters.isEmpty()) {
            return new McpProbeRunResult(false, "AUTHENTICATION_UNAVAILABLE", operationId, request.profileId(), request.probeId(),
                    "NOT_RUN", null, null, 0, 0, Map.of());
        }
        try {
            SshProbeResult result = probeExecutor.execute(parameters.get(), definition.get());
            return remember(toMcpResult(operationId, profile.get()
                                                            .id(), result));
        } catch (IOException exception) {
            log.warn("MCP probe failed operationId={} profileId={} probeId={}", operationId, request.profileId(), request.probeId(), exception);
            return remember(new McpProbeRunResult(false, "PROBE_FAILED", operationId, request.profileId(), request.probeId(),
                    "FAILED", null, null, 0, 0, Map.of("error", exception.getClass()
                                                                         .getSimpleName())));
        }
    }

    /**
     * Converts the current state into the to summary representation.
     */
    @McpTool(
            name = "probes.result.read",
            description = "Read a previously returned probe result by operation ID.",
            title = "Read probe result",
            readOnlyHint = true,
            destructiveHint = false,
            idempotentHint = true,
            openWorldHint = false)
    McpProbeRunResult readProbeResult(McpProbeResultRequest request) {
        log.info("MCP probe result read tool invoked operationId={}", request.operationId());
        McpProbeRunResult result = retained(request.operationId());
        if (result != null && profile(result.profileId()).filter(value -> value.mcpAccessPreset().allowsProbes()).isPresent()) {
            return result;
        }
        return new McpProbeRunResult(false, "OPERATION_NOT_FOUND",
                request.operationId(), "", "", "NOT_RUN", null, null, 0, 0, Map.of());
    }

    private Optional<SshProbeDefinition> probe(String probeId) {
        return PROBES.stream()
                     .filter(probe -> probe.id()
                                           .equals(probeId))
                     .findFirst();
    }

    /**
     * Coordinates the profile helper behavior for the surrounding workflow.
     */
    private Optional<SavedServerProfile> profile(String profileId) {
        try {
            ApplicationSettings settings = settingsStore.load();
            return findProfile(settings.rootGroup(), profileId == null ? "" : profileId.trim());
        } catch (IOException exception) {
            throw new UncheckedIOException("Cannot load settings for MCP probe", exception);
        }
    }

    /**
     * Finds the find profile entry in the current model.
     */
    private Optional<SavedServerProfile> findProfile(ConnectionGroup group, String profileId) {
        Optional<SavedServerProfile> direct = group.servers()
                                                   .stream()
                                                   .filter(profile -> profile.id()
                                                                             .equals(profileId))
                                                   .findFirst();
        if (direct.isPresent()) {
            return direct;
        }
        return group.groups()
                    .stream()
                    .map(child -> findProfile(child, profileId))
                    .flatMap(Optional::stream)
                    .findFirst();
    }

    /**
     * Coordinates the connection parameters helper behavior for the surrounding workflow.
     */
    private Optional<SshConnectionParameters> connectionParameters(SavedServerProfile profile) {
        if (profile.authentication() != SavedServerAuthentication.PUBLIC_KEY || profile.privateKeyFile()
                                                                                       .isBlank()) {
            return Optional.empty();
        }
        final Path privateKeyPath = Path.of(profile.privateKeyFile());
        final SshAuthentication authentication = new SshAuthentication.PublicKeyFile(privateKeyPath);
        return Optional.of(new SshConnectionParameters(
                profile.host(),
                profile.port(),
                profile.username(),
                authentication,
                null,
                SshKeepalivePolicy.disabled()));
    }

    /**
     * Converts the current state into the to mcp result representation.
     */
    private McpProbeRunResult toMcpResult(String operationId, String profileId, SshProbeResult result) {
        return new McpProbeRunResult(
                true,
                "COMPLETED",
                operationId,
                profileId,
                result.probeId(),
                result.status()
                      .name(),
                result.duration()
                      .toMillis(),
                result.exitCode()
                      .isPresent() ? result.exitCode()
                                           .getAsInt() : null,
                result.stdoutBytes(),
                result.stderrBytes(),
                result.parsedFields());
    }

    private synchronized McpProbeRunResult remember(McpProbeRunResult result) {
        Instant now = clock.instant();
        expire(now);
        long bytes = retainedBytes(result);
        if (bytes > MAX_RETAINED_BYTES) {
            return result;
        }
        while (results.size() >= MAX_RETAINED_RESULTS || retainedBytes + bytes > MAX_RETAINED_BYTES) {
            retainedBytes -= results.pollFirstEntry().getValue().bytes();
        }
        results.put(result.operationId(), new RetainedProbe(result, now.plus(RETENTION), bytes));
        retainedBytes += bytes;
        return result;
    }

    private synchronized McpProbeRunResult retained(String operationId) {
        expire(clock.instant());
        RetainedProbe probe = results.get(operationId);
        return probe == null ? null : probe.result();
    }

    private void expire(Instant now) {
        var iterator = results.values().iterator();
        while (iterator.hasNext()) {
            var probe = iterator.next();
            if (!now.isBefore(probe.expiresAt())) {
                retainedBytes -= probe.bytes();
                iterator.remove();
            }
        }
    }

    private static long retainedBytes(McpProbeRunResult result) {
        long bytes = 256 + 4L * (result.operationId().length() + (long) result.profileId().length()
                + result.probeId().length() + result.reasonCode().length() + result.status().length());
        for (var entry : result.parsedFields().entrySet()) {
            bytes += 64 + 4L * (entry.getKey().length() + (long) entry.getValue().length());
        }
        return bytes;
    }
}
