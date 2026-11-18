package cz.auderis.audatty.settings;

import java.util.function.Consumer;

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
        ShellTimeoutSettings shellTimeout,
        SessionAttentionSettings notifications
) {
    public InheritableTerminalPreferences(String fontFamily, Integer fontSize, TerminalThemeName theme, CursorStyle cursorStyle,
                                          FontRenderingMode fontRenderingMode, Integer scrollbackSize, PastePolicy pastePolicy,
                                          String borderColor, Integer borderSize, String tintColor, Integer tintStrength,
                                          String parserPluginId, String fontFace, ShellTimeoutSettings shellTimeout) {
        this(fontFamily, fontSize, theme, cursorStyle, fontRenderingMode, scrollbackSize, pastePolicy, borderColor, borderSize,
                tintColor, tintStrength, parserPluginId, fontFace, shellTimeout, null);
    }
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
        return applyTo(base, field -> { });
    }

    TerminalPreferences applyTo(TerminalPreferences base, Consumer<ConnectionSettingField> overridden) {
        TerminalPreferences fallback = base == null ? TerminalPreferences.defaults() : base;
        return new TerminalPreferences(
                select(fontFamily, fallback.fontFamily(), ConnectionSettingField.FONT, overridden),
                select(fontSize, fallback.fontSize(), ConnectionSettingField.SIZE, overridden),
                select(theme, fallback.theme(), ConnectionSettingField.THEME, overridden),
                select(cursorStyle, fallback.cursorStyle(), ConnectionSettingField.CURSOR, overridden),
                select(fontRenderingMode, fallback.fontRenderingMode(), ConnectionSettingField.FONT_RENDERING, overridden),
                select(scrollbackSize, fallback.scrollbackSize(), ConnectionSettingField.SCROLLBACK, overridden),
                select(pastePolicy, fallback.pastePolicy(), ConnectionSettingField.PASTE, overridden),
                select(borderColor, fallback.borderColor(), ConnectionSettingField.BORDER_COLOR, overridden),
                select(borderSize, fallback.borderSize(), ConnectionSettingField.BORDER_SIZE, overridden),
                select(tintColor, fallback.tintColor(), ConnectionSettingField.TINT_COLOR, overridden),
                select(tintStrength, fallback.tintStrength(), ConnectionSettingField.TINT_STRENGTH, overridden),
                select(parserPluginId, fallback.parserPluginId(), ConnectionSettingField.PARSER, overridden), fallback.padding(),
                selectFace(fallback.fontFace(), overridden),
                select(shellTimeout, fallback.shellTimeout(), ConnectionSettingField.SHELL_TIMEOUT, overridden));
    }

    private static <T> T select(T value, T fallback, ConnectionSettingField field, Consumer<ConnectionSettingField> overridden) {
        if (value == null) return fallback;
        overridden.accept(field);
        return value;
    }

    private String selectFace(String inheritedFace, Consumer<ConnectionSettingField> overridden) {
        if (fontFamily != null || fontFace != null) overridden.accept(ConnectionSettingField.FACE);
        return resolveFontFace(fontFamily, fontFace, inheritedFace);
    }

    public InheritableTerminalPreferences withShellTimeout(ShellTimeoutSettings policy) {
        return new InheritableTerminalPreferences(fontFamily, fontSize, theme, cursorStyle, fontRenderingMode,
                scrollbackSize, pastePolicy, borderColor, borderSize, tintColor, tintStrength, parserPluginId,
                fontFace, policy, notifications);
    }

    public InheritableTerminalPreferences withNotifications(SessionAttentionSettings policy) {
        return new InheritableTerminalPreferences(fontFamily, fontSize, theme, cursorStyle, fontRenderingMode,
                scrollbackSize, pastePolicy, borderColor, borderSize, tintColor, tintStrength, parserPluginId,
                fontFace, shellTimeout, policy);
    }

    public InheritableTerminalPreferences withTerminalInput(Integer lines, PastePolicy paste) {
        return new InheritableTerminalPreferences(fontFamily, fontSize, theme, cursorStyle, fontRenderingMode,
                lines, paste, borderColor, borderSize, tintColor, tintStrength, parserPluginId,
                fontFace, shellTimeout, notifications);
    }

    public static String resolveFontFace(String familyOverride, String faceOverride, String inheritedFace) {
        return familyOverride == null && faceOverride == null ? inheritedFace : faceOverride;
    }
}
