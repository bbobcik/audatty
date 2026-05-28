package cz.auderis.audatty.terminal.swing;

import java.awt.Font;

public record TerminalPanelPreferences(
        String fontFamily,
        int fontSize,
        TerminalTheme theme,
        TerminalCursorStyle cursorStyle,
        TerminalPastePolicy pastePolicy
) {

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
        if (pastePolicy == null) {
            pastePolicy = TerminalPastePolicy.CONFIRM_MULTILINE;
        }
    }

    public static TerminalPanelPreferences defaults() {
        return new TerminalPanelPreferences(Font.MONOSPACED, 14, TerminalTheme.dark(), TerminalCursorStyle.BLOCK, TerminalPastePolicy.CONFIRM_MULTILINE);
    }
}
