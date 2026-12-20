package cz.auderis.audatty.ssh;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Provides ssh keepalive policy test behavior for SSH transport code.
 */

class SshKeepalivePolicyTest {
    @ParameterizedTest
    @CsvSource({"false,60,14400", "false,300,14400", "true,1,1", "true,60,60",
            "true,14400,14400", "true,86400,86400"})
    void resolvesShellIntervalWithoutChangingStoredValue(boolean enabled, long seconds, long expected) {
        var policy = new SshKeepalivePolicy(enabled, Duration.ofSeconds(seconds));
        assertThat(policy.effectiveShellInterval()).isEqualTo(Duration.ofSeconds(expected));
        assertThat(policy.interval()).isEqualTo(Duration.ofSeconds(seconds));
    }

    /**
     * Coordinates the should reject missing or non positive interval helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @NullSource
    @ValueSource(longs = { 0, -1 })
    void shouldRejectMissingOrNonPositiveInterval(Long seconds) {
        Duration interval = seconds == null ? null : Duration.ofSeconds(seconds);

        assertThatThrownBy(() -> new SshKeepalivePolicy(true, interval))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("interval");
    }

}
