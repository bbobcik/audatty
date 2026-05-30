package cz.auderis.audatty.ssh;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Provides ssh port forwarding rule test behavior for SSH transport code.
 */

class SshPortForwardingRuleTest {

    /**
     * Coordinates the should normalize dynamic forwarding target helper behavior for the surrounding workflow.
     */
    @Test
    void shouldNormalizeDynamicForwardingTarget() {
        SshPortForwardingRule rule = new SshPortForwardingRule(
                "socks",
                SshPortForwardingKind.DYNAMIC,
                true,
                "127.0.0.1",
                1080,
                "ignored",
                22);

        assertThat(rule.targetHost()).isEmpty();
        assertThat(rule.targetPort()).isZero();
    }

    @Test
    void shouldRejectInvalidBindPort() {
        assertThatThrownBy(() -> new SshPortForwardingRule("bad", SshPortForwardingKind.LOCAL, true, "127.0.0.1", 0, "target", 80))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("bind port");
    }

}
