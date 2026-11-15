package cz.auderis.audatty.settings;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies implicit GUI layout settings normalization.
 */
class UiLayoutSettingsTest {

    @Test
    void shouldReadLegacyLayoutAndPreserveTheChromeToRestore() throws Exception {
        var json = new SettingsJsonMapper().objectMapper();
        var legacy = json.readValue("""
                {"mainWindowWidth":1100,"mainWindowHeight":720,"connectionManagerDividerLocation":280}
                """, UiLayoutSettings.class);
        assertThat(legacy.chromeVisibility()).isEqualTo(new UiLayoutSettings.ChromeVisibility(true, true));
        assertThat(legacy.chromeBeforeCompact()).isNull();
        var compact = legacy.withChrome(new UiLayoutSettings.ChromeVisibility(false, false), legacy.chromeVisibility())
                .withShowFirstOpenSshAliasOnly(true);
        var restored = json.readValue(json.writeValueAsBytes(compact), UiLayoutSettings.class);
        assertThat(restored).isEqualTo(compact);
        assertThat(restored.connectionManagerDividerLocation()).isEqualTo(280);
    }

    @ParameterizedTest
    @CsvSource({"true", "false"})
    void shouldIgnoreTheFormerEditingToolbarSettingWhenReadingSavedLayouts(boolean editingToolbar) throws Exception {
        var json = new SettingsJsonMapper().objectMapper();
        UiLayoutSettings.ChromeVisibility chrome = json.readerFor(UiLayoutSettings.ChromeVisibility.class)
                .with(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .readValue("""
                        {"manager":false,"editingToolbar":%s,"detailedStatus":true}
                        """.formatted(editingToolbar));
        assertThat(chrome).isEqualTo(new UiLayoutSettings.ChromeVisibility(false, true));
        assertThat(json.writeValueAsString(chrome)).doesNotContain("editingToolbar");
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
            0, 0, 0, 1100, 720, 246
            -1, -1, -1, 1100, 720, 246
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
