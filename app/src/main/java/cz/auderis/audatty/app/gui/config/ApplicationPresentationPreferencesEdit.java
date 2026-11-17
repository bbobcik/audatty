package cz.auderis.audatty.app.gui.config;

import cz.auderis.corusco.annotations.form.CheckBox;
import cz.auderis.corusco.annotations.form.CoruscoForm;
import cz.auderis.corusco.annotations.form.TextField;
import cz.auderis.corusco.annotations.validation.IntRange;
import cz.auderis.corusco.annotations.validation.Regex;
import cz.auderis.corusco.annotations.validation.Required;

/**
 * Corusco form source for presentation-window application preferences.
 */
@CoruscoForm(id = "preferences/application/presentation")
record ApplicationPresentationPreferencesEdit(
        @TextField @Required String titleFontFamily,
        @TextField @Required @IntRange(min = 6, max = 96) int titleFontSize,
        @TextField String titleFontFace,
        @TextField @Regex("#[0-9a-fA-F]{6}") String titleForegroundColor,
        @TextField @Regex("#[0-9a-fA-F]{6}") String titleBackgroundColor,
        @CheckBox boolean showSpecialKeys
) {
}
