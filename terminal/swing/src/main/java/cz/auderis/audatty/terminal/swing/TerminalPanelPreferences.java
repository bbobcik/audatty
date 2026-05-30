package cz.auderis.audatty.terminal.swing;

import java.awt.Font;
import java.awt.Color;

/**
 * Carries terminal panel preferences data across Swing terminal boundaries.
 */

public record TerminalPanelPreferences(
        String fontFamily,
        int fontSize,
        TerminalTheme theme,
        TerminalCursorStyle cursorStyle,
        TerminalFontRendering fontRendering,
        TerminalPastePolicy pastePolicy,
        Color borderColor,
        int borderSize,
        Color tintColor,
        int tintStrength
) {

    public TerminalPanelPreferences(
            String fontFamily,
            int fontSize,
            TerminalTheme theme,
            TerminalCursorStyle cursorStyle,
            TerminalFontRendering fontRendering,
            TerminalPastePolicy pastePolicy
    ) {
        this(fontFamily, fontSize, theme, cursorStyle, fontRendering, pastePolicy, null, 0, null, 0);
    }

    public TerminalPanelPreferences {
        if (fontFamily == null || fontFamily.isBlank()) {
            fontFamily = Font.MONOSPACED;
        }
        if (fontSize <= 0) {
            fontSize = 14;
        }
        if (theme == null) {
            theme = TerminalTheme.dark();
        }
        if (cursorStyle == null) {
            cursorStyle = TerminalCursorStyle.BLOCK;
        }
        if (fontRendering == null) {
            fontRendering = TerminalFontRendering.ANTIALIAS;
        }
        if (pastePolicy == null) {
            pastePolicy = TerminalPastePolicy.CONFIRM_MULTILINE;
        }
        if (borderSize < 0) {
            throw new IllegalArgumentException("Terminal border size must not be negative");
        }
        if (borderColor == null) {
            borderSize = 0;
        }
        if (tintStrength < 0 || tintStrength > 100) {
            throw new IllegalArgumentException("Terminal tint strength must be between 0 and 100");
        }
        if (tintColor == null) {
            tintStrength = 0;
        }
    }

    public TerminalPanelPreferences(
            String fontFamily,
            int fontSize,
            TerminalTheme theme,
            TerminalCursorStyle cursorStyle,
            TerminalPastePolicy pastePolicy
    ) {
        this(fontFamily, fontSize, theme, cursorStyle, null, pastePolicy, null, 0, null, 0);
    }

    public TerminalPanelPreferences(
            String fontFamily,
            int fontSize,
            TerminalTheme theme,
            TerminalCursorStyle cursorStyle,
            TerminalPastePolicy pastePolicy,
            Color borderColor,
            int borderSize,
            Color tintColor,
            int tintStrength
    ) {
        this(fontFamily, fontSize, theme, cursorStyle, null, pastePolicy, borderColor, borderSize, tintColor, tintStrength);
    }

    /**
     * Handles the defaults operation.
     */
    public static TerminalPanelPreferences defaults() {
        return new TerminalPanelPreferences(Font.MONOSPACED, 14, TerminalTheme.dark(), TerminalCursorStyle.BLOCK, TerminalFontRendering.ANTIALIAS, TerminalPastePolicy.CONFIRM_MULTILINE);
    }
}
