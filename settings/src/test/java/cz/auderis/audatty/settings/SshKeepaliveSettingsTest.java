package cz.auderis.audatty.settings;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides ssh keepalive settings test behavior for persisted settings code.
 */

class SshKeepaliveSettingsTest {

    @Test
    void shouldDefaultToDisabledPolicy() {
        assertThat(SshKeepaliveSettings.disabled())
                .isEqualTo(new SshKeepaliveSettings(false, 60));
    }

    @Test
    void shouldNormalizeInvalidInterval() {
        assertThat(new SshKeepaliveSettings(true, 0).intervalSeconds()).isEqualTo(60);
    }

}
