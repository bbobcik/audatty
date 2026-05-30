package cz.auderis.audatty.terminal.swing;

import java.awt.Color;

/**
 * Carries terminal theme data across Swing terminal boundaries.
 */

public record TerminalTheme(
        Color foreground,
        Color background,
        Color cursor,
        Color selectionForeground,
        Color selectionBackground
) {

    public TerminalTheme {
        if (foreground == null || background == null || cursor == null || selectionForeground == null || selectionBackground == null) {
            throw new IllegalArgumentException("Terminal theme colors must be specified");
        }
    }

    /**
     * Handles the dark operation.
     */
    public static TerminalTheme dark() {
        return new TerminalTheme(
                new Color(220, 220, 220),
                Color.BLACK,
                new Color(220, 220, 220, 180),
                Color.WHITE,
                new Color(38, 79, 120));
    }

    /**
     * Handles the light operation.
     */
    public static TerminalTheme light() {
        return new TerminalTheme(
                new Color(30, 30, 30),
                new Color(250, 250, 250),
                new Color(30, 30, 30, 180),
                Color.WHITE,
                new Color(0, 120, 215));
    }
}
