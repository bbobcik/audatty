package cz.auderis.audatty.terminal.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TerminalBufferTest {

    @ParameterizedTest
    @CsvSource(textBlock = """
            0, 0
            1, 1
            """)
    void shouldInitializeCellsAsBlank(int column, int row) {
        // Given / When
        TerminalBuffer buffer = new TerminalBuffer(new TerminalSize(2, 2));

        // Then
        assertThat(buffer.cellAt(column, row)).isEqualTo(TerminalCell.blank());
    }

    @Test
    void shouldStoreCellAtPosition() {
        // Given
        TerminalBuffer buffer = new TerminalBuffer(new TerminalSize(3, 2));

        // When
        buffer.put(2, 1, new TerminalCell('A'));

        // Then
        assertThat(buffer.cellAt(2, 1)).isEqualTo(new TerminalCell('A'));
    }

    @Test
    void shouldInitializeCellsWithCustomBlankStyle() {
        // Given
        TerminalTextStyle style = TerminalTextStyle.defaults()
                .withForeground(TerminalColor.indexed(2))
                .withBold(true);

        // When
        TerminalBuffer buffer = new TerminalBuffer(new TerminalSize(2, 1), style);

        // Then
        assertThat(buffer.cellAt(0, 0)).isEqualTo(TerminalCell.blank(style));
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
            0, 24
            80, 0
            """)
    void shouldRejectNonPositiveTerminalSize(int columns, int rows) {
        assertThatThrownBy(() -> new TerminalSize(columns, rows))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
