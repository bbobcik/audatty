package cz.auderis.audatty.terminal.swing;

import cz.auderis.audatty.terminal.core.TerminalScreen;

import javax.swing.JComponent;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;

/**
 * Read-only Swing component that paints an existing {@link TerminalScreen} at a
 * presentation-friendly scale.
 * <p>
 * Unlike {@link TerminalPanel}, this component does not parse output or emit
 * input.
 * It is intended for mirrored display surfaces where the source panel remains
 * the interactive terminal and the mirror simply adapts font size to the
 * available component bounds.
 */

public final class TerminalMirrorPanel extends JComponent {

    private static final long serialVersionUID = 1L;
    private static final int MIN_FONT_SIZE = 1;
    private static final int MAX_FONT_SIZE = 512;

    private final transient TerminalScreen source;
    private transient TerminalPanelPreferences preferences;
    private boolean cursorVisible = true;

    /**
     * Creates a mirror for an existing terminal screen.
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
     * Applies rendering preferences used by the shared terminal painter.
     */
    public void applyPreferences(TerminalPanelPreferences preferences) {
        this.preferences = preferences == null ? TerminalPanelPreferences.defaults() : preferences;
        setForeground(this.preferences.theme()
                                      .foreground());
        setBackground(this.preferences.theme()
                                      .background());
        repaint();
    }

    public void setCursorVisible(boolean visible) {
        if (cursorVisible == visible) return;
        cursorVisible = visible;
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
                    cursorVisible);
        } finally {
            graphics2d.dispose();
        }
    }

    Font presentationFont() {
        return new Font(preferences.fontFamily(), Font.PLAIN, presentationFontSize());
    }

    /**
     * Chooses the largest font size that fits the full source terminal grid in
     * the current component bounds.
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
     * Tests whether a candidate font size can display every source cell within
     * the available pixel area.
     */
    private boolean fits(int fontSize, int columns, int rows, int availableWidth, int availableHeight) {
        Font font = new Font(preferences.fontFamily(), Font.PLAIN, fontSize);
        FontMetrics metrics = getFontMetrics(font);
        int cellWidth = Math.max(1, metrics.charWidth('W'));
        int cellHeight = Math.max(1, metrics.getHeight());
        return columns * cellWidth <= availableWidth && rows * cellHeight <= availableHeight;
    }
}
