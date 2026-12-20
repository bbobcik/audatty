package cz.auderis.audatty.settings;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Provides terminal preferences test behavior for persisted settings code.
 */

class TerminalPreferencesTest {
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"0,1000", "999,1000", "1000,1000", "9999,9999", "10000,10000", "200000,200000"})
    void enforcesTheScrollbackMinimumAtApplicationAndInheritedScopes(int configured, int expected) {
        var defaults = TerminalPreferences.defaults();
        assertThat(defaults.scrollbackSize()).isEqualTo(10_000);
        assertThat(defaults.withScrollbackSize(configured).scrollbackSize()).isEqualTo(expected);
        var override = InheritableTerminalPreferences.empty().withTerminalInput(configured, null);
        assertThat(override.scrollbackSize()).isEqualTo(expected);
        assertThat(override.applyTo(defaults).scrollbackSize()).isEqualTo(expected);
    }


    private static Stream<Arguments> defaultingCases() {
        TerminalPreferences expected = new TerminalPreferences(
                TerminalPreferences.DEFAULT_FONT_FAMILY,
                14,
                TerminalThemeName.DARK,
                CursorStyle.BLOCK,
                100,
                PastePolicy.CONFIRM_MULTILINE);
        return Stream.of(
                Arguments.of(null, 14, TerminalThemeName.DARK, CursorStyle.BLOCK, PastePolicy.CONFIRM_MULTILINE, expected),
                Arguments.of(" ", 14, TerminalThemeName.DARK, CursorStyle.BLOCK, PastePolicy.CONFIRM_MULTILINE, expected),
                Arguments.of(expected.fontFamily(), 0, TerminalThemeName.DARK, CursorStyle.BLOCK, PastePolicy.CONFIRM_MULTILINE, expected),
                Arguments.of(expected.fontFamily(), 14, null, CursorStyle.BLOCK, PastePolicy.CONFIRM_MULTILINE, expected),
                Arguments.of(expected.fontFamily(), 14, TerminalThemeName.DARK, null, PastePolicy.CONFIRM_MULTILINE, expected),
                Arguments.of(expected.fontFamily(), 14, TerminalThemeName.DARK, CursorStyle.BLOCK, null, expected));
    }

    private static Stream<Arguments> invalidScrollbackSizes() {
        return Stream.of(Arguments.of(-1), Arguments.of(Integer.MIN_VALUE));
    }

    @ParameterizedTest
    @MethodSource("defaultingCases")
    void shouldDefaultMissingOrInvalidOptionalValues(
            String fontFamily,
            int fontSize,
            TerminalThemeName theme,
            CursorStyle cursorStyle,
            PastePolicy pastePolicy,
            TerminalPreferences expected
    ) {
        // When
        TerminalPreferences preferences = new TerminalPreferences(fontFamily, fontSize, theme, cursorStyle, 100, pastePolicy);

        // Then
        assertThat(preferences).isEqualTo(expected);
    }

    /**
     * Coordinates the defaulting cases helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @MethodSource("invalidScrollbackSizes")
    void shouldRejectNegativeScrollback(int scrollbackSize) {
        assertThatThrownBy(() -> new TerminalPreferences("Monospaced", 14, TerminalThemeName.DARK, CursorStyle.BLOCK, scrollbackSize, PastePolicy.CONFIRM_MULTILINE))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Scrollback size must not be negative");
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
            ,              ,                 'Monospaced', 'Monospaced Bold'
            'Courier New', ,                 'Courier New',
            'Courier New', 'Courier New Italic', 'Courier New', 'Courier New Italic'
            """)
    void shouldInheritFaceWithItsFamily(String family, String face, String expectedFamily, String expectedFace) {
        var ancestor = new TerminalPreferences("Monospaced", 14, TerminalThemeName.DARK, CursorStyle.BLOCK,
                FontRenderingMode.ANTIALIAS, 100, PastePolicy.CONFIRM_MULTILINE,
                null, null, null, null, null, 4, "Monospaced Bold");
        var overrides = new InheritableTerminalPreferences(family, 16, null, null, null, null, null,
                null, null, null, null, null, face);

        TerminalPreferences resolved = overrides.applyTo(ancestor).withScrollbackSize(200);

        assertThat(resolved.fontFamily()).isEqualTo(expectedFamily);
        assertThat(resolved.fontFace()).isEqualTo(expectedFace);
        assertThat(resolved.fontSize()).isEqualTo(16);
    }
}
