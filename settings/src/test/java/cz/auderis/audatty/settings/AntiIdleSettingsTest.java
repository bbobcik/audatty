package cz.auderis.audatty.settings;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides anti idle settings test behavior for persisted settings code.
 */

class AntiIdleSettingsTest {

    /**
     * Coordinates the should normalize invalid interval and null sequence helper behavior for the surrounding workflow.
     */
    @Test
    void shouldDefaultToDisabledPolicy() {
        assertThat(AntiIdleSettings.disabled())
                .isEqualTo(new AntiIdleSettings(false, 300, ""));
    }

    @Test
    void shouldNormalizeInvalidIntervalAndNullSequence() {
        AntiIdleSettings settings = new AntiIdleSettings(true, 0, null);

        assertThat(settings.intervalSeconds()).isEqualTo(300);
        assertThat(settings.sequence()).isEmpty();
    }

}
