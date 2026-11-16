package cz.auderis.audatty.terminal.swing;

import cz.auderis.audatty.terminal.core.TerminalScreen;
import cz.auderis.audatty.terminal.core.TerminalSize;
import cz.auderis.audatty.terminal.core.TerminalTextMatch;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import javax.swing.JScrollBar;
import java.awt.Component;
import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.DataFlavor;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies scrollback viewing through the scrollbar, wheel, keyboard, and
 * selection paths of {@link TerminalPanel}.
 */
class TerminalPanelScrollbackTest {
    @ParameterizedTest
    @CsvSource({"0, LINE", "512, BLOCK"})
    void remembersTheSelectionAndCapturesBothModes(int modifiers, TerminalPanel.SelectionMode mode) {
        var fixture = new Fixture();
        fixture.output("abcdef\r\n123456");
        fixture.mouse(MouseEvent.MOUSE_PRESSED, 2, 0, modifiers);
        fixture.mouse(MouseEvent.MOUSE_RELEASED, 4, 1, modifiers);

        var capture = fixture.panel.captureSelectionModes();
        assertThat(capture.mode()).isEqualTo(mode);
        String newline = System.lineSeparator();
        assertThat(capture.captures().get(TerminalPanel.SelectionMode.LINE).plainText(false, false))
                .isEqualTo("cdef" + newline + "12345");
        assertThat(capture.captures().get(TerminalPanel.SelectionMode.BLOCK).plainText(false, false))
                .isEqualTo("cde" + newline + "345");

        fixture.panel.clearSelection();
        assertThat(fixture.panel.hasSelection()).isFalse();
        assertThat(fixture.panel.restorePreviousSelection()).isTrue();
        assertThat(fixture.panel.captureSelectionModes()).isEqualTo(capture);
        fixture.panel.clearSelection();
        fixture.output("\u001b[1;3HX");
        assertThat(fixture.panel.restorePreviousSelection()).isFalse();
        assertThat(fixture.panel.hasSelection()).isFalse();
    }

    private static final int ROWS = 3;
    private static final int SCROLLBACK_LIMIT = 50;

    @ParameterizedTest(name = "{0} notches -> offset {1}")
    @CsvSource(textBlock = """
            -1,  3
            -2,  6
            -10, 7
             1,  0
            """)
    void shouldScrollMainScreenWithWheel(int rotation, int expectedOffset) {
        // Given
        Fixture fixture = new Fixture();
        fixture.printLines(10);

        // When
        fixture.wheel(rotation, 0);

        // Then
        assertThat(fixture.panel.scrollOffset()).isEqualTo(expectedOffset);
        assertThat(fixture.emittedText()).isEmpty();
    }

    @Test
    void shouldShowHistoryInVisibleTextWhenScrolled() {
        // Given
        Fixture fixture = new Fixture();
        fixture.printLines(10);

        // When
        fixture.panel.scrollViewBy(5);

        // Then
        assertThat(fixture.panel.visibleText()
                                .lines()
                                .toList()).containsExactly("line03", "line04", "line05");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(textBlock = """
            shift-page-up,              33, 2
            shift-page-up-then-down,    34, 0
            """)
    void shouldPageScrollbackWithShiftPageKeys(String scenario, int keyCodes, int expectedOffset) {
        // Given
        Fixture fixture = new Fixture();
        fixture.printLines(10);

        // When
        fixture.pressShift(KeyEvent.VK_PAGE_UP);
        if (keyCodes == 34) {
            fixture.pressShift(KeyEvent.VK_PAGE_DOWN);
        }

        // Then
        assertThat(fixture.panel.scrollOffset()).isEqualTo(expectedOffset);
        assertThat(fixture.emittedText()).isEmpty();
    }

    @Test
    void shouldReturnToBottomWhenUserTypes() {
        // Given
        Fixture fixture = new Fixture();
        fixture.printLines(10);
        fixture.panel.scrollViewBy(4);

        // When
        fixture.panel.dispatchKeyEvent(new KeyEvent(fixture.panel, KeyEvent.KEY_TYPED, 0L, 0, KeyEvent.VK_UNDEFINED, 'x'));

        // Then
        assertThat(fixture.panel.scrollOffset()).isZero();
        assertThat(fixture.emittedText()).isEqualTo("x");
    }

    @ParameterizedTest(name = "start offset {0}")
    @CsvSource(textBlock = """
            0, 0
            4, 8
            """)
    void shouldKeepScrolledViewAnchoredWhileOutputArrives(int startOffset, int expectedOffset) {
        // Given
        Fixture fixture = new Fixture();
        fixture.printLines(10);
        fixture.panel.scrollViewBy(startOffset);
        String before = fixture.panel.visibleText();

        // When
        fixture.output("more1\r\nmore2\r\nmore3\r\n");

        // Then
        assertThat(fixture.panel.scrollOffset()).isEqualTo(expectedOffset);
        if (startOffset > 0) {
            assertThat(fixture.panel.visibleText()).isEqualTo(before);
        } else {
            assertThat(fixture.panel.visibleText()).contains("more3");
        }
    }

    @Test
    void shouldSynchronizeScrollBarInBothDirections() {
        // Given
        Fixture fixture = new Fixture();
        fixture.printLines(10);
        JScrollBar scrollBar = fixture.scrollBar();

        // When
        fixture.panel.scrollViewBy(2);
        int valueAfterScroll = scrollBar.getValue();
        scrollBar.setValue(1);

        // Then
        assertThat(scrollBar.getMaximum()).isEqualTo(7 + ROWS);
        assertThat(valueAfterScroll).isEqualTo(5);
        assertThat(fixture.panel.scrollOffset()).isEqualTo(6);
    }

    @Test
    void shouldSelectAndCopyTextInScrolledView() {
        // Given
        Fixture fixture = new Fixture();
        fixture.printLines(10);
        fixture.panel.scrollViewBy(7);

        // When
        fixture.mouse(MouseEvent.MOUSE_PRESSED, 0, 0);
        fixture.mouse(MouseEvent.MOUSE_RELEASED, 5, 1);

        // Then
        assertThat(fixture.panel.selectedText()
                                .lines()
                                .toList()).containsExactly("line01", "line02");
    }

    @Test
    void shouldCopySelectionAndRoutePasteFromPrivateClipboard() throws Exception {
        Fixture fixture = new Fixture();
        Clipboard clipboard = new Clipboard("synthetic acceptance");
        fixture.panel.useClipboard(clipboard);
        fixture.printLines(10);
        fixture.panel.scrollViewBy(7);
        fixture.mouse(MouseEvent.MOUSE_PRESSED, 0, 0);
        fixture.mouse(MouseEvent.MOUSE_RELEASED, 5, 0);

        fixture.panel.copyVisibleTextToClipboard();
        assertThat(clipboard.getData(DataFlavor.stringFlavor)).isEqualTo("line01");
        fixture.panel.pasteClipboardText();
        assertThat(fixture.emittedText()).isEqualTo("line01");
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
            2, '',                 true,  5, line03
            7, '',                 true,  0, line08
            2, '\u001B[?1049h',   false,  0, ''
            """)
    void shouldRevealAndSelectAMatchWithoutSendingInput(
            long row, String mode, boolean revealed, int offset, String selection
    ) {
        Fixture fixture = new Fixture();
        fixture.printLines(10);
        fixture.output(mode);

        assertThat(fixture.panel.revealTextMatch(new TerminalTextMatch(row, 0, 5))).isEqualTo(revealed);
        assertThat(fixture.panel.scrollOffset()).isEqualTo(offset);
        assertThat(fixture.panel.selectedText()).isEqualTo(selection);
        assertThat(fixture.emittedText()).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(textBlock = """
            normal cursor keys,      '',          ESC[A
            application cursor keys, '\u001B[?1h', ESCOA
            alternate scroll off,    '\u001B[?1007l', ''
            """)
    void shouldSendCursorKeysForWheelInAlternateScreen(String scenario, String modes, String expectedPerLine) {
        // Given
        Fixture fixture = new Fixture();
        fixture.output("\u001B[?1049h" + modes);

        // When
        fixture.wheel(-1, 0);

        // Then
        String expected = expectedPerLine.replace("ESC", "\u001B")
                                         .repeat(3);
        assertThat(fixture.emittedText()).isEqualTo(expected);
        assertThat(fixture.panel.scrollOffset()).isZero();
    }

    @Test
    void shouldReportWheelToApplicationWhenMouseTrackingIsOn() {
        // Given
        Fixture fixture = new Fixture();
        fixture.printLines(10);
        fixture.output("\u001B[?1000h\u001B[?1006h");

        // When
        fixture.wheel(-1, 0);

        // Then
        assertThat(fixture.panel.scrollOffset()).isZero();
        assertThat(fixture.emittedText()).startsWith("\u001B[<64;");
    }

    private static final class Fixture {

        private final TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, ROWS), SCROLLBACK_LIMIT));
        private final ByteArrayOutputStream emitted = new ByteArrayOutputStream();

        Fixture() {
            panel.addInputListener(emitted::writeBytes);
        }

        void printLines(int count) {
            output(IntStream.rangeClosed(1, count)
                            .mapToObj(index -> String.format("line%02d", index))
                            .collect(Collectors.joining("\r\n")));
        }

        void output(String text) {
            panel.acceptOutput(text.getBytes(StandardCharsets.UTF_8));
        }

        void wheel(int rotation, int modifiers) {
            MouseWheelEvent event = new MouseWheelEvent(panel, MouseEvent.MOUSE_WHEEL, 0L, modifiers, 1, 1, 0, false,
                    MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, rotation);
            Arrays.stream(panel.getMouseWheelListeners())
                  .forEach(listener -> listener.mouseWheelMoved(event));
        }

        void pressShift(int keyCode) {
            panel.dispatchKeyEvent(new KeyEvent(panel, KeyEvent.KEY_PRESSED, 0L, KeyEvent.SHIFT_DOWN_MASK, keyCode, KeyEvent.CHAR_UNDEFINED));
        }

        void mouse(int id, int column, int row) {
            mouse(id, column, row, 0);
        }

        void mouse(int id, int column, int row, int modifiers) {
            int x = column * cellWidth() + 1;
            int y = row * cellHeight() + 1;
            MouseEvent event = new MouseEvent(panel, id, 0L, modifiers, x, y, 1, false, MouseEvent.BUTTON1);
            for (java.awt.event.MouseListener listener : panel.getMouseListeners()) {
                if (id == MouseEvent.MOUSE_PRESSED) {
                    listener.mousePressed(event);
                } else {
                    listener.mouseReleased(event);
                }
            }
        }

        private int cellWidth() {
            return Math.max(1, panel.getFontMetrics(panel.getFont())
                                    .charWidth('W'));
        }

        private int cellHeight() {
            return Math.max(1, panel.getFontMetrics(panel.getFont())
                                    .getHeight());
        }

        JScrollBar scrollBar() {
            for (Component component : panel.getComponents()) {
                if (component instanceof JScrollBar bar) {
                    return bar;
                }
            }
            throw new IllegalStateException("Terminal panel has no scrollbar");
        }

        String emittedText() {
            return emitted.toString(StandardCharsets.UTF_8);
        }
    }
}
