package cz.auderis.audatty.terminal.swing;

import cz.auderis.audatty.terminal.core.TerminalScreen;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.awt.Font;
import java.awt.FontMetrics;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides terminal mirror panel test behavior for Swing terminal code.
 */

class TerminalMirrorPanelTest {

    @ParameterizedTest
    @CsvSource(textBlock = """
            80, 24,  960, 540
            10,  2,  300, 120
            132, 43, 1280, 720
            """)
    void shouldChooseLargestFontThatFitsPhysicalTerminalSize(
            int columns,
            int rows,
            int width,
            int height
    ) {
        // Given
        TerminalMirrorPanel panel = new TerminalMirrorPanel(
                new TerminalScreen(new TerminalSize(columns, rows), 10),
                TerminalPanelPreferences.defaults());
        panel.setSize(width, height);

        // When
        int fontSize = panel.presentationFontSize();

        // Then
        assertThat(fontSize).isPositive();
        assertThat(fits(panel, fontSize, columns, rows, width, height)).isTrue();
        assertThat(fits(panel, fontSize + 1, columns, rows, width, height)).isFalse();
    }

    private static boolean fits(
            TerminalMirrorPanel panel,
            int fontSize,
            int columns,
            int rows,
            int width,
            int height
    ) {
        Font font = new Font(TerminalPanelPreferences.defaults()
                                                     .fontFamily(), Font.PLAIN, fontSize);
        FontMetrics metrics = panel.getFontMetrics(font);
        return columns * Math.max(1, metrics.charWidth('W')) <= width
                && rows * Math.max(1, metrics.getHeight()) <= height;
    }
}
