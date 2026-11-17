package cz.auderis.audatty.app.mcp;

import cz.auderis.audatty.app.session.McpTerminalInputTarget;
import cz.auderis.audatty.mcp.api.McpClientIdentity;
import cz.auderis.audatty.mcp.api.McpRequestContext;
import cz.auderis.audatty.settings.McpAccessPreset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;

class AppMcpIdentityAuthorityTest {
    @Test
    void matchingDisplayLabelsDoNotShareControlAndCallerLabelsCannotChangeIdentity() {
        var registry = registry();
        var first = new McpClientIdentity("same-label", true, () -> true);
        var second = new McpClientIdentity("same-label", true, () -> true);
        var operations = new TerminalControlMcpOperations(registry);
        assertThat(McpRequestContext.call(first, () -> operations.requestControlGrant(
                new McpControlGrantRequest("session-1", "arbitrary-a"))).granted()).isTrue();
        assertThat(McpRequestContext.call(second, () -> operations.requestControlGrant(
                new McpControlGrantRequest("session-1", "arbitrary-a"))).granted()).isFalse();
        assertThat(McpRequestContext.call(second, () -> operations.releaseControlGrant(
                new McpControlGrantRequest("session-1", "arbitrary-a"))).reasonCode()).isEqualTo("CONTROL_GRANT_NOT_HELD");
        assertThat(McpRequestContext.call(first, () -> operations.releaseControlGrant(
                new McpControlGrantRequest("session-1", "arbitrary-b"))).reasonCode()).isEqualTo("RELEASED");
    }

    @ParameterizedTest
    @EnumSource(AppMcpSessionLifecycleService.Action.class)
    void queuedLifecycleWorkRetainsClientRevocation(AppMcpSessionLifecycleService.Action action) {
        var registry = registry();
        var current = new AtomicBoolean(true);
        var client = new McpClientIdentity("fixture", true, current::get);
        var queue = new ArrayDeque<Runnable>();
        var executed = new ArrayList<String>();
        var lifecycle = new AppMcpSessionLifecycleService(registry, queue::addLast);
        lifecycle.install((operation, profile, session, permitted) -> executed.add(profile));
        assertThat(registry.requestControl("session-1", client).granted()).isTrue();
        var result = switch (action) {
            case OPEN -> lifecycle.open("profile-1", client);
            case CLOSE -> lifecycle.close("session-1", client);
            case RECONNECT -> lifecycle.reconnect("session-1", client);
            case SELECT -> lifecycle.select("session-1", client);
        };
        assertThat(result.accepted()).isTrue();
        current.set(false);
        queue.removeFirst().run();
        assertThat(executed).isEmpty();
        assertThat(McpRequestContext.call(client, registry::listActiveSessions)).isEmpty();
        assertThat(McpRequestContext.call(client, registry::visibleDiagnostics)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void writerGuardRetainsClientRevocationAfterDispatch(boolean keys) {
        var registry = registry();
        var current = new AtomicBoolean(true);
        var client = new McpClientIdentity("fixture", true, current::get);
        var guards = new ArrayList<BooleanSupplier>();
        registry.updateTerminalInputTarget("session-1", new McpTerminalInputTarget() {
            public boolean sendMcpText(String text, BooleanSupplier permitted) { guards.add(permitted); return true; }
            public boolean sendMcpKeys(List<String> names, BooleanSupplier permitted) { guards.add(permitted); return true; }
        });
        registry.requestControl("session-1", client);
        var result = keys ? registry.sendKeys("session-1", client, List.of("Enter"))
                : registry.sendText("session-1", client, "fixture");
        assertThat(result.accepted()).isTrue();
        current.set(false);
        assertThat(guards).singleElement().satisfies(guard -> assertThat(guard.getAsBoolean()).isFalse());
    }

    @Test
    void unauthenticatedIdentityCannotAcquireGrantsOrQueueLifecycle() {
        var registry = registry();
        var anonymous = new McpClientIdentity("anonymous", false, () -> true);
        var queue = new ArrayDeque<Runnable>();
        var lifecycle = new AppMcpSessionLifecycleService(registry, queue::addLast);
        lifecycle.install((action, profile, session, permitted) -> { throw new AssertionError("unauthorized dispatch"); });
        assertThat(registry.requestControl("session-1", anonymous).granted()).isFalse();
        assertThat(lifecycle.open("profile-1", anonymous).accepted()).isFalse();
        assertThat(lifecycle.select("session-1", anonymous).accepted()).isFalse();
        assertThat(queue).isEmpty();
        assertThat(McpRequestContext.call(anonymous, registry::listActiveSessions)).hasSize(1);
    }

    private static AppMcpSessionRegistry registry() {
        var registry = new AppMcpSessionRegistry();
        AppMcpAuthorityFixture.setPreset(registry, McpAccessPreset.CONTROL_AND_PROBES);
        registry.register("session-1", "profile-1", "fixture", "prod.example.test", 22, "ops");
        return registry;
    }
}
