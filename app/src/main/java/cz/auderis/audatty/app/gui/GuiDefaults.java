package cz.auderis.audatty.app.gui;

import javax.swing.JComponent;
import javax.swing.UIManager;
import java.awt.Font;
import java.awt.Color;

/**
 * Centralizes reusable Swing visual defaults used by Audatty components.
 */
public final class GuiDefaults {

    public static final Color TOOL_SURFACE = new Color(0xEAF0F6);
    public static final Color TOOL_EDGE = new Color(0xD2DDE9);
    public static final String SUMMARY_FONT_KEY = "Audatty.summaryFont";

    private GuiDefaults() {
    }

    /**
     * Installs Audatty-specific UI defaults derived from the active look and feel.
     */
    public static void install() {
        final Font labelFont = UIManager.getFont("Label.font");
        if (labelFont != null) {
            UIManager.put(SUMMARY_FONT_KEY, labelFont.deriveFont(Font.BOLD));
        }
    }

    /**
     * Applies the shared summary font to a component when the active look and feel exposes one.
     */
    public static void applySummaryFont(JComponent component) {
        final Font summaryFont = UIManager.getFont(SUMMARY_FONT_KEY);
        if (summaryFont != null) {
            component.setFont(summaryFont);
        }
    }

    /** Makes secondary information quieter while still honoring the platform's UI scaling. */
    public static void applyInfoFont(JComponent component) {
        Font font = component.getFont();
        if (font != null) {
            component.setFont(font.deriveFont(Math.max(10.0f, font.getSize2D() - 1.0f)));
        }
    }
}
