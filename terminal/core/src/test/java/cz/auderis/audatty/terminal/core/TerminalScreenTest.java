package cz.auderis.audatty.terminal.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides terminal screen test behavior for terminal core code.
 */

class TerminalScreenTest {

    /**
     * Coordinates the should write printable characters at cursor helper behavior for the surrounding workflow.
     */
    @Test
    void shouldWritePrintableCharactersAtCursor() {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(4, 2), 10);

        // When
        screen.put('A');
        screen.put('B');

        // Then
        assertThat(screen.lineText(0)).isEqualTo("AB  ");
        assertThat(screen.cursor()).isEqualTo(new TerminalCursor(2, 0, true));
    }

    /**
     * Coordinates the should delay wrap until next printable character helper behavior for the surrounding workflow.
     */
    @Test
    void shouldDelayWrapUntilNextPrintableCharacter() {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(3, 2), 10);

        // When
        screen.put('A');
        screen.put('B');
        screen.put('C');
        screen.put('D');

        // Then
        assertThat(screen.lineText(0)).isEqualTo("ABC");
        assertThat(screen.lineText(1)).isEqualTo("D  ");
        assertThat(screen.cursor()).isEqualTo(new TerminalCursor(1, 1, true));
    }

    /**
     * Coordinates the should move cursor for control operations helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource(textBlock = """
            CR, 0, 0
            BS, 1, 0
            LF, 2, 1
            TAB, 7, 0
            """)
    void shouldMoveCursorForControlOperations(String operation, int expectedColumn, int expectedRow) {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(8, 3), 10);
        screen.put('A');
        screen.put('B');

        // When
        switch (operation) {
            case "CR" -> screen.carriageReturn();
            case "BS" -> screen.backspace();
            case "LF" -> screen.lineFeed();
            case "TAB" -> screen.tab();
            default -> throw new IllegalArgumentException(operation);
        }

        // Then
        assertThat(screen.cursor()).isEqualTo(new TerminalCursor(expectedColumn, expectedRow, true));
    }

    /**
     * Coordinates the should scroll at bottom row and retain scrollback helper behavior for the surrounding workflow.
     */
    @Test
    void shouldScrollAtBottomRowAndRetainScrollback() {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(3, 2), 2);

        // When
        writeLine(screen, "abc");
        writeLine(screen, "def");
        writeLine(screen, "ghi");

        // Then
        assertThat(screen.scrollback()).hasSize(2);
        assertThat(textOf(screen.scrollback()
                                .getFirst())).isEqualTo("abc");
        assertThat(textOf(screen.scrollback()
                                .getLast())).isEqualTo("def");
        assertThat(screen.lineText(0)).isEqualTo("ghi");
    }

    /**
     * Writes the write line data to the current target.
     */
    private static void writeLine(TerminalScreen screen, String text) {
        text.chars()
            .mapToObj(character -> (char) character)
            .forEach(screen::put);
        screen.lineFeed();
        screen.carriageReturn();
    }

    /**
     * Coordinates the text of helper behavior for the surrounding workflow.
     */
    private static String textOf(Iterable<TerminalCell> cells) {
        StringBuilder result = new StringBuilder();
        cells.forEach(cell -> {
            if (cell.width() > 0) {
                result.append(cell.text());
            }
        });
        return result.toString();
    }

    /**
     * Coordinates the should resize by preserving visible cells and clamping cursor helper behavior for the surrounding workflow.
     */
    @Test
    void shouldResizeByPreservingVisibleCellsAndClampingCursor() {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(4, 2), 10);
        screen.put('A');
        screen.moveCursorTo(3, 1);
        screen.put('Z');

        // When
        screen.resize(new TerminalSize(2, 1));

        // Then
        assertThat(screen.size()).isEqualTo(new TerminalSize(2, 1));
        assertThat(screen.lineText(0)).isEqualTo("A ");
        assertThat(screen.cursor()).isEqualTo(new TerminalCursor(1, 0, true));
    }

    /**
     * Coordinates the should use current style for written and cleared cells helper behavior for the surrounding workflow.
     */
    @Test
    void shouldUseCurrentStyleForWrittenAndClearedCells() {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(3, 1), 10);
        TerminalTextStyle style = TerminalTextStyle.defaults()
                                                   .withForeground(TerminalColor.indexed(4));
        screen.setCurrentStyle(style);

        // When
        screen.put('A');
        screen.clearLineFromCursor();

        // Then
        assertThat(screen.cellAt(0, 0)).isEqualTo(new TerminalCell('A', style));
        assertThat(screen.cellAt(1, 0)).isEqualTo(TerminalCell.blank(style));
    }

    /**
     * Coordinates the should combine marks with previous cell helper behavior for the surrounding workflow.
     */
    @Test
    void shouldCombineMarksWithPreviousCell() {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(4, 1), 10);

        // When
        "e\u0301x".codePoints()
                  .forEach(screen::putCodePoint);

        // Then
        assertThat(screen.lineText(0)).isEqualTo("e\u0301x  ");
        assertThat(screen.cursor()).isEqualTo(new TerminalCursor(2, 0, true));
        assertThat(screen.cellAt(0, 0)
                         .width()).isOne();
    }

    /**
     * Coordinates the should reserve continuation cell for wide characters helper behavior for the surrounding workflow.
     */
    @Test
    void shouldReserveContinuationCellForWideCharacters() {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(4, 1), 10);

        // When
        "A界B".codePoints()
              .forEach(screen::putCodePoint);

        // Then
        assertThat(screen.lineText(0)).isEqualTo("A界B");
        assertThat(screen.cellAt(1, 0)
                         .width()).isEqualTo(2);
        assertThat(screen.cellAt(2, 0)
                         .width()).isZero();
        assertThat(screen.cursor()).isEqualTo(new TerminalCursor(3, 0, true));
    }

    /**
     * Coordinates the should erase characters from cursor without moving cursor helper behavior for the surrounding workflow.
     */
    @Test
    void shouldEraseCharactersFromCursorWithoutMovingCursor() {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(5, 1), 10);
        "abcde".chars()
               .mapToObj(character -> (char) character)
               .forEach(screen::put);
        screen.moveCursorTo(1, 0);

        // When
        screen.eraseCharacters(3);

        // Then
        assertThat(screen.lineText(0)).isEqualTo("a   e");
        assertThat(screen.cursor()).isEqualTo(new TerminalCursor(1, 0, true));
    }
}
