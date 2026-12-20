package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.settings.CursorStyle;
import cz.auderis.audatty.settings.FontRenderingMode;
import cz.auderis.audatty.settings.TerminalThemeName;
import cz.auderis.corusco.annotations.form.CoruscoForm;
import cz.auderis.corusco.annotations.form.RadioGroup;
import cz.auderis.corusco.annotations.form.TextField;
import cz.auderis.corusco.annotations.validation.IntRange;
import cz.auderis.corusco.annotations.validation.Required;

import static cz.auderis.audatty.settings.TerminalPreferences.MIN_SCROLLBACK_ROWS;

/**
 * Corusco form source for terminal visual application preferences.
 */
@CoruscoForm(id = "preferences/application/visual")
record ApplicationVisualPreferencesEdit(
        @TextField @Required String terminalFontFamily,
        @TextField @Required @IntRange(min = 6, max = 72) int terminalFontSize,
        @TextField String terminalFontFace,
        @RadioGroup TerminalThemeName theme,
        @RadioGroup CursorStyle cursorStyle,
        @RadioGroup FontRenderingMode fontRenderingMode,
        @TextField @Required @IntRange(min = MIN_SCROLLBACK_ROWS, max = 1_000_000) int scrollbackSize,
        @TextField @Required @IntRange(min = 0, max = 32) int terminalPadding
) {
}
