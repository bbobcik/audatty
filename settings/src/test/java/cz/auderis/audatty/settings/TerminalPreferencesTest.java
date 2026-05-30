package cz.auderis.audatty.settings;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Provides terminal preferences test behavior for persisted settings code.
 */

class TerminalPreferencesTest {

    private static Stream<Arguments> defaultingCases() {
        TerminalPreferences expected = new TerminalPreferences(
                "Monospaced",
                14,
                TerminalThemeName.DARK,
                CursorStyle.BLOCK,
                100,
                PastePolicy.CONFIRM_MULTILINE);
        return Stream.of(
                Arguments.of(null, 14, TerminalThemeName.DARK, CursorStyle.BLOCK, PastePolicy.CONFIRM_MULTILINE, expected),
                Arguments.of(" ", 14, TerminalThemeName.DARK, CursorStyle.BLOCK, PastePolicy.CONFIRM_MULTILINE, expected),
                Arguments.of("Monospaced", 0, TerminalThemeName.DARK, CursorStyle.BLOCK, PastePolicy.CONFIRM_MULTILINE, expected),
                Arguments.of("Monospaced", 14, null, CursorStyle.BLOCK, PastePolicy.CONFIRM_MULTILINE, expected),
                Arguments.of("Monospaced", 14, TerminalThemeName.DARK, null, PastePolicy.CONFIRM_MULTILINE, expected),
                Arguments.of("Monospaced", 14, TerminalThemeName.DARK, CursorStyle.BLOCK, null, expected));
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
}
