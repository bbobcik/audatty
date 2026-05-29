package cz.auderis.audatty.app;

import cz.auderis.audatty.mcp.api.McpControlGrantResult;
import cz.auderis.audatty.mcp.api.McpTerminalInputResult;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AppMcpTerminalControlTest {

    @Test
    void shouldRequireExclusiveControlGrantBeforeSendingTerminalText() {
        // Given
        AppMcpSessionRegistry registry = registryWithSession();
        FakeTerminalInputTarget inputTarget = new FakeTerminalInputTarget();
        registry.updateTerminalInputTarget("session-1", inputTarget);

        // When
        McpTerminalInputResult denied = registry.sendText("session-1", "agent-a", "uptime\r");
        McpControlGrantResult granted = registry.requestControl("session-1", "agent-a");
        McpTerminalInputResult accepted = registry.sendText("session-1", "agent-a", "uptime\r");
        McpControlGrantResult refused = registry.requestControl("session-1", "agent-b");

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

    @Test
    void shouldAllowNextClientAfterControlGrantRelease() {
        // Given
        AppMcpSessionRegistry registry = registryWithSession();

        // When
        registry.requestControl("session-1", "agent-a");
        McpControlGrantResult released = registry.releaseControl("session-1", "agent-a");
        McpControlGrantResult granted = registry.requestControl("session-1", "agent-b");

        // Then
        assertThat(released.reasonCode()).isEqualTo("RELEASED");
        assertThat(granted.granted()).isTrue();
        assertThat(granted.clientId()).isEqualTo("agent-b");
    }

    @Test
    void shouldSendNormalizedKeysThroughControlledSession() {
        // Given
        AppMcpSessionRegistry registry = registryWithSession();
        FakeTerminalInputTarget inputTarget = new FakeTerminalInputTarget();
        registry.updateTerminalInputTarget("session-1", inputTarget);
        registry.requestControl("session-1", "agent-a");

        // When
        McpTerminalInputResult result = registry.sendKeys("session-1", "agent-a", List.of("Ctrl+B", "t"));

        // Then
        assertThat(result.accepted()).isTrue();
        assertThat(result.reasonCode()).isEqualTo("SENT");
        assertThat(inputTarget.keyInputs).containsExactly(List.of("Ctrl+B", "t"));
    }

    @Test
    void shouldSubmitCommandWithTrailingCarriageReturn() {
        // Given
        AppMcpSessionRegistry registry = registryWithSession();
        FakeTerminalInputTarget inputTarget = new FakeTerminalInputTarget();
        registry.updateTerminalInputTarget("session-1", inputTarget);
        registry.requestControl("session-1", "agent-a");

        // When
        McpTerminalInputResult result = registry.runCommand("session-1", "agent-a", "uptime");

        // Then
        assertThat(result.accepted()).isTrue();
        assertThat(result.reasonCode()).isEqualTo("SUBMITTED_NO_COMPLETION_WAIT");
        assertThat(result.characterCount()).isEqualTo(6);
        assertThat(inputTarget.textInputs).containsExactly("uptime\r");
    }

    @Test
    void shouldNotAppendCarriageReturnWhenCommandAlreadyEndsWithLineBreak() {
        // Given
        AppMcpSessionRegistry registry = registryWithSession();
        FakeTerminalInputTarget inputTarget = new FakeTerminalInputTarget();
        registry.updateTerminalInputTarget("session-1", inputTarget);
        registry.requestControl("session-1", "agent-a");

        // When
        McpTerminalInputResult result = registry.runCommand("session-1", "agent-a", "pwd\n");

        // Then
        assertThat(result.accepted()).isTrue();
        assertThat(inputTarget.textInputs).containsExactly("pwd\n");
    }

    private AppMcpSessionRegistry registryWithSession() {
        AppMcpSessionRegistry registry = new AppMcpSessionRegistry(
                Clock.fixed(Instant.parse("2026-05-29T12:00:00Z"), ZoneOffset.UTC));
        registry.register("session-1", "profile-1", "prod", "prod.example.test", 22, "ops", true);
        return registry;
    }

    private static final class FakeTerminalInputTarget implements McpTerminalInputTarget {

        private final List<String> textInputs = new ArrayList<>();
        private final List<List<String>> keyInputs = new ArrayList<>();

        @Override
        public boolean sendMcpText(String text) {
            textInputs.add(text);
            return true;
        }

        @Override
        public boolean sendMcpKeys(List<String> keyNames) {
            keyInputs.add(keyNames);
            return true;
        }
    }
}
