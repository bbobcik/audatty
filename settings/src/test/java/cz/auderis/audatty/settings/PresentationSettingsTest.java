package cz.auderis.audatty.settings;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Provides presentation settings test behavior for persisted settings code.
 */

class PresentationSettingsTest {

    /**
     * Coordinates the should normalize missing font settings helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource(textBlock = """
            ,   0,  Monospaced, 28
             ' ', -1, Monospaced, 28
            Consolas, 18, Consolas, 18
            """)
    void shouldNormalizeMissingFontSettings(String fontFamily, int fontSize, String expectedFamily, int expectedSize) {
        // When
        PresentationSettings settings = new PresentationSettings(fontFamily, fontSize, null, null, false);

        // Then
        assertThat(settings.titleFontFamily()).isEqualTo(expectedFamily);
        assertThat(settings.titleFontSize()).isEqualTo(expectedSize);
    }

    @ParameterizedTest
    @CsvSource({
            "red, ",
            " , blue"
    })
    void shouldRejectInvalidColors(String foreground, String background) {
        assertThatThrownBy(() -> new PresentationSettings("Monospaced", 28, foreground, background, false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("#RRGGBB");
    }
}
