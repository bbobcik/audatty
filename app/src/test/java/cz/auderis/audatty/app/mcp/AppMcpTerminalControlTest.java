package cz.auderis.audatty.app.mcp;

import cz.auderis.audatty.app.session.McpTerminalInputTarget;
import cz.auderis.audatty.mcp.api.McpControlGrantResult;
import cz.auderis.audatty.mcp.api.McpSessionOperationResult;
import cz.auderis.audatty.mcp.api.McpTerminalInputResult;
import cz.auderis.audatty.settings.McpAccessPreset;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

import static cz.auderis.audatty.app.mcp.AppMcpAuthorityFixture.setPreset;
import static cz.auderis.audatty.app.mcp.AppMcpAuthorityFixture.client;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides app mcp terminal control test behavior for desktop application code.
 */

class AppMcpTerminalControlTest {

    /**
     * Coordinates the should require exclusive control grant before sending terminal text helper behavior for the surrounding workflow.
     */
    @Test
    void shouldRequireExclusiveControlGrantBeforeSendingTerminalText() {
        // Given
        AppMcpSessionRegistry registry = registryWithSession();
        FakeTerminalInputTarget inputTarget = new FakeTerminalInputTarget();
        registry.updateTerminalInputTarget("session-1", inputTarget);

        // When
        McpTerminalInputResult denied = registry.sendText("session-1", client("agent-a"), "uptime\r");
        McpControlGrantResult granted = registry.requestControl("session-1", client("agent-a"));
        McpTerminalInputResult accepted = registry.sendText("session-1", client("agent-a"), "uptime\r");
        McpControlGrantResult refused = registry.requestControl("session-1", client("agent-b"));

        // Then
        assertThat(denied.accepted()).isFalse();
        assertThat(denied.reasonCode()).isEqualTo("CONTROL_GRANT_REQUIRED");
        assertThat(granted.granted()).isTrue();
        assertThat(accepted.accepted()).isTrue();
        assertThat(accepted.reasonCode()).isEqualTo("SENT");
        assertThat(inputTarget.textInputs).containsExactly("uptime\r");
        assertThat(refused.granted()).isFalse();
        assertThat(refused.reasonCode()).isEqualTo("CONTROL_GRANT_HELD_BY_OTHER_CLIENT");
        assertThat(refused.controllingClientId()).isEqualTo("agent-a");
    }

    /**
     * Coordinates the registry with session helper behavior for the surrounding workflow.
     */
    private AppMcpSessionRegistry registryWithSession() {
        AppMcpSessionRegistry registry = new AppMcpSessionRegistry(
                Clock.fixed(Instant.parse("2026-05-29T12:00:00Z"), ZoneOffset.UTC));
        setPreset(registry, McpAccessPreset.CONTROL_AND_PROBES);
        registry.register("session-1", "profile-1", "prod", "prod.example.test", 22, "ops");
        return registry;
    }

    @Test
    void downgradedOpenSessionCannotUseItsExistingControlGrant() {
        AppMcpSessionRegistry registry = registryWithSession();
        assertThat(registry.requestControl("session-1", client("agent-a")).granted()).isTrue();
        setPreset(registry, McpAccessPreset.READ_ONLY);
        FakeTerminalInputTarget inputTarget = new FakeTerminalInputTarget();
        registry.updateTerminalInputTarget("session-1", inputTarget);

        assertThat(registry.sendText("session-1", client("agent-a"), "fixture").accepted()).isFalse();
        assertThat(inputTarget.textInputs).isEmpty();
    }

    /**
     * Coordinates the should allow next client after control grant release helper behavior for the surrounding workflow.
     */
    @Test
    void shouldAllowNextClientAfterControlGrantRelease() {
        // Given
        AppMcpSessionRegistry registry = registryWithSession();

        // When
        registry.requestControl("session-1", client("agent-a"));
        McpControlGrantResult released = registry.releaseControl("session-1", client("agent-a"));
        McpControlGrantResult granted = registry.requestControl("session-1", client("agent-b"));

        // Then
        assertThat(released.reasonCode()).isEqualTo("RELEASED");
        assertThat(granted.granted()).isTrue();
        assertThat(granted.clientId()).isEqualTo("agent-b");
    }

    /**
     * Coordinates the should deny control grant for read only preset helper behavior for the surrounding workflow.
     */
    @Test
    void shouldDenyControlGrantForReadOnlyPreset() {
        // Given
        AppMcpSessionRegistry registry = new AppMcpSessionRegistry(
                Clock.fixed(Instant.parse("2026-05-29T12:00:00Z"), ZoneOffset.UTC));
        setPreset(registry, McpAccessPreset.READ_ONLY);
        registry.register("session-1", "profile-1", "prod", "prod.example.test", 22, "ops");

        // When
        McpControlGrantResult result = registry.requestControl("session-1", client("agent-a"));

        // Then
        assertThat(result.granted()).isFalse();
        assertThat(result.reasonCode()).isEqualTo("CAPABILITY_DENIED");
    }

    /**
     * Coordinates the should wait for current session state helper behavior for the surrounding workflow.
     */
    @Test
    void shouldWaitForCurrentSessionState() {
        // Given
        AppMcpSessionRegistry registry = registryWithSession();
        registry.updateStatus("session-1", cz.auderis.audatty.ssh.SshConnectionState.CONNECTED, false, false);

        // When
        McpSessionOperationResult result = registry.waitForState("session-1", "CONNECTED", 100);

        // Then
        assertThat(result.accepted()).isTrue();
        assertThat(result.reasonCode()).isEqualTo("STATE_REACHED");
        assertThat(result.state()).isEqualTo("CONNECTED");
    }

    /**
     * Coordinates the should send normalized keys through controlled session helper behavior for the surrounding workflow.
     */
    @Test
    void shouldSendNormalizedKeysThroughControlledSession() {
        // Given
        AppMcpSessionRegistry registry = registryWithSession();
        FakeTerminalInputTarget inputTarget = new FakeTerminalInputTarget();
        registry.updateTerminalInputTarget("session-1", inputTarget);
        registry.requestControl("session-1", client("agent-a"));

        // When
        McpTerminalInputResult result = registry.sendKeys("session-1", client("agent-a"), List.of("Ctrl+B", "t"));

        // Then
        assertThat(result.accepted()).isTrue();
        assertThat(result.reasonCode()).isEqualTo("SENT");
        assertThat(inputTarget.keyInputs).containsExactly(List.of("Ctrl+B", "t"));
    }

    /**
     * Coordinates the should submit command with trailing carriage return helper behavior for the surrounding workflow.
     */
    @Test
    void shouldSubmitCommandWithTrailingCarriageReturn() {
        // Given
        AppMcpSessionRegistry registry = registryWithSession();
        FakeTerminalInputTarget inputTarget = new FakeTerminalInputTarget();
        registry.updateTerminalInputTarget("session-1", inputTarget);
        registry.requestControl("session-1", client("agent-a"));

        // When
        McpTerminalInputResult result = registry.runCommand("session-1", client("agent-a"), "uptime");

        // Then
        assertThat(result.accepted()).isTrue();
        assertThat(result.reasonCode()).isEqualTo("SUBMITTED");
        assertThat(result.operationId()).isNotBlank();
        assertThat(result.characterCount()).isEqualTo(6);
        assertThat(inputTarget.textInputs).containsExactly("uptime\r");
    }

    /**
     * Coordinates the should not append carriage return when command already ends with line break helper behavior for the surrounding workflow.
     */
    @Test
    void rejectsExplicitLineBreakInDirectCommand() {
        // Given
        AppMcpSessionRegistry registry = registryWithSession();
        FakeTerminalInputTarget inputTarget = new FakeTerminalInputTarget();
        registry.updateTerminalInputTarget("session-1", inputTarget);
        registry.requestControl("session-1", client("agent-a"));

        // When
        McpTerminalInputResult result = registry.runCommand("session-1", client("agent-a"), "pwd\n");

        // Then
        assertThat(result.reasonCode()).isEqualTo("INVALID_COMMAND");
        assertThat(inputTarget.textInputs).isEmpty();
    }

    /**
     * Provides fake terminal input target behavior for desktop application code.
     */
    @Test
    void commandReceiptIsReadableOnlyByItsIssuingPrincipal() {
        var registry = registryWithSession();
        registry.updateTerminalInputTarget("session-1", new FakeTerminalInputTarget());
        var owner = new cz.auderis.audatty.mcp.api.McpClientIdentity("shared", true, () -> true);
        var foreign = new cz.auderis.audatty.mcp.api.McpClientIdentity("shared", true, () -> true);
        assertThat(registry.requestControl("session-1", owner).granted()).isTrue();
        var issued = registry.runCommand("session-1", owner, "pwd");
        registry.releaseControl("session-1", owner);

        var receipt = cz.auderis.audatty.mcp.api.McpRequestContext.call(owner,
                () -> registry.waitForCommand("session-1", issued.operationId(), 0));
        var other = cz.auderis.audatty.mcp.api.McpRequestContext.call(foreign,
                () -> registry.waitForCommand("session-1", issued.operationId(), 0));
        var unknown = cz.auderis.audatty.mcp.api.McpRequestContext.call(foreign,
                () -> registry.waitForCommand("session-1", "unknown", 0));
        assertThat(receipt.sessionId()).isEqualTo("session-1");
        assertThat(other).isEqualTo(unknown);
        assertThat(other.reasonCode()).isEqualTo("UNAVAILABLE");
        assertThat(other.sessionId()).isEmpty();
    }

    @Test
    void admittedWriteWithoutWriterCallbackBecomesUnknownAfterAttemptEnds() {
        var store = new McpCommandReceiptStore(Clock.systemUTC());
        var owner = client("agent-a");
        var connected = new java.util.concurrent.atomic.AtomicBoolean(true);
        var receipt = store.issue("job", "session", owner, () -> true, connected::get);
        receipt.enteringWrite();
        connected.set(false);
        assertThat(store.await("session", "job", owner, 0).executionState()).isEqualTo("OUTCOME_UNKNOWN");
        receipt.written(cz.auderis.audatty.app.session.CommandReceipt.WriteDisposition.SENT);
        assertThat(store.await("session", "job", owner, 0).executionState()).isEqualTo("OUTCOME_UNKNOWN");
    }

    @Test
    void earlyCompletionMarkerIsHeldUntilTheWriterSettles() {
        var store = new McpCommandReceiptStore(Clock.systemUTC());
        var owner = client("agent-a");
        var receipt = store.issue("job", "session", owner, () -> true, () -> true);
        receipt.enteringWrite();
        receipt.completed(7, Instant.EPOCH);

        var waiting = store.await("session", "job", owner, 0);
        assertThat(waiting.executionState()).isEqualTo("QUEUED");
        assertThat(waiting.exitStatus()).isNull();

        receipt.written(cz.auderis.audatty.app.session.CommandReceipt.WriteDisposition.OUTCOME_UNKNOWN);
        var finished = store.await("session", "job", owner, 0);
        assertThat(finished.executionState()).isEqualTo("COMPLETED");
        assertThat(finished.exitStatus()).isEqualTo(7);
    }

    @Test
    void cancelsOnlyAnActiveWaitAndRetainsTheCommandReceipt() throws Exception {
        var store = new McpCommandReceiptStore(Clock.systemUTC());
        var owner = client("agent-a");
        var receipt = store.issue("job", "session", owner, () -> true, () -> true);
        receipt.enteringWrite();
        receipt.written(cz.auderis.audatty.app.session.CommandReceipt.WriteDisposition.SENT);
        var wait = new java.util.concurrent.CompletableFuture<cz.auderis.audatty.mcp.api.McpCommandWaitResult>();
        var thread = Thread.ofPlatform().daemon().start(() -> wait.complete(store.await("session", "job", owner, 5_000)));
        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(2);
        while (thread.getState() != Thread.State.TIMED_WAITING && System.nanoTime() < deadline) {
            Thread.sleep(1);
        }
        assertThat(store.cancel("session", "job", client("agent-b"), () -> true)).isEqualTo("UNAVAILABLE");
        assertThat(store.cancel("session", "job", owner, () -> true)).isEqualTo("WAIT_CANCELLED");
        assertThat(wait.get(2, java.util.concurrent.TimeUnit.SECONDS).waitDisposition()).isEqualTo("CANCELLED");
        receipt.completed(0, Instant.now());
        assertThat(store.await("session", "job", owner, 0).executionState()).isEqualTo("COMPLETED");
    }

    @Test
    void reviewedProfileDeniesEveryDirectInputEvenWithGrant() {
        var registry = registryWithSession();
        setPreset(registry, McpAccessPreset.REVIEWED_CONTROL_AND_PROBES);
        var input = new FakeTerminalInputTarget();
        registry.updateTerminalInputTarget("session-1", input);
        var agent = client("agent-a");
        assertThat(registry.requestControl("session-1", agent).granted()).isTrue();

        assertThat(List.of(
                registry.sendText("session-1", agent, "pwd"),
                registry.sendKeys("session-1", agent, List.of("Enter")),
                registry.sendPaste("session-1", agent, "pwd"),
                registry.runCommand("session-1", agent, "pwd")))
                .allSatisfy(result -> {
                    assertThat(result.accepted()).isFalse();
                    assertThat(result.reasonCode()).isEqualTo("REVIEW_REQUIRED");
                });
        assertThat(input.textInputs).isEmpty();
        assertThat(input.keyInputs).isEmpty();
    }

    private static final class FakeTerminalInputTarget implements McpTerminalInputTarget {

        private final List<String> textInputs = new ArrayList<>();
        private final List<List<String>> keyInputs = new ArrayList<>();

        @Override
        public BooleanSupplier captureStagedCommandGuard() {
            return () -> true;
        }

        @Override
        public boolean submitMcpCommand(String text, String operationId, BooleanSupplier permitted) {
            return sendMcpText(text + "\r", permitted);
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public boolean sendMcpText(String text, BooleanSupplier permitted) {
            if (!permitted.getAsBoolean()) {
                return false;
            }
            textInputs.add(text);
            return true;
        }

        @Override
        public boolean sendMcpKeys(List<String> keyNames, BooleanSupplier permitted) {
            if (!permitted.getAsBoolean()) {
                return false;
            }
            keyInputs.add(keyNames);
            return true;
        }
    }
}
