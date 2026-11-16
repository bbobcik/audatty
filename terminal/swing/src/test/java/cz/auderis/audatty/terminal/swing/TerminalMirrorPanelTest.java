package cz.auderis.audatty.terminal.swing;

import cz.auderis.audatty.terminal.core.TerminalScreen;
import cz.auderis.audatty.terminal.core.TerminalSize;
import cz.auderis.audatty.terminal.core.TerminalTextStyle;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.image.BufferedImage;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides terminal mirror panel test behavior for Swing terminal code.
 */

class TerminalMirrorPanelTest {
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void blockCursorPaintsItsCenterOnlyWithKeyboardFocus(boolean focused) {
        var preferences = TerminalPanelPreferences.defaults();
        var screen = new TerminalScreen(new TerminalSize(4, 2), 4);
        var image = new BufferedImage(100, 80, BufferedImage.TYPE_INT_RGB);
        var graphics = image.createGraphics();
        try {
            Font font = preferences.font();
            TerminalScreenPainter.paint(graphics, screen, preferences, font, 100, 80, null, true, focused, 0);
            var metrics = graphics.getFontMetrics(font);
            int edge = TerminalScreenPainter.contentInset(preferences);
            graphics.setColor(preferences.theme().background());
            graphics.fillRect(0, 0, 1, 1);
            graphics.setColor(preferences.theme().cursor());
            graphics.fillRect(0, 0, 1, 1);
            int cursorOnBackground = image.getRGB(0, 0);
            assertThat(image.getRGB(edge, edge)).isEqualTo(cursorOnBackground);
            assertThat(image.getRGB(edge + metrics.charWidth('W') / 2, edge + metrics.getHeight() / 2))
                    .isEqualTo(focused ? cursorOnBackground : preferences.theme().background().getRGB());
        } finally {
            graphics.dispose();
        }
    }
    @ParameterizedTest
    @CsvSource({"true,true,false", "false,true,true", "false,false,false"})
    void usesTheFallbackOnlyWhenItCoversAMissingCell(boolean primaryCovers, boolean fallbackCovers, boolean useFallback) {
        Font primary = fontWithCoverage(primaryCovers);
        Font fallback = fontWithCoverage(fallbackCovers);
        assertThat(TerminalScreenPainter.fontForText(primary, fallback, TerminalTextStyle.defaults(), "漢"))
                .isSameAs(useFallback ? fallback : primary);
    }

    private static Font fontWithCoverage(boolean covers) {
        return new Font(Font.MONOSPACED, Font.PLAIN, 14) {
            @Override public int canDisplayUpTo(String text) { return covers ? -1 : 0; }
        };
    }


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

    @ParameterizedTest
    @CsvSource(textBlock = """
            Monospaced.plain,  Monospaced.bold
            Monospaced.italic, Monospaced.bolditalic
            Monospaced.bold,   Monospaced.bold
            """)
    void shouldPreserveChosenFaceInMirrorAndApplyBoldPerCell(String face, String boldFace) {
        var settings = TerminalPanelPreferences.defaults();
        var choice = new TerminalPanelPreferences(settings.fontFamily(), settings.fontSize(), settings.theme(),
                settings.cursorStyle(), settings.fontRendering(), settings.pastePolicy(),
                null, 0, null, 0, 0, new Font(face, Font.PLAIN, settings.fontSize()));
        var mirror = new TerminalMirrorPanel(new TerminalScreen(new TerminalSize(10, 2), 10), choice);
        mirror.setSize(300, 120);

        Font font = mirror.presentationFont();
        assertThat(font.getFontName(Locale.ROOT)).isEqualTo(face);
        assertThat(TerminalScreenPainter.fontFor(font, TerminalTextStyle.defaults())).isSameAs(font);
        assertThat(TerminalScreenPainter.fontFor(font, TerminalTextStyle.defaults().withBold(true))
                .getFontName(Locale.ROOT)).isEqualTo(boldFace);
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
