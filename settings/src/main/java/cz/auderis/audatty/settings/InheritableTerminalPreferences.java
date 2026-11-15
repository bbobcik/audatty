package cz.auderis.audatty.settings;

/**
 * Carries inheritable terminal preferences data across persisted settings boundaries.
 */

public record InheritableTerminalPreferences(
        String fontFamily,
        Integer fontSize,
        TerminalThemeName theme,
        CursorStyle cursorStyle,
        FontRenderingMode fontRenderingMode,
        Integer scrollbackSize,
        PastePolicy pastePolicy,
        String borderColor,
        Integer borderSize,
        String tintColor,
        Integer tintStrength,
        String parserPluginId,
        String fontFace,
        ShellTimeoutSettings shellTimeout
) {
    public InheritableTerminalPreferences(String fontFamily, Integer fontSize, TerminalThemeName theme, CursorStyle cursorStyle,
                                          FontRenderingMode fontRenderingMode, Integer scrollbackSize, PastePolicy pastePolicy,
                                          String borderColor, Integer borderSize, String tintColor, Integer tintStrength,
                                          String parserPluginId, String fontFace) {
        this(fontFamily, fontSize, theme, cursorStyle, fontRenderingMode, scrollbackSize, pastePolicy,
                borderColor, borderSize, tintColor, tintStrength, parserPluginId, fontFace, null);
    }

    public InheritableTerminalPreferences(String fontFamily, Integer fontSize, TerminalThemeName theme, CursorStyle cursorStyle,
                                          FontRenderingMode fontRenderingMode, Integer scrollbackSize, PastePolicy pastePolicy,
                                          String borderColor, Integer borderSize, String tintColor, Integer tintStrength,
                                          String parserPluginId) {
        this(fontFamily, fontSize, theme, cursorStyle, fontRenderingMode, scrollbackSize, pastePolicy,
                borderColor, borderSize, tintColor, tintStrength, parserPluginId, null);
    }

    public InheritableTerminalPreferences(
            String fontFamily,
            Integer fontSize,
            TerminalThemeName theme,
            CursorStyle cursorStyle,
            FontRenderingMode fontRenderingMode,
            Integer scrollbackSize,
            PastePolicy pastePolicy,
            String borderColor,
            Integer borderSize,
            String tintColor,
            Integer tintStrength
    ) {
        this(fontFamily, fontSize, theme, cursorStyle, fontRenderingMode, scrollbackSize, pastePolicy, borderColor, borderSize, tintColor, tintStrength, null);
    }

    public InheritableTerminalPreferences {
        if (fontFace != null && fontFace.isBlank()) fontFace = null;
        if (fontFamily != null && fontFamily.isBlank()) {
            fontFamily = null;
        }
        if (fontSize != null && fontSize <= 0) {
            throw new IllegalArgumentException("Font size must be positive");
        }
        if (scrollbackSize != null && scrollbackSize < 0) {
            throw new IllegalArgumentException("Scrollback size must not be negative");
        }
        if (borderSize != null && borderSize < 0) {
            throw new IllegalArgumentException("Terminal border size must not be negative");
        }
        if (tintStrength != null && (tintStrength < 0 || tintStrength > 100)) {
            throw new IllegalArgumentException("Terminal tint strength must be between 0 and 100");
        }
        if (parserPluginId != null && parserPluginId.isBlank()) {
            parserPluginId = null;
        }
        borderColor = normalizedColor(borderColor, "Terminal border color");
        tintColor = normalizedColor(tintColor, "Terminal tint color");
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

    public InheritableTerminalPreferences(
            String fontFamily,
            Integer fontSize,
            TerminalThemeName theme,
            CursorStyle cursorStyle,
            Integer scrollbackSize,
            PastePolicy pastePolicy,
            String borderColor,
            Integer borderSize,
            String tintColor,
            Integer tintStrength
    ) {
        this(fontFamily, fontSize, theme, cursorStyle, null, scrollbackSize, pastePolicy, borderColor, borderSize, tintColor, tintStrength, null);
    }

    /**
     * Handles the empty operation.
     */
    public static InheritableTerminalPreferences empty() {
        return new InheritableTerminalPreferences(null, null, null, null, null, null, null, null, null, null, null, null);
    }

    /**
     * Handles the apply to operation.
     */
    public TerminalPreferences applyTo(TerminalPreferences base) {
        TerminalPreferences fallback = base == null ? TerminalPreferences.defaults() : base;
        return new TerminalPreferences(
                fontFamily == null ? fallback.fontFamily() : fontFamily,
                fontSize == null ? fallback.fontSize() : fontSize,
                theme == null ? fallback.theme() : theme,
                cursorStyle == null ? fallback.cursorStyle() : cursorStyle,
                fontRenderingMode == null ? fallback.fontRenderingMode() : fontRenderingMode,
                scrollbackSize == null ? fallback.scrollbackSize() : scrollbackSize,
                pastePolicy == null ? fallback.pastePolicy() : pastePolicy,
                borderColor == null ? fallback.borderColor() : borderColor,
                borderSize == null ? fallback.borderSize() : borderSize,
                tintColor == null ? fallback.tintColor() : tintColor,
                tintStrength == null ? fallback.tintStrength() : tintStrength,
                parserPluginId == null ? fallback.parserPluginId() : parserPluginId, fallback.padding(),
                resolveFontFace(fontFamily, fontFace, fallback.fontFace()),
                shellTimeout == null ? fallback.shellTimeout() : shellTimeout);
    }

    public InheritableTerminalPreferences withShellTimeout(ShellTimeoutSettings policy) {
        return new InheritableTerminalPreferences(fontFamily, fontSize, theme, cursorStyle, fontRenderingMode,
                scrollbackSize, pastePolicy, borderColor, borderSize, tintColor, tintStrength, parserPluginId,
                fontFace, policy);
    }

    public static String resolveFontFace(String familyOverride, String faceOverride, String inheritedFace) {
        return familyOverride == null && faceOverride == null ? inheritedFace : faceOverride;
    }
}
