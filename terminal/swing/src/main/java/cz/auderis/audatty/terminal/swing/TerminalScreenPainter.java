package cz.auderis.audatty.terminal.swing;

import cz.auderis.audatty.terminal.core.TerminalCell;
import cz.auderis.audatty.terminal.core.TerminalColor;
import cz.auderis.audatty.terminal.core.TerminalCursor;
import cz.auderis.audatty.terminal.core.TerminalCursorShape;
import cz.auderis.audatty.terminal.core.TerminalScreen;
import cz.auderis.audatty.terminal.core.TerminalTextStyle;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Stroke;
import cz.auderis.audatty.terminal.core.TerminalUnderlineStyle;

/**
 * Package-private renderer that paints a {@link TerminalScreen} into a Swing
 * graphics context.
 * <p>
 * {@link TerminalPanel} owns event handling and repaint scheduling; this helper
 * only translates terminal cells, styles, cursor state, tint, border, and
 * selection into pixels.
 * Painting happens in layers: cell backgrounds first, then foreground glyphs
 * and decorations, then panel-level tint, cursor, and border.
 */

final class TerminalScreenPainter {

    private TerminalScreenPainter() {
    }

    static void paint(
            Graphics2D graphics,
            TerminalScreen screen,
            TerminalPanelPreferences preferences,
            Font font,
            int width,
            int height,
            Selection selection,
            boolean cursorVisible
    ) {
        paint(graphics, screen, preferences, font, width, height, selection, cursorVisible, false, 0);
    }

    /**
     * Paints the screen scrolled {@code scrollOffset} lines back into
     * scrollback; zero paints the live screen.
     */
    static void paint(
            Graphics2D graphics,
            TerminalScreen screen,
            TerminalPanelPreferences preferences,
            Font font,
            int width,
            int height,
            Selection selection,
            boolean cursorVisible,
            boolean cursorFocused,
            int scrollOffset
    ) {
        paint(graphics, screen, preferences, font, width, height, selection, cursorVisible, cursorFocused, scrollOffset, 1);
    }

    static void paint(Graphics2D graphics, TerminalScreen screen, TerminalPanelPreferences preferences,
                      Font font, int width, int height, Selection selection, boolean cursorVisible,
                      boolean cursorFocused, int scrollOffset, double pixelScale) {
        graphics.setColor(preferences.theme()
                                     .background());
        graphics.fillRect(0, 0, width, height);
        applyFontRendering(graphics, preferences.fontRendering());
        graphics.setFont(font);
        var fallbackFont = new Font(Font.MONOSPACED, font.getStyle(), 1).deriveFont(font.getSize2D());
        FontMetrics metrics = graphics.getFontMetrics(font);
        int cellWidth = Math.max(1, metrics.charWidth('W'));
        int cellHeight = Math.max(1, metrics.getHeight());
        int baselineOffset = metrics.getAscent();
        int border = (int) Math.round(outerBorderSize(preferences) * pixelScale);
        int inset = (int) Math.round(contentInset(preferences) * pixelScale);
        for (int row = 0; row < screen.size()
                                      .rows(); row++) {
            for (int column = 0; column < screen.size()
                                                .columns(); column++) {
                paintCellBackground(graphics, screen.viewCellAt(column, row, scrollOffset), preferences, cellWidth, cellHeight, inset, column, row, selection);
            }
        }
        for (int row = 0; row < screen.size()
                                      .rows(); row++) {
            for (int column = 0; column < screen.size()
                                                .columns(); column++) {
                paintCellForeground(graphics, screen.viewCellAt(column, row, scrollOffset), preferences, font, fallbackFont, metrics, cellWidth, cellHeight, baselineOffset, inset, column, row, selection);
            }
        }
        paintTint(graphics, preferences, border, width, height);
        if (cursorVisible) {
            paintCursor(graphics, preferences, screen, font, fallbackFont, metrics, cellWidth, cellHeight,
                    inset, scrollOffset, cursorFocused);
        }
        paintOuterBorder(graphics, preferences, border, width, height);
    }

    /**
     * Applies the configured text antialiasing mode to the graphics context
     * before any terminal glyphs are drawn.
     */
    static void applyFontRendering(Graphics2D graphics, TerminalFontRendering fontRendering) {
        switch (fontRendering) {
            case NORMAL -> graphics.setRenderingHint(
                    RenderingHints.KEY_TEXT_ANTIALIASING,
                    RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
            case ANTIALIAS -> graphics.setRenderingHint(
                    RenderingHints.KEY_TEXT_ANTIALIASING,
                    RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            case CLEAR_TYPE -> graphics.setRenderingHint(
                    RenderingHints.KEY_TEXT_ANTIALIASING,
                    RenderingHints.VALUE_TEXT_ANTIALIAS_LCD_HRGB);
        }
    }

    static int outerBorderSize(TerminalPanelPreferences preferences) {
        return preferences.borderColor() == null ? 0 : preferences.borderSize();
    }

    static int contentInset(TerminalPanelPreferences preferences) {
        return outerBorderSize(preferences) + preferences.padding();
    }

    private static void paintCellBackground(
            Graphics2D graphics,
            TerminalCell cell,
            TerminalPanelPreferences preferences,
            int cellWidth,
            int cellHeight,
            int border,
            int column,
            int row,
            Selection selection
    ) {
        if (cell.width() == 0) {
            return;
        }
        TerminalTextStyle style = cell.style();
        int x = border + column * cellWidth;
        int y = border + row * cellHeight;
        Color foreground = colorOf(style.foreground(), preferences.theme()
                                                                  .foreground());
        Color background = colorOf(style.background(), preferences.theme()
                                                                  .background());
        if (style.inverse()) {
            Color swap = foreground;
            foreground = background;
            background = swap;
        }
        if (selection != null && selection.contains(column, row)) {
            foreground = preferences.theme()
                                    .selectionForeground();
            background = preferences.theme()
                                    .selectionBackground();
        }
        graphics.setColor(background);
        graphics.fillRect(x, y, cellWidth * cell.width(), cellHeight);
    }

    private static void paintCellForeground(
            Graphics2D graphics,
            TerminalCell cell,
            TerminalPanelPreferences preferences,
            Font baseFont,
            Font fallbackFont,
            FontMetrics metrics,
            int cellWidth,
            int cellHeight,
            int baselineOffset,
            int border,
            int column,
            int row,
            Selection selection
    ) {
        if (cell.width() == 0) {
            return;
        }
        TerminalTextStyle style = cell.style();
        int x = border + column * cellWidth;
        int y = border + row * cellHeight;
        Color foreground = colorOf(style.foreground(), preferences.theme()
                                                                  .foreground());
        Color background = colorOf(style.background(), preferences.theme()
                                                                  .background());
        if (style.inverse()) {
            Color swap = foreground;
            foreground = background;
            background = swap;
        }
        if (style.faint()) {
            foreground = blend(foreground, background);
        }
        if (selection != null && selection.contains(column, row)) {
            foreground = preferences.theme()
                                    .selectionForeground();
        }
        graphics.setColor(foreground);
        if (!style.invisible() && !cell.text()
                                       .isBlank()) {
            Font previousFont = graphics.getFont();
            Font cellFont = fontForText(baseFont, fallbackFont, style, cell.text());
            graphics.setFont(cellFont);
            graphics.drawString(cell.text(), x, y + baselineOffset);
            graphics.setFont(previousFont);
        }
        final int textWidth = metrics.stringWidth(cell.text());
        final int displayCellWidth = cellWidth * cell.width();
        final int decorationWidth = Math.max(textWidth, displayCellWidth);
        paintUnderline(graphics, style.underlineStyle(), x, y + baselineOffset + 1, decorationWidth, cellHeight - baselineOffset - 1);
        if (style.strikethrough()) {
            int strikeY = y + Math.max(1, baselineOffset / 2);
            graphics.drawLine(x, strikeY, x + decorationWidth, strikeY);
        }
        if (style.overline()) {
            graphics.drawLine(x, y, x + decorationWidth, y);
        }
    }

    private static void paintUnderline(Graphics2D graphics, TerminalUnderlineStyle style, int x, int y, int width, int descent) {
        switch (style) {
            case NONE -> {
            }
            case SINGLE -> graphics.drawLine(x, y, x + width, y);
            case DOUBLE -> {
                graphics.drawLine(x, y, x + width, y);
                graphics.drawLine(x, y + Math.max(2, Math.min(3, descent - 1)), x + width, y + Math.max(2, Math.min(3, descent - 1)));
            }
            case CURLY -> {
                for (int offset = 0; offset < width; offset += 2) {
                    final int wave = (offset / 2) % 2 == 0 ? 0 : 1;
                    graphics.drawLine(x + offset, y + wave, x + Math.min(width, offset + 2), y + 1 - wave);
                }
            }
            case DOTTED, DASHED -> {
                final Stroke previous = graphics.getStroke();
                final float[] pattern = style == TerminalUnderlineStyle.DOTTED ? new float[] { 1f, 2f } : new float[] { 4f, 2f };
                graphics.setStroke(new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, pattern, x % pattern.length));
                graphics.drawLine(x, y, x + width, y);
                graphics.setStroke(previous);
            }
        }
    }

    /**
     * Mixes two colors half-and-half, used for faint (dim) text.
     */
    private static Color blend(Color first, Color second) {
        return new Color(
                (first.getRed() + second.getRed()) / 2,
                (first.getGreen() + second.getGreen()) / 2,
                (first.getBlue() + second.getBlue()) / 2);
    }

    /**
     * Paints the optional terminal tint over the cell area while leaving any
     * configured outer border untouched.
     */
    private static void paintTint(Graphics2D graphics, TerminalPanelPreferences preferences, int border, int width, int height) {
        if (preferences.tintColor() == null || preferences.tintStrength() <= 0) {
            return;
        }
        Color tint = preferences.tintColor();
        final long roundedAlpha = Math.round(90.0 * preferences.tintStrength() / 100.0);
        int alpha = Math.clamp((int) roundedAlpha, 0, 90);
        final int tintRed = tint.getRed();
        final int tintGreen = tint.getGreen();
        final int tintBlue = tint.getBlue();
        final Color overlayColor = new Color(tintRed, tintGreen, tintBlue, alpha);
        graphics.setColor(overlayColor);
        final int overlayWidth = Math.max(0, width - border * 2);
        final int overlayHeight = Math.max(0, height - border * 2);
        graphics.fillRect(border, border, overlayWidth, overlayHeight);
    }

    private static void paintCursor(
            Graphics2D graphics,
            TerminalPanelPreferences preferences,
            TerminalScreen screen,
            Font font,
            Font fallbackFont,
            FontMetrics metrics,
            int cellWidth,
            int cellHeight,
            int border,
            int scrollOffset,
            boolean focused
    ) {
        TerminalCursor cursor = screen.cursor();
        if (!cursor.visible() || cursor.row() + scrollOffset >= screen.size()
                                                                      .rows()) {
            return;
        }
        graphics.setColor(preferences.theme()
                                     .cursor());
        int x = border + cursor.column() * cellWidth;
        int y = border + (cursor.row() + scrollOffset) * cellHeight;
        switch (cursorStyle(preferences, screen.cursorShape())) {
            case BLOCK -> {
                if (!focused) {
                    graphics.drawRect(x, y, cellWidth - 1, cellHeight - 1);
                    return;
                }
                graphics.fillRect(x, y, cellWidth, cellHeight);
                var cell = screen.viewCellAt(cursor.column(), cursor.row() + scrollOffset, scrollOffset);
                if (!cell.style().invisible() && !cell.text().isBlank()) {
                    var glyph = (Graphics2D) graphics.create(x, y, cellWidth, cellHeight);
                    try {
                        glyph.setColor(preferences.theme().background());
                        glyph.setFont(fontForText(font, fallbackFont, cell.style(), cell.text()));
                        glyph.drawString(cell.text(), 0, metrics.getAscent());
                    } finally {
                        glyph.dispose();
                    }
                }
            }
            case UNDERLINE -> {
                int thickness = focused ? 2 : 1;
                graphics.fillRect(x, y + cellHeight - thickness, cellWidth, thickness);
            }
            case BAR -> graphics.fillRect(x, y, focused ? 2 : 1, cellHeight);
        }
    }

    /**
     * Paints the paint outer border state into the provided graphics context.
     */
    private static void paintOuterBorder(Graphics2D graphics, TerminalPanelPreferences preferences, int border, int width, int height) {
        if (border <= 0) {
            return;
        }
        graphics.setColor(preferences.borderColor());
        graphics.fillRect(0, 0, width, border);
        final int bottomBorderY = Math.max(0, height - border);
        graphics.fillRect(0, bottomBorderY, width, border);
        graphics.fillRect(0, 0, border, height);
        final int rightBorderX = Math.max(0, width - border);
        graphics.fillRect(rightBorderX, 0, border, height);
    }

    /**
     * Resolves a terminal color token to an AWT color, using the supplied
     * fallback for default colors and out-of-range indexed colors.
     */
    private static Color colorOf(TerminalColor color, Color fallback) {
        return switch (color) {
            case TerminalColor.Default ignored -> fallback;
            case TerminalColor.Indexed indexed -> indexedColor(indexed.index(), fallback);
            case TerminalColor.Rgb rgb -> new Color(rgb.red(), rgb.green(), rgb.blue());
        };
    }

    /**
     * Coordinates the font for helper behavior for the surrounding workflow.
     */
    static Font fontFor(Font baseFont, TerminalTextStyle style) {
        int fontStyle = baseFont.getStyle();
        if (style.bold()) {
            fontStyle |= Font.BOLD;
        }
        if (style.italic()) {
            fontStyle |= Font.ITALIC;
        }
        return fontStyle == baseFont.getStyle() ? baseFont : baseFont.deriveFont(fontStyle);
    }

    static Font fontForText(Font baseFont, Font fallbackFont, TerminalTextStyle style, String text) {
        var primary = fontFor(baseFont, style);
        if (primary.canDisplayUpTo(text) < 0) return primary;
        var fallback = fontFor(fallbackFont, style);
        return fallback.canDisplayUpTo(text) < 0 ? fallback : primary;
    }

    /**
     * Coordinates the cursor style helper behavior for the surrounding workflow.
     */
    private static TerminalCursorStyle cursorStyle(TerminalPanelPreferences preferences, TerminalCursorShape shape) {
        return switch (shape) {
            case DEFAULT -> preferences.cursorStyle();
            case BLOCK -> TerminalCursorStyle.BLOCK;
            case UNDERLINE -> TerminalCursorStyle.UNDERLINE;
            case BAR -> TerminalCursorStyle.BAR;
        };
    }

    /**
     * Coordinates the indexed color helper behavior for the surrounding workflow.
     */
    private static Color indexedColor(int index, Color fallback) {
        return index >= 0 && index < PALETTE.length ? PALETTE[index] : fallback;
    }

    /**
     * xterm-compatible 256-color palette: 16 ANSI colors, a 6x6x6 color cube,
     * and a 24-step grayscale ramp.
     */
    private static final Color[] PALETTE = createPalette();

    private static Color[] createPalette() {
        Color[] palette = new Color[256];
        Color[] ansi = {
                Color.BLACK,
                new Color(205, 49, 49),
                new Color(13, 188, 121),
                new Color(229, 229, 16),
                new Color(36, 114, 200),
                new Color(188, 63, 188),
                new Color(17, 168, 205),
                new Color(229, 229, 229),
                new Color(102, 102, 102),
                new Color(241, 76, 76),
                new Color(35, 209, 139),
                new Color(245, 245, 67),
                new Color(59, 142, 234),
                new Color(214, 112, 214),
                new Color(41, 184, 219),
                Color.WHITE
        };
        System.arraycopy(ansi, 0, palette, 0, ansi.length);
        int[] levels = { 0, 95, 135, 175, 215, 255 };
        for (int index = 16; index < 232; index++) {
            int cube = index - 16;
            palette[index] = new Color(levels[cube / 36], levels[(cube / 6) % 6], levels[cube % 6]);
        }
        for (int index = 232; index < 256; index++) {
            int gray = 8 + (index - 232) * 10;
            palette[index] = new Color(gray, gray, gray);
        }
        return palette;
    }

    /**
     * Returns the RGB value of an xterm palette index, for tests and color
     * reports.
     */
    static Color paletteColor(int index) {
        return PALETTE[index];
    }

    /**
     * Supplies selection membership for painter calls without exposing
     * TerminalPanel's private selection representation.
     */
    @FunctionalInterface
    interface Selection {
        boolean contains(int column, int row);
    }
}
