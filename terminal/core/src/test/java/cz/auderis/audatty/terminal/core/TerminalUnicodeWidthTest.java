package cz.auderis.audatty.terminal.core;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides terminal unicode width test behavior for terminal core code.
 */

class TerminalUnicodeWidthTest {

    /**
     * Coordinates the should classify code point cell width helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource(textBlock = """
            0x41, 1
            0x0301, 0
            0x754C, 2
            0x1F680, 2
            0x00B7, 1
            """)
    void shouldClassifyCodePointCellWidth(String codePointText, int expectedWidth) {
        // Given
        int codePoint = Integer.decode(codePointText);

        // When
        int width = TerminalUnicodeWidth.cellWidth(codePoint);

        // Then
        assertThat(width).isEqualTo(expectedWidth);
    }

}
