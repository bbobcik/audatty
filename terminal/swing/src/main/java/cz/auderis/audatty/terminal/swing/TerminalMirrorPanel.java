package cz.auderis.audatty.terminal.swing;

import cz.auderis.audatty.terminal.core.TerminalScreen;

import javax.swing.JComponent;
import java.awt.Color;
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
    private static final double MATTE_SHADE = 0.12;

    private final transient TerminalScreen source;
    private transient TerminalPanelPreferences preferences;
    private boolean cursorVisible = true;
    private boolean miniature;
    private static final int MINIATURE_OVERSAMPLE = 4;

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
     * Draws a thumbnail by shrinking a larger rendering.
     * Cell sizes are whole pixels, so fonts small enough for a thumbnail would distort the grid's proportions.
     */
    public void setMiniature(boolean miniature) {
        this.miniature = miniature;
        repaint();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    protected void paintComponent(Graphics graphics) {
        Graphics2D graphics2d = (Graphics2D) graphics.create();
        try {
            // Work in device pixels so that cell origins remain integral at fractional display scales.
            var transform = graphics2d.getTransform();
            double scale = 1;
            if (transform.getScaleX() > 0 && transform.getScaleX() == transform.getScaleY()
                    && transform.getShearX() == 0 && transform.getShearY() == 0) {
                scale = transform.getScaleX();
                graphics2d.setTransform(java.awt.geom.AffineTransform.getTranslateInstance(
                        Math.round(transform.getTranslateX()), Math.round(transform.getTranslateY())));
            }
            int width = (int) Math.round(getWidth() * scale);
            int height = (int) Math.round(getHeight() * scale);
            TerminalScreenPainter.applyFontRendering(graphics2d, preferences.fontRendering());
            int oversample = miniature ? MINIATURE_OVERSAMPLE : 1;
            int size = fit(width * oversample, height * oversample, scale, MAX_FONT_SIZE, graphics2d::getFontMetrics);
            Font font = preferences.font().deriveFont((float) size);
            Dimension grid = gridPixels(graphics2d.getFontMetrics(font), scale);
            int gridWidth = Math.min(width * oversample, grid.width);
            int gridHeight = Math.min(height * oversample, grid.height);
            double shrink = miniature
                    ? Math.min((double) width / gridWidth, (double) height / gridHeight) : 1;
            // The window rarely has the terminal's proportions, so frame the centred grid with a matte.
            graphics2d.setColor(matteColor());
            graphics2d.fillRect(0, 0, width, height);
            graphics2d.translate((int) Math.round((width - gridWidth * shrink) / 2),
                    (int) Math.round((height - gridHeight * shrink) / 2));
            graphics2d.scale(shrink, shrink);
            TerminalScreenPainter.paint(graphics2d, source, preferences, font,
                    gridWidth, gridHeight, null, cursorVisible, false, 0, scale);
        } finally {
            graphics2d.dispose();
        }
    }

    /** A shade of the terminal background that stays distinct from it in dark and light themes. */
    Color matteColor() {
        Color background = preferences.theme().background();
        Color foreground = preferences.theme().foreground();
        return new Color(shade(background.getRed(), foreground.getRed()),
                shade(background.getGreen(), foreground.getGreen()),
                shade(background.getBlue(), foreground.getBlue()));
    }

    private static int shade(int background, int foreground) {
        return (int) Math.round(background + (foreground - background) * MATTE_SHADE);
    }

    Font presentationFont() {
        return preferences.font().deriveFont((float) presentationFontSize());
    }

    /**
     * Chooses the largest font size that fits the full source terminal grid in
     * the current component bounds.
     */
    int presentationFontSize() {
        return fit(getWidth(), getHeight(), 1, MAX_FONT_SIZE, this::getFontMetrics);
    }

    /** Choose an initial window content size with a larger font and no unused rows or columns. */
    public Dimension preferredGridSize(Dimension limit) {
        return gridSize(limit, (int) Math.round(preferences.font().getSize2D() * 1.25 * displayScale()));
    }

    /** The space the grid occupies at the largest font that fits, so a window can shrink around it. */
    public Dimension fittedGridSize(Dimension available) {
        return gridSize(available, MAX_FONT_SIZE);
    }

    private double displayScale() {
        var config = getGraphicsConfiguration();
        return config == null ? 1 : config.getDefaultTransform().getScaleX();
    }

    private Dimension gridSize(Dimension limit, int maximumFontSize) {
        double scale = displayScale();
        var probe = new java.awt.image.BufferedImage(1, 1, java.awt.image.BufferedImage.TYPE_INT_RGB).createGraphics();
        try {
            TerminalScreenPainter.applyFontRendering(probe, preferences.fontRendering());
            int target = Math.min(MAX_FONT_SIZE, maximumFontSize);
            int size = fit((int) (limit.width * scale), (int) (limit.height * scale), scale, target, probe::getFontMetrics);
            var metrics = probe.getFontMetrics(preferences.font().deriveFont((float) size));
            var pixels = gridPixels(metrics, scale);
            return new Dimension((int) Math.ceil(pixels.width / scale), (int) Math.ceil(pixels.height / scale));
        } finally {
            probe.dispose();
        }
    }

    private Dimension gridPixels(FontMetrics metrics, double scale) {
        int margins = 2 * (int) Math.round(TerminalScreenPainter.contentInset(preferences) * scale);
        return new Dimension(Math.max(1, metrics.charWidth('W')) * source.size().columns() + margins,
                metrics.getHeight() * source.size().rows() + margins);
    }

    private int fit(int width, int height, double scale, int maximum,
                    java.util.function.Function<Font, FontMetrics> measure) {
        int margins = 2 * (int) Math.round(TerminalScreenPainter.contentInset(preferences) * scale);
        var grid = source.size();
        int maxWidth = (width - margins) / grid.columns();
        int maxHeight = (height - margins) / grid.rows();
        int low = MIN_FONT_SIZE, high = maximum, best = MIN_FONT_SIZE;
        while (low <= high) {
            int candidate = low + (high - low) / 2;
            var metrics = measure.apply(preferences.font().deriveFont((float) candidate));
            if (Math.max(1, metrics.charWidth('W')) <= maxWidth && metrics.getHeight() <= maxHeight) {
                best = candidate;
                low = candidate + 1;
            } else high = candidate - 1;
        }
        return best;
    }
}
