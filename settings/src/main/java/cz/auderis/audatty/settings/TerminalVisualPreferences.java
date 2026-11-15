package cz.auderis.audatty.settings;

/** The independently editable visual fields of an inherited terminal preference record. */
public record TerminalVisualPreferences(
        String fontFamily,
        Integer fontSize,
        TerminalThemeName theme,
        CursorStyle cursorStyle,
        FontRenderingMode fontRenderingMode,
        Integer scrollbackSize,
        String borderColor,
        Integer borderSize,
        String tintColor,
        Integer tintStrength,
        String fontFace
) {
    public InheritableTerminalPreferences applyTo(InheritableTerminalPreferences current) {
        return new InheritableTerminalPreferences(fontFamily, fontSize, theme, cursorStyle, fontRenderingMode,
                scrollbackSize, current.pastePolicy(), borderColor, borderSize, tintColor, tintStrength,
                current.parserPluginId(), fontFace, current.shellTimeout());
    }
}
