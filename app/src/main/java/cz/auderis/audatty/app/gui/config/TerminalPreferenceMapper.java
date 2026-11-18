package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.app.gui.dialog.FixedWidthFonts;
import cz.auderis.audatty.app.gui.dialog.FontChoice;
import cz.auderis.audatty.settings.CursorStyle;
import cz.auderis.audatty.settings.FontRenderingMode;
import cz.auderis.audatty.settings.PastePolicy;
import cz.auderis.audatty.settings.TerminalPreferences;
import cz.auderis.audatty.settings.TerminalThemeName;
import cz.auderis.audatty.terminal.swing.TerminalCursorStyle;
import cz.auderis.audatty.terminal.swing.TerminalFontRendering;
import cz.auderis.audatty.terminal.swing.TerminalPanelPreferences;
import cz.auderis.audatty.terminal.swing.TerminalPastePolicy;
import cz.auderis.audatty.terminal.swing.TerminalTheme;
import java.awt.Color;
import java.util.Optional;

/** Maps persisted terminal appearance and input preferences to the Swing terminal. */
public final class TerminalPreferenceMapper {
    private TerminalPreferenceMapper() {}

    public static TerminalPanelPreferences from(TerminalPreferences preferences) {
        TerminalTheme theme = preferences.theme() == TerminalThemeName.LIGHT ? TerminalTheme.light() : TerminalTheme.dark();
        return new TerminalPanelPreferences(preferences.fontFamily(), preferences.fontSize(), theme,
                toTerminalCursorStyle(preferences.cursorStyle()), toTerminalFontRendering(preferences.fontRenderingMode()),
                toTerminalPastePolicy(preferences.pastePolicy()), parseColor(preferences.borderColor()).orElse(null),
                preferences.borderSize() == null ? 0 : preferences.borderSize(), parseColor(preferences.tintColor()).orElse(null),
                preferences.tintStrength() == null ? 0 : preferences.tintStrength(), preferences.padding(),
                FixedWidthFonts.resolve(FontChoice.terminal(preferences)).font());
    }

    public static TerminalPanelPreferences visuals(TerminalPreferences source, TerminalPanelPreferences current) {
        var mapped = from(source);
        return new TerminalPanelPreferences(mapped.fontFamily(), mapped.fontSize(), mapped.theme(), mapped.cursorStyle(),
                mapped.fontRendering(), current.pastePolicy(), mapped.borderColor(), mapped.borderSize(), mapped.tintColor(),
                mapped.tintStrength(), mapped.padding(), mapped.font());
    }

    /**
     * Converts the current state into the to terminal cursor style representation.
     */
    private static TerminalCursorStyle toTerminalCursorStyle(CursorStyle cursorStyle) {
        return switch (cursorStyle) {
            case BLOCK -> TerminalCursorStyle.BLOCK;
            case UNDERLINE -> TerminalCursorStyle.UNDERLINE;
            case BAR -> TerminalCursorStyle.BAR;
        };
    }

    /**
     * Converts the current state into the to terminal font rendering representation.
     */
    private static TerminalFontRendering toTerminalFontRendering(FontRenderingMode fontRenderingMode) {
        return switch (fontRenderingMode) {
            case NORMAL -> TerminalFontRendering.NORMAL;
            case ANTIALIAS -> TerminalFontRendering.ANTIALIAS;
            case CLEAR_TYPE -> TerminalFontRendering.CLEAR_TYPE;
        };
    }

    /**
     * Converts the current state into the to terminal paste policy representation.
     */
    private static TerminalPastePolicy toTerminalPastePolicy(PastePolicy pastePolicy) {
        return switch (pastePolicy) {
            case CONFIRM_MULTILINE -> TerminalPastePolicy.CONFIRM_MULTILINE;
            case PASTE_IMMEDIATELY -> TerminalPastePolicy.PASTE_IMMEDIATELY;
            case REJECT_MULTILINE -> TerminalPastePolicy.REJECT_MULTILINE;
        };
    }

    /**
     * Parses the parse color value from user or protocol input.
     */
    private static Optional<Color> parseColor(String text) {
        if (text == null || text.isBlank()) {
            return Optional.empty();
        }
        return Optional.of(Color.decode(text));
    }

}
