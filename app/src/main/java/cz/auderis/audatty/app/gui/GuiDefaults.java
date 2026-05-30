package cz.auderis.audatty.app.gui;

import javax.swing.JComponent;
import javax.swing.UIManager;
import java.awt.Font;

/**
 * Centralizes reusable Swing visual defaults used by Audatty components.
 */
public final class GuiDefaults {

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
}
