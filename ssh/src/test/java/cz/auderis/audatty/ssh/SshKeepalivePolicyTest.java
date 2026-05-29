package cz.auderis.audatty.ssh;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SshKeepalivePolicyTest {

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
