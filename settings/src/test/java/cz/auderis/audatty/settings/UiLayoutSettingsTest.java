package cz.auderis.audatty.settings;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies implicit GUI layout settings normalization.
 */
class UiLayoutSettingsTest {

    @ParameterizedTest
    @CsvSource(textBlock = """
            0, 0, 0, 1100, 720, 280
            -1, -1, -1, 1100, 720, 280
            1400, 900, 320, 1400, 900, 320
            """)
    void shouldNormalizeInvalidDimensions(
            int width,
            int height,
            int divider,
            int expectedWidth,
            int expectedHeight,
            int expectedDivider
    ) {
        // Given / When
        UiLayoutSettings settings = new UiLayoutSettings(width, height, divider, false, null, "");

        // Then
        assertThat(settings.mainWindowWidth()).isEqualTo(expectedWidth);
        assertThat(settings.mainWindowHeight()).isEqualTo(expectedHeight);
        assertThat(settings.connectionManagerDividerLocation()).isEqualTo(expectedDivider);
        assertThat(settings.expandedConnectionNodeKeys()).isEmpty();
        assertThat(settings.selectedConnectionNodeKey()).isEqualTo(UiLayoutSettings.APPLICATION_NODE_KEY);
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
            true, application, true
            false, group:internal:root, false
            """)
    void shouldPreserveExplicitTreeState(boolean rememberExpansion, String selectedKey, boolean expectedRememberExpansion) {
        // Given / When
        UiLayoutSettings settings = new UiLayoutSettings(
                1200,
                760,
                300,
                rememberExpansion,
                List.of("application", "group:internal:root"),
                selectedKey);

        // Then
        assertThat(settings.rememberConnectionTreeExpansion()).isEqualTo(expectedRememberExpansion);
        assertThat(settings.expandedConnectionNodeKeys()).containsExactly("application", "group:internal:root");
        assertThat(settings.selectedConnectionNodeKey()).isEqualTo(selectedKey);
    }
}
