package cz.auderis.audatty.app.mcp;

import cz.auderis.audatty.mcp.api.McpSessionOperationResult;
import cz.auderis.audatty.settings.McpAccessPreset;
import cz.auderis.audatty.ssh.SshConnectionState;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

import static cz.auderis.audatty.app.mcp.AppMcpAuthorityFixture.setPreset;
import static cz.auderis.audatty.app.mcp.AppMcpAuthorityFixture.client;
import static org.assertj.core.api.Assertions.assertThat;

class AppMcpLifecycleAuthorityTest {

    @ParameterizedTest
    @EnumSource(AppMcpSessionLifecycleService.Action.class)
    void rejectsQueuedLifecycleWorkAfterDowngradeEvenIfPresetIsRestored(AppMcpSessionLifecycleService.Action action) {
        var fixture = new Fixture();
        fixture.registry.requestControl("session-1", client("agent-a"));
        assertThat(fixture.request(action, "agent-a").accepted()).isTrue();

        setPreset(fixture.registry, McpAccessPreset.READ_ONLY);
        setPreset(fixture.registry, McpAccessPreset.CONTROL_AND_PROBES);
        fixture.queue.removeFirst().run();

        assertThat(fixture.executed).isEmpty();
        assertThat(fixture.registry.requestControl("session-1", client("agent-b")).granted()).isTrue();
    }

    @ParameterizedTest
    @EnumSource(value = AppMcpSessionLifecycleService.Action.class, names = {"CLOSE", "RECONNECT"})
    void requiresTheMatchingClientGrantBeforeQueueAndAtExecution(AppMcpSessionLifecycleService.Action action) {
        var fixture = new Fixture();
        fixture.registry.requestControl("session-1", client("agent-a"));

        assertThat(fixture.request(action, "agent-b").reasonCode()).isEqualTo("CONTROL_GRANT_REQUIRED");
        assertThat(fixture.queue).isEmpty();
        assertThat(fixture.request(action, "agent-a").accepted()).isTrue();
        fixture.registry.releaseControl("session-1", client("agent-a"));
        fixture.registry.requestControl("session-1", client("agent-a"));
        fixture.queue.removeFirst().run();

        assertThat(fixture.executed).isEmpty();
        assertThat(fixture.request(action, "agent-a").accepted()).isTrue();
        fixture.queue.removeFirst().run();
        assertThat(fixture.executed).containsExactly(action);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void checksOpenAgainAfterApproval(boolean reset) {
        var fixture = new Fixture();
        var delayed = new ArrayList<BooleanSupplier>();
        fixture.lifecycle.install((action, profile, session, permitted) -> delayed.add(permitted));
        assertThat(fixture.request(AppMcpSessionLifecycleService.Action.OPEN, "agent-a").accepted()).isTrue();
        fixture.queue.removeFirst().run();
        assertThat(delayed).singleElement().satisfies(guard -> assertThat(guard.getAsBoolean()).isTrue());

        if (reset) {
            fixture.registry.resetControlGrants();
        } else {
            setPreset(fixture.registry, McpAccessPreset.READ_ONLY);
        }

        assertThat(delayed.getFirst().getAsBoolean()).isFalse();
    }

    @Test
    void expiresTheExistingGrantBeforeQueuedWorkCanRun() {
        var fixture = new Fixture();
        assertThat(fixture.registry.requestControl("session-1", client("agent-a")).granted()).isTrue();
        assertThat(fixture.request(AppMcpSessionLifecycleService.Action.CLOSE, "agent-a").accepted()).isTrue();
        fixture.clock.now = fixture.clock.now.plusSeconds(300);

        fixture.queue.removeFirst().run();

        assertThat(fixture.executed).isEmpty();
        assertThat(fixture.registry.requestControl("session-1", client("agent-b")).granted()).isTrue();
    }

    @Test
    void waitingApprovalSerializesAndBoundsControlRequests() {
        var fixture = new Fixture();
        var executions = new ArrayList<Boolean>();
        fixture.lifecycle.install((action, profile, session, permitted) -> {
            assertThat(fixture.queue).isEmpty();
            for (int i = 0; i < 31; i++) {
                assertThat(fixture.request(AppMcpSessionLifecycleService.Action.OPEN, "agent-b").accepted()).isTrue();
            }
            assertThat(fixture.request(AppMcpSessionLifecycleService.Action.OPEN, "agent-b").reasonCode())
                    .isEqualTo("LIFECYCLE_BUSY");
            assertThat(fixture.queue).isEmpty();
            fixture.registry.resetControlGrants();
            executions.add(permitted.getAsBoolean());
        });
        assertThat(fixture.request(AppMcpSessionLifecycleService.Action.OPEN, "agent-a").accepted()).isTrue();
        while (!fixture.queue.isEmpty()) {
            fixture.queue.removeFirst().run();
        }
        assertThat(executions).containsExactly(false);
    }

    @Test
    void replacingAndRestoringADestinationCannotExposeItsOldSession() {
        var fixture = new Fixture();
        fixture.registry.replaceProfiles(Map.of("profile-1",
                new AppMcpProfileAuthority.Target("other.example.test", 22, "ops", McpAccessPreset.CONTROL_AND_PROBES)));
        setPreset(fixture.registry, McpAccessPreset.CONTROL_AND_PROBES);

        assertThat(fixture.registry.listActiveSessions()).isEmpty();
        assertThat(fixture.registry.requestControl("session-1", client("agent-a")).reasonCode()).isEqualTo("SESSION_NOT_FOUND");
    }

    @Test
    void hiddenSessionsAndLookalikeProfilesNeverReachLifecycleOrDiagnostics() {
        var fixture = new Fixture();
        var target = new AppMcpProfileAuthority.Target("prod.example.test", 22, "ops", McpAccessPreset.CONTROL_AND_PROBES);
        var readOnly = new AppMcpProfileAuthority.Target("prod.example.test", 22, "ops", McpAccessPreset.READ_ONLY);
        fixture.registry.replaceProfiles(Map.of("profile-1", target, "profile-2", readOnly));
        fixture.registry.register("session-2", "profile-2", "prod", "prod.example.test", 22, "ops");
        fixture.registry.updateStatus("session-1", SshConnectionState.CONNECTED, false, false);
        fixture.registry.updateStatus("session-2", SshConnectionState.CONNECTED, false, false);
        fixture.registry.replaceProfiles(Map.of("profile-2", readOnly));

        var diagnostics = new DiagnosticsMcpOperations(fixture.registry, () -> false);
        assertThat(fixture.registry.listActiveSessions()).extracting("sessionId").containsExactly("session-2");
        assertThat(diagnostics.readInternalLogs()).singleElement()
                .satisfies(entry -> assertThat(entry.message()).contains("session-2").doesNotContain("session-1"));
        var request = new McpSessionIdRequest("session-1");
        assertThat(diagnostics.readSessionSemanticSnapshot(request).sessionId()).isEmpty();
        assertThat(diagnostics.readConnectionDiagnostics(request).sessionId()).isEmpty();
        assertThat(diagnostics.readTerminalHealth(request).sessionId()).isEmpty();
        assertThat(fixture.registry.waitForState("session-1", "CONNECTED", 10).reasonCode()).isEqualTo("SESSION_NOT_FOUND");
        assertThat(fixture.registry.waitForCommand("session-1", "operation", 10).reasonCode()).isEqualTo("UNAVAILABLE");
        assertThat(fixture.lifecycle.close("session-1", client("agent-a")).reasonCode()).isEqualTo("SESSION_NOT_FOUND");
        assertThat(fixture.lifecycle.open("profile-1", client("agent-b")).reasonCode()).isEqualTo("PROFILE_NOT_FOUND");
        assertThat(fixture.lifecycle.select("session-2", client("agent-b")).reasonCode()).isEqualTo("CAPABILITY_DENIED");
        assertThat(fixture.queue).isEmpty();
    }

    private static final class Fixture {
        final MutableClock clock = new MutableClock();
        final AppMcpSessionRegistry registry = new AppMcpSessionRegistry(clock);
        final ArrayDeque<Runnable> queue = new ArrayDeque<>();
        final List<AppMcpSessionLifecycleService.Action> executed = new ArrayList<>();
        final AppMcpSessionLifecycleService lifecycle = new AppMcpSessionLifecycleService(registry, queue::addLast);

        Fixture() {
            setPreset(registry, McpAccessPreset.CONTROL_AND_PROBES);
            registry.register("session-1", "profile-1", "prod", "prod.example.test", 22, "ops");
            lifecycle.install((action, profile, session, permitted) -> executed.add(action));
        }

        McpSessionOperationResult request(AppMcpSessionLifecycleService.Action action, String client) {
            return switch (action) {
                case OPEN -> lifecycle.open("profile-1", client(client));
                case CLOSE -> lifecycle.close("session-1", client(client));
                case RECONNECT -> lifecycle.reconnect("session-1", client(client));
                case SELECT -> lifecycle.select("session-1", client(client));
            };
        }
    }

    private static final class MutableClock extends Clock {
        Instant now = Instant.parse("2026-11-14T12:00:00Z");

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return Clock.fixed(now, zone);
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
