package cz.auderis.audatty.terminal.core;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class TerminalUnicodeWidthTest {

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
