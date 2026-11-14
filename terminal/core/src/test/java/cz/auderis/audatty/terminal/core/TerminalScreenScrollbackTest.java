package cz.auderis.audatty.terminal.core;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.charset.StandardCharsets;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies absolute line addressing across scrollback and the visible screen.
 */
class TerminalScreenScrollbackTest {

    @ParameterizedTest(name = "{0} lines, limit {1}")
    @CsvSource(textBlock = """
            10, 50, 7, 7, line01
            10,  4, 7, 4, line04
             2, 50, 0, 0, line01
            """)
    void shouldAddressScrollbackAndScreenByAbsoluteLine(
            int lines,
            int scrollbackLimit,
            long expectedScrolled,
            int expectedRetained,
            String expectedFirstRetained
    ) {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(8, 3), scrollbackLimit);
        TerminalParser parser = new TerminalParser(screen);

        // When
        parser.accept(IntStream.rangeClosed(1, lines)
                               .mapToObj(index -> String.format("line%02d", index))
                               .collect(Collectors.joining("\r\n"))
                               .getBytes(StandardCharsets.UTF_8));

        // Then
        assertThat(screen.scrolledLineCount()).isEqualTo(expectedScrolled);
        assertThat(screen.scrollbackSize()).isEqualTo(expectedRetained);
        long first = screen.scrolledLineCount() - screen.scrollbackSize();
        assertThat(screen.absoluteLineText(first, 0, 7)
                         .stripTrailing()).isEqualTo(expectedFirstRetained);
        assertThat(screen.absoluteLineText(screen.scrolledLineCount(), 0, 7)).isEqualTo(screen.lineText(0));
        assertThat(screen.viewCellAt(0, 0, 0)).isEqualTo(screen.cellAt(0, 0));
        assertThat(screen.lineCellAt(0, first - 1)
                         .text()).isEqualTo(" ");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(textBlock = """
            '',               true
            '\u001B[?1007l',  false
            '\u001B[?1007l\u001B[?1007h', true
            """)
    void shouldTrackAlternateScrollMode(String output, boolean expectedEnabled) {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(8, 3), 10);

        // When
        new TerminalParser(screen).accept(output.getBytes(StandardCharsets.UTF_8));

        // Then
        assertThat(screen.alternateScrollMode()).isEqualTo(expectedEnabled);
    }
}
