package cz.auderis.audatty.terminal.swing;

import cz.auderis.audatty.terminal.core.TerminalScreen;

import javax.swing.JComponent;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;

/**
 * Provides terminal mirror panel behavior for Swing terminal code.
 */

public final class TerminalMirrorPanel extends JComponent {

    private static final long serialVersionUID = 1L;
    private static final int MIN_FONT_SIZE = 1;
    private static final int MAX_FONT_SIZE = 512;

    private final transient TerminalScreen source;
    private transient TerminalPanelPreferences preferences;

    /**
     * Coordinates the terminal mirror panel helper behavior for the surrounding workflow.
     */
    public TerminalMirrorPanel(TerminalScreen source, TerminalPanelPreferences preferences) {
        if (source == null) {
            throw new IllegalArgumentException("Source terminal screen must be specified");
        }
        this.source = source;
        applyPreferences(preferences);
        setFocusable(false);
        setOpaque(true);
        setPreferredSize(new Dimension(960, 540));
    }

    /**
     * Handles the apply preferences operation.
     */
    public void applyPreferences(TerminalPanelPreferences preferences) {
        this.preferences = preferences == null ? TerminalPanelPreferences.defaults() : preferences;
        setForeground(this.preferences.theme()
                                      .foreground());
        setBackground(this.preferences.theme()
                                      .background());
        repaint();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    protected void paintComponent(Graphics graphics) {
        Graphics2D graphics2d = (Graphics2D) graphics.create();
        try {
            TerminalScreenPainter.paint(
                    graphics2d,
                    source,
                    preferences,
                    presentationFont(),
                    getWidth(),
                    getHeight(),
                    null,
                    true);
        } finally {
            graphics2d.dispose();
        }
    }

    Font presentationFont() {
        return new Font(preferences.fontFamily(), Font.PLAIN, presentationFontSize());
    }

    /**
     * Coordinates the presentation font size helper behavior for the surrounding workflow.
     */
    int presentationFontSize() {
        int border = TerminalScreenPainter.outerBorderSize(preferences);
        int availableWidth = Math.max(1, getWidth() - border * 2);
        int availableHeight = Math.max(1, getHeight() - border * 2);
        int columns = source.size()
                            .columns();
        int rows = source.size()
                         .rows();
        int low = MIN_FONT_SIZE;
        int high = MAX_FONT_SIZE;
        int best = MIN_FONT_SIZE;
        while (low <= high) {
            int candidate = low + (high - low) / 2;
            if (fits(candidate, columns, rows, availableWidth, availableHeight)) {
                best = candidate;
                low = candidate + 1;
            } else {
                high = candidate - 1;
            }
        }
        return best;
    }

    /**
     * Returns whether fits is true for the current state.
     */
    private boolean fits(int fontSize, int columns, int rows, int availableWidth, int availableHeight) {
        Font font = new Font(preferences.fontFamily(), Font.PLAIN, fontSize);
        FontMetrics metrics = getFontMetrics(font);
        int cellWidth = Math.max(1, metrics.charWidth('W'));
        int cellHeight = Math.max(1, metrics.getHeight());
        return columns * cellWidth <= availableWidth && rows * cellHeight <= availableHeight;
    }
}
