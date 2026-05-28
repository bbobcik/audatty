package cz.auderis.audatty.settings;

public record TerminalPreferences(
        String fontFamily,
        int fontSize,
        TerminalThemeName theme,
        CursorStyle cursorStyle,
        int scrollbackSize,
        PastePolicy pastePolicy
) {

    public TerminalPreferences {
        if (fontFamily == null || fontFamily.isBlank()) {
            fontFamily = "Monospaced";
        }
        if (fontSize <= 0) {
            fontSize = 14;
        }
        if (theme == null) {
            theme = TerminalThemeName.DARK;
        }
        if (cursorStyle == null) {
            cursorStyle = CursorStyle.BLOCK;
        }
        if (scrollbackSize < 0) {
            throw new IllegalArgumentException("Scrollback size must not be negative");
        }
        if (pastePolicy == null) {
            pastePolicy = PastePolicy.CONFIRM_MULTILINE;
        }
    }

    public static TerminalPreferences defaults() {
        return new TerminalPreferences(
                "Monospaced",
                14,
                TerminalThemeName.DARK,
                CursorStyle.BLOCK,
                1_000,
                PastePolicy.CONFIRM_MULTILINE);
    }

    public TerminalPreferences withScrollbackSize(int scrollbackSize) {
        return new TerminalPreferences(fontFamily, fontSize, theme, cursorStyle, scrollbackSize, pastePolicy);
    }
}
