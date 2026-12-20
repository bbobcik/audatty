package cz.auderis.audatty.settings;

/**
 * Effective terminal preferences persisted at application, group, or server scope.
 */
public record TerminalPreferences(
        String fontFamily,
        int fontSize,
        TerminalThemeName theme,
        CursorStyle cursorStyle,
        FontRenderingMode fontRenderingMode,
        int scrollbackSize,
        PastePolicy pastePolicy,
        String borderColor,
        Integer borderSize,
        String tintColor,
        Integer tintStrength,
        String parserPluginId,
        Integer padding,
        String fontFace,
        ShellTimeoutSettings shellTimeout
) {
    public static final String DEFAULT_FONT_FAMILY = "DejaVu Sans Mono";
    public static final int MIN_SCROLLBACK_ROWS = 1_000;
    public static final int DEFAULT_SCROLLBACK_ROWS = 10_000;

    public TerminalPreferences(String fontFamily, int fontSize, TerminalThemeName theme, CursorStyle cursorStyle,
                               FontRenderingMode fontRenderingMode, int scrollbackSize, PastePolicy pastePolicy,
                               String borderColor, Integer borderSize, String tintColor, Integer tintStrength,
                               String parserPluginId, Integer padding, String fontFace) {
        this(fontFamily, fontSize, theme, cursorStyle, fontRenderingMode, scrollbackSize, pastePolicy,
                borderColor, borderSize, tintColor, tintStrength, parserPluginId, padding, fontFace, null);
    }

    public TerminalPreferences(String fontFamily, int fontSize, TerminalThemeName theme, CursorStyle cursorStyle,
                               FontRenderingMode fontRenderingMode, int scrollbackSize, PastePolicy pastePolicy,
                               String borderColor, Integer borderSize, String tintColor, Integer tintStrength,
                               String parserPluginId, Integer padding) {
        this(fontFamily, fontSize, theme, cursorStyle, fontRenderingMode, scrollbackSize, pastePolicy,
                borderColor, borderSize, tintColor, tintStrength, parserPluginId, padding, null);
    }

    public TerminalPreferences(String fontFamily, int fontSize, TerminalThemeName theme, CursorStyle cursorStyle,
                               FontRenderingMode fontRenderingMode, int scrollbackSize, PastePolicy pastePolicy,
                               String borderColor, Integer borderSize, String tintColor, Integer tintStrength, String parserPluginId) {
        this(fontFamily, fontSize, theme, cursorStyle, fontRenderingMode, scrollbackSize, pastePolicy,
                borderColor, borderSize, tintColor, tintStrength, parserPluginId, null);
    }

    public TerminalPreferences(
            String fontFamily,
            int fontSize,
            TerminalThemeName theme,
            CursorStyle cursorStyle,
            FontRenderingMode fontRenderingMode,
            int scrollbackSize,
            PastePolicy pastePolicy,
            String borderColor,
            Integer borderSize,
            String tintColor,
            Integer tintStrength
    ) {
        this(fontFamily, fontSize, theme, cursorStyle, fontRenderingMode, scrollbackSize, pastePolicy, borderColor, borderSize, tintColor, tintStrength, null);
    }

    public TerminalPreferences {
        if (shellTimeout == null) shellTimeout = ShellTimeoutSettings.defaults();
        if (fontFace != null && fontFace.isBlank()) fontFace = null;
        if (padding == null) padding = 4;
        if (padding < 0 || padding > 32) throw new IllegalArgumentException("Terminal padding must be between 0 and 32 pixels.");
        if (fontFamily == null || fontFamily.isBlank()) {
            fontFamily = DEFAULT_FONT_FAMILY;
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
        if (fontRenderingMode == null) {
            fontRenderingMode = FontRenderingMode.ANTIALIAS;
        }
        scrollbackSize = effectiveScrollbackSize(scrollbackSize);
        if (pastePolicy == null) {
            pastePolicy = PastePolicy.CONFIRM_MULTILINE;
        }
        if (parserPluginId == null || parserPluginId.isBlank()) {
            parserPluginId = "vt-xterm";
        }
        if (borderSize != null && borderSize < 0) {
            throw new IllegalArgumentException("Terminal border size must not be negative");
        }
        if (tintStrength != null && (tintStrength < 0 || tintStrength > 100)) {
            throw new IllegalArgumentException("Terminal tint strength must be between 0 and 100");
        }
        borderColor = normalizedColor(borderColor, "Terminal border color");
        tintColor = normalizedColor(tintColor, "Terminal tint color");
    }

    static int effectiveScrollbackSize(int requested) {
        if (requested < 0) throw new IllegalArgumentException("Scrollback size must not be negative");
        return Math.max(MIN_SCROLLBACK_ROWS, requested);
    }

    /**
     * Coordinates the normalized color helper behavior for the surrounding workflow.
     */
    private static String normalizedColor(String value, String label) {
        if (value != null && value.isBlank()) {
            return null;
        }
        if (value != null && !value.matches("#[0-9a-fA-F]{6}")) {
            throw new IllegalArgumentException(label + " must use #RRGGBB format");
        }
        return value;
    }

    public TerminalPreferences(
            String fontFamily,
            int fontSize,
            TerminalThemeName theme,
            CursorStyle cursorStyle,
            int scrollbackSize,
            PastePolicy pastePolicy,
            String borderColor,
            Integer borderSize,
            String tintColor,
            Integer tintStrength
    ) {
        this(fontFamily, fontSize, theme, cursorStyle, null, scrollbackSize, pastePolicy, borderColor, borderSize, tintColor, tintStrength, null);
    }

    public TerminalPreferences(
            String fontFamily,
            int fontSize,
            TerminalThemeName theme,
            CursorStyle cursorStyle,
            int scrollbackSize,
            PastePolicy pastePolicy
    ) {
        this(fontFamily, fontSize, theme, cursorStyle, null, scrollbackSize, pastePolicy, null, null, null, null, null);
    }

    /**
     * Handles the defaults operation.
     */
    public static TerminalPreferences defaults() {
        return new TerminalPreferences(
                DEFAULT_FONT_FAMILY,
                14,
                TerminalThemeName.DARK,
                CursorStyle.BLOCK,
                FontRenderingMode.ANTIALIAS,
                DEFAULT_SCROLLBACK_ROWS,
                PastePolicy.CONFIRM_MULTILINE,
                null,
                null,
                null,
                null,
                "vt-xterm");
    }

    /**
     * Handles the with scrollback size operation.
     */
    public TerminalPreferences withScrollbackSize(int scrollbackSize) {
        return new TerminalPreferences(fontFamily, fontSize, theme, cursorStyle, fontRenderingMode, scrollbackSize, pastePolicy,
                borderColor, borderSize, tintColor, tintStrength, parserPluginId, padding, fontFace, shellTimeout);
    }
}
