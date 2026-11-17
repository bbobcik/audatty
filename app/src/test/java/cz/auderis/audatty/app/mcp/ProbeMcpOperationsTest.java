package cz.auderis.audatty.app.mcp;

import cz.auderis.audatty.mcp.api.McpProbeRunResult;
import cz.auderis.audatty.mcp.api.McpRequestContext;
import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.settings.ApplicationSettingsStore;
import cz.auderis.audatty.settings.ConnectionGroup;
import cz.auderis.audatty.settings.InheritableAuthenticationSettings;
import cz.auderis.audatty.settings.InheritableTerminalPreferences;
import cz.auderis.audatty.settings.McpAccessPreset;
import cz.auderis.audatty.settings.SavedServerAuthentication;
import cz.auderis.audatty.settings.SavedServerProfile;
import cz.auderis.audatty.settings.SettingsJsonMapper;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import cz.auderis.audatty.ssh.probe.SshProbeDefinition;
import cz.auderis.audatty.ssh.probe.SshProbeExecutor;
import cz.auderis.audatty.ssh.probe.SshProbeResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides probe mcp operations test behavior for desktop application code.
 */

class ProbeMcpOperationsTest {

    @TempDir
    Path tempDir;

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "server-1, server-1, whoami",
            "server-1, hidden, whoami",
            "server-1, hidden, unavailable-probe"
    })
    void rejectsInvalidPairsBeforeOpeningEitherTarget(String left, String right, String probe) throws Exception {
        var store = storeWithProfile(McpAccessPreset.CONTROL_AND_PROBES);
        var executor = new RecordingProbeExecutor();
        var operations = new ProbeMcpOperations(store, executor, authority(McpAccessPreset.CONTROL_AND_PROBES));
        var agent = new cz.auderis.audatty.mcp.api.McpClientIdentity("fixture", true, () -> true);
        var result = McpRequestContext.call(agent, () -> operations.compare(
                new cz.auderis.audatty.mcp.api.McpProbeComparison.Request(left, right, probe)));
        assertThat(result.status()).isEqualTo("UNAVAILABLE");
        assertThat(executor.lastParameters).isNull();
    }

    @Test
    void retainedComparisonUsesTheSameOwnedObservationsWithoutSsh() throws Exception {
        var executions = new java.util.concurrent.atomic.AtomicInteger();
        SshProbeExecutor executor = (parameters, definition) -> {
            int run = executions.getAndIncrement();
            return SshProbeResult.completed(definition, run == 0 ? 0 : 3, Duration.ZERO, 9, 0,
                    Map.of("state", run == 0 ? "active" : "inactive"));
        };
        var profileStore = storeWithProfile(McpAccessPreset.CONTROL_AND_PROBES);
        var operations = new ProbeMcpOperations(profileStore, executor, authority(McpAccessPreset.CONTROL_AND_PROBES));
        var request = new McpProbeRunRequest("server-1", "ssh-service", "");
        var active = run(operations, request);
        var inactive = run(operations, request);
        var pair = new ProbeMcpOperations.RetainedComparisonRequest(active.operationId(), inactive.operationId());
        var result = McpRequestContext.call(AppMcpAuthorityFixture.client("agent-a"), () -> operations.compareRetained(pair));
        assertThat(result.status()).isEqualTo("COMPARED");
        assertThat(result.left().observedAt()).isEqualTo(active.observedAt());
        assertThat(result.right().observedAt()).isEqualTo(inactive.observedAt());
        assertThat(result.right().exitCode()).isEqualTo(3);
        var foreign = McpRequestContext.call(AppMcpAuthorityFixture.client("agent-b"), () -> operations.compareRetained(pair));
        assertThat(foreign.status()).isEqualTo("UNAVAILABLE");
        assertThat(foreign.left()).isNull();
        assertThat(executions.get()).isEqualTo(2);
    }

    @Test
    void shouldEvictOldAndExpiredResults() throws Exception {
        ApplicationSettingsStore store = storeWithProfile(McpAccessPreset.CONTROL_AND_PROBES);
        var time = new java.util.concurrent.atomic.AtomicReference<>(Instant.parse("2026-01-01T00:00:00Z"));
        Clock clock = new Clock() {
            @Override public ZoneId getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(ZoneId zone) { return Clock.fixed(time.get(), zone); }
            @Override public Instant instant() { return time.get(); }
        };
        ProbeMcpOperations operations = new ProbeMcpOperations(store, new RecordingProbeExecutor(), authority(McpAccessPreset.CONTROL_AND_PROBES), clock);
        McpProbeRunRequest request = new McpProbeRunRequest("server-1", "whoami", "agent-a");
        McpProbeRunResult first = run(operations, request);
        McpProbeRunResult last = first;
        for (int index = 0; index < 128; index++) {
            last = run(operations, request);
        }

        assertThat(read(operations, new McpProbeResultRequest(first.operationId())).reasonCode())
                .isEqualTo("OPERATION_NOT_FOUND");
        McpProbeResultRequest latest = new McpProbeResultRequest(last.operationId());
        assertThat(read(operations, latest)).isEqualTo(last);
        time.set(time.get().plus(Duration.ofMinutes(15)));
        assertThat(read(operations, latest).reasonCode()).isEqualTo("OPERATION_NOT_FOUND");
    }

    @Test
    void shouldRunProbeOnlyForControlAndProbesPreset() throws Exception {
        // Given
        ApplicationSettingsStore store = storeWithProfile(McpAccessPreset.CONTROL_AND_PROBES);
        RecordingProbeExecutor executor = new RecordingProbeExecutor();
        ProbeMcpOperations operations = new ProbeMcpOperations(store, executor, authority(McpAccessPreset.CONTROL_AND_PROBES));

        // When
        McpProbeRunResult result = run(operations, new McpProbeRunRequest("server-1", "whoami", "agent-a"));

        // Then
        assertThat(result.accepted()).isTrue();
        assertThat(result.reasonCode()).isEqualTo("COMPLETED");
        assertThat(result.status()).isEqualTo("SUCCEEDED");
        assertThat(result.stdoutBytes()).isEqualTo(12);
        assertThat(result.parsedFields()).containsEntry("summary", "ok");
        assertThat(executor.lastDefinition.id()).isEqualTo("whoami");
        assertThat(executor.lastParameters.host()).isEqualTo("prod.example.test");
    }

    /**
     * Coordinates the store with profile helper behavior for the surrounding workflow.
     */
    private ApplicationSettingsStore storeWithProfile(McpAccessPreset preset) throws Exception {
        ApplicationSettingsStore store = new ApplicationSettingsStore(tempDir.resolve("settings.json"), new SettingsJsonMapper());
        SavedServerProfile profile = new SavedServerProfile(
                "server-1",
                "Prod",
                "prod.example.test",
                22,
                "ops",
                SavedServerAuthentication.PUBLIC_KEY,
                "id_ed25519",
                "",
                "",
                InheritableTerminalPreferences.empty(),
                preset,
                null,
                null,
                List.of());
        store.save(new ApplicationSettings(
                "Audatty",
                "",
                22,
                "",
                "",
                1_000,
                null,
                new ConnectionGroup(
                        "root",
                        "Connections",
                        InheritableTerminalPreferences.empty(),
                        InheritableAuthenticationSettings.empty(),
                        List.of(),
                        List.of(profile)),
                null,
                null,
                null,
                null));
        return store;
    }

    /**
     * Coordinates the should deny probe for read only preset helper behavior for the surrounding workflow.
     */
    @Test
    void shouldDenyProbeForReadOnlyPreset() throws Exception {
        // Given
        ApplicationSettingsStore store = storeWithProfile(McpAccessPreset.READ_ONLY);
        ProbeMcpOperations operations = new ProbeMcpOperations(store, new RecordingProbeExecutor(), authority(McpAccessPreset.READ_ONLY));

        // When
        McpProbeRunResult result = run(operations, new McpProbeRunRequest("server-1", "whoami", "agent-a"));

        // Then
        assertThat(result.accepted()).isFalse();
        assertThat(result.reasonCode()).isEqualTo("CAPABILITY_DENIED");
        assertThat(result.stdoutBytes()).isZero();
        assertThat(result.stderrBytes()).isZero();
        assertThat(read(operations, new McpProbeResultRequest(result.operationId())).reasonCode())
                .isEqualTo("OPERATION_NOT_FOUND");
    }

    private static AppMcpSessionRegistry authority(McpAccessPreset preset) {
        var registry = new AppMcpSessionRegistry();
        registry.replaceProfiles(Map.of("server-1", new AppMcpProfileAuthority.Target("prod.example.test", 22, "ops", preset)));
        return registry;
    }

    private static McpProbeRunResult run(ProbeMcpOperations operations, McpProbeRunRequest request) {
        return McpRequestContext.call(AppMcpAuthorityFixture.client("agent-a"), () -> operations.runProbe(request));
    }

    private static McpProbeRunResult read(ProbeMcpOperations operations, McpProbeResultRequest request) {
        return McpRequestContext.call(AppMcpAuthorityFixture.client("agent-a"), () -> operations.readProbeResult(request));
    }

    /**
     * Provides recording probe executor behavior for desktop application code.
     */
    private static final class RecordingProbeExecutor implements SshProbeExecutor {

        private SshConnectionParameters lastParameters;
        private SshProbeDefinition lastDefinition;

        /**
         * {@inheritDoc}
         */
        @Override
        public SshProbeResult execute(SshConnectionParameters parameters, SshProbeDefinition definition) throws IOException {
            lastParameters = parameters;
            lastDefinition = definition;
            return SshProbeResult.completed(definition, 0, Duration.ofMillis(25), 12, 0, Map.of("summary", "ok"));
        }
    }
}
