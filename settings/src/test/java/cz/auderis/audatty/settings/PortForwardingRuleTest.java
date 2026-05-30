package cz.auderis.audatty.settings;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Provides port forwarding rule test behavior for persisted settings code.
 */

class PortForwardingRuleTest {

    /**
     * Coordinates the should require target for explicit forwarding helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource(textBlock = """
            LOCAL,      target.example.test, 443
            REMOTE,     127.0.0.1,           8080
            """)
    void shouldRequireTargetForExplicitForwarding(PortForwardingKind kind, String targetHost, int targetPort) {
        PortForwardingRule rule = new PortForwardingRule("", "rule", kind, true, "", 9000, targetHost, targetPort);

        assertThat(rule.bindHost()).isEqualTo("127.0.0.1");
        assertThat(rule.id()).isNotBlank();
    }

    /**
     * Coordinates the should ignore target for dynamic forwarding helper behavior for the surrounding workflow.
     */
    @Test
    void shouldIgnoreTargetForDynamicForwarding() {
        PortForwardingRule rule = new PortForwardingRule("", "socks", PortForwardingKind.DYNAMIC, true, "127.0.0.1", 1080, "ignored", 22);

        assertThat(rule.targetHost()).isEmpty();
        assertThat(rule.targetPort()).isZero();
    }

    @Test
    void shouldRejectMissingTargetForExplicitForwarding() {
        assertThatThrownBy(() -> new PortForwardingRule("", "bad", PortForwardingKind.LOCAL, true, "127.0.0.1", 8080, "", 80))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("target host");
    }

}
