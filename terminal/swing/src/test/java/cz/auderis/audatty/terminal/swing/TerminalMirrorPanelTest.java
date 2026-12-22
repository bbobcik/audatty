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
    @ValueSource(doubles = {1.25, 1.5, 2.0})
    void paintsAtNativePixelResolutionWithoutChangingTheSource(double scale) {
        var grid = new TerminalSize(43, 13);
        var screen = new TerminalScreen(grid, 20);
        for (char c : "status 1234 | sample".toCharArray()) screen.put(c);
        screen.moveCursorTo(42, 12);
        var prefs = TerminalPanelPreferences.defaults();
        var mirror = new TerminalMirrorPanel(screen, prefs);
        int width = (int) (400 * scale);
        int height = (int) (240 * scale);
        var scaled = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        var nativeImage = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (var image : new BufferedImage[]{scaled, nativeImage}) {
            var graphics = image.createGraphics();
            try {
                double factor = image == scaled ? scale : 1;
                graphics.scale(factor, factor);
                mirror.setSize((int) (width / factor), (int) (height / factor));
                mirror.paint(graphics);
            } finally {
                graphics.dispose();
            }
        }
        assertThat(screen.size()).isEqualTo(grid);
        var pixels = scaled.getRGB(0, 0, width, height, null, 0, width);
        // The translucent cursor is composited onto the background in the final row.
        assertThat(java.util.Arrays.stream(pixels, width * (height / 2), pixels.length)
                .anyMatch(rgb -> rgb != prefs.theme().background().getRGB()
                        && rgb != mirror.matteColor().getRGB())).isTrue();
        assertThat(java.util.Arrays.equals(pixels, nativeImage.getRGB(0, 0, width, height, null, 0, width))).isTrue();
    }

    @ParameterizedTest
    @CsvSource({"80,24", "132,43", "50,52"})
    void initialSizeMatchesACompleteGrid(int columns, int rows) {
        var mirror = new TerminalMirrorPanel(new TerminalScreen(new TerminalSize(columns, rows), 10),
                TerminalPanelPreferences.defaults());
        var limit = new java.awt.Dimension(1200, 740);
        var size = mirror.preferredGridSize(limit);
        assertThat(size.width).isLessThanOrEqualTo(limit.width);
        assertThat(size.height).isLessThanOrEqualTo(limit.height);
        mirror.setSize(size);
        var metrics = mirror.getFontMetrics(mirror.presentationFont());
        assertThat(size.width).isEqualTo(columns * metrics.charWidth('W'));
        assertThat(size.height).isEqualTo(rows * metrics.getHeight());
    }

    @ParameterizedTest
    @CsvSource({"900,300", "400,700", "640,480"})
    void centresTheGridOnAMatte(int width, int height) {
        var preferences = TerminalPanelPreferences.defaults();
        var mirror = new TerminalMirrorPanel(new TerminalScreen(new TerminalSize(20, 5), 4), preferences);
        mirror.setCursorVisible(false);
        mirror.setSize(width, height);
        var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        var graphics = image.createGraphics();
        try {
            mirror.paint(graphics);
        } finally {
            graphics.dispose();
        }
        var grid = mirror.fittedGridSize(new java.awt.Dimension(width, height));
        int left = (width - grid.width) / 2;
        int top = (height - grid.height) / 2;
        int matte = mirror.matteColor().getRGB();
        int background = preferences.theme().background().getRGB();
        assertThat(matte).isNotEqualTo(background);
        assertThat(image.getRGB(left, top)).isEqualTo(background);
        assertThat(image.getRGB(left + grid.width - 1, top + grid.height - 1)).isEqualTo(background);
        for (int[] outside : new int[][]{{left - 1, top}, {left, top - 1},
                {left + grid.width, top}, {left, top + grid.height}}) {
            if (outside[0] >= 0 && outside[0] < width && outside[1] >= 0 && outside[1] < height) {
                assertThat(image.getRGB(outside[0], outside[1])).isEqualTo(matte);
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"80,24,1600,500", "132,43,700,900", "80,24,960,540"})
    void fittedSizeKeepsTheSameFont(int columns, int rows, int width, int height) {
        var mirror = new TerminalMirrorPanel(new TerminalScreen(new TerminalSize(columns, rows), 10),
                TerminalPanelPreferences.defaults());
        mirror.setSize(width, height);
        int before = mirror.presentationFontSize();
        var fitted = mirror.fittedGridSize(mirror.getSize());
        mirror.setSize(fitted);
        assertThat(fitted.width).isLessThanOrEqualTo(width);
        assertThat(fitted.height).isLessThanOrEqualTo(height);
        assertThat(mirror.presentationFontSize()).isEqualTo(before);
        assertThat(mirror.fittedGridSize(fitted)).isEqualTo(fitted);
    }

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
