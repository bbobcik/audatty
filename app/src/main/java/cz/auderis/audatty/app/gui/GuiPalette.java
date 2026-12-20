package cz.auderis.audatty.app.gui;

import javax.swing.UIManager;
import java.awt.Color;
import java.awt.Component;

/** Semantic inks for controls, kept separate from remote content and user color choices. */
public enum GuiPalette {
    NEUTRAL(0x555555), PRODUCTION(0x9F362F), BODY(0x202833), SECONDARY(0x48576B), ACTION(0x285C93), INFORMATION(0x285C93),
    CONNECTED(0x17633D), ATTENTION(0x735310), FAILURE(0x9F362F), DESTRUCTIVE(0x9F362F),
    HELD(0x604694), DEVELOPMENT(0x126361);

    private final Color ink;

    GuiPalette(int rgb) { ink = new Color(rgb); }

    public Color ink() { return ink; }

    public Color on(Component component) {
        if (component == null) return ink;
        if (!component.isEnabled()) {
            Color disabled = UIManager.getColor("Label.disabledForeground");
            if (disabled != null) return disabled;
        }
        return on(component.getBackground(), component.getForeground());
    }

    public Color on(Color background, Color pairedForeground) {
        if (background == null || contrast(ink, background) >= 4.5) return ink;
        if (pairedForeground != null && contrast(pairedForeground, background) >= 4.5) return pairedForeground;
        return contrast(Color.WHITE, background) > contrast(Color.BLACK, background) ? Color.WHITE : Color.BLACK;
    }

    static double contrast(Color first, Color second) {
        double a = luminance(first), b = luminance(second);
        return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
    }

    private static double luminance(Color c) {
        return .2126 * linear(c.getRed()) + .7152 * linear(c.getGreen()) + .0722 * linear(c.getBlue());
    }

    private static double linear(int value) {
        double v = value / 255.0;
        return v <= .04045 ? v / 12.92 : Math.pow((v + .055) / 1.055, 2.4);
    }
}
