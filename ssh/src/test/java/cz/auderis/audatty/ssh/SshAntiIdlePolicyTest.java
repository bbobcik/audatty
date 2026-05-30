package cz.auderis.audatty.ssh;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Provides ssh anti idle policy test behavior for SSH transport code.
 */

class SshAntiIdlePolicyTest {

    /**
     * Coordinates the should reject missing or non positive interval helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @NullSource
    @ValueSource(longs = { 0, -1 })
    void shouldRejectMissingOrNonPositiveInterval(Long seconds) {
        Duration interval = seconds == null ? null : Duration.ofSeconds(seconds);

        assertThatThrownBy(() -> new SshAntiIdlePolicy(true, interval, " "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("interval");
    }

    @Test
    void shouldEmitOnlyWhenEnabledAndSequenceIsNotEmpty() {
        assertThat(new SshAntiIdlePolicy(true, Duration.ofSeconds(1), " ").canEmit()).isTrue();
        assertThat(new SshAntiIdlePolicy(true, Duration.ofSeconds(1), "").canEmit()).isFalse();
        assertThat(new SshAntiIdlePolicy(false, Duration.ofSeconds(1), " ").canEmit()).isFalse();
    }

    @Test
    void shouldEncodeConfiguredSequenceAsUtf8() {
        assertThat(new SshAntiIdlePolicy(true, Duration.ofSeconds(1), "ž").encodedSequence())
                .containsExactly((byte) 0xC5, (byte) 0xBE);
    }

}
