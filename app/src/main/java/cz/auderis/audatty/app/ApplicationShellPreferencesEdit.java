package cz.auderis.audatty.app;

import cz.auderis.audatty.settings.PastePolicy;
import cz.auderis.corusco.annotations.form.CoruscoForm;
import cz.auderis.corusco.annotations.form.RadioGroup;

/**
 * Corusco form source for shell integration application preferences.
 */
@CoruscoForm(id = "preferences/application/shell")
record ApplicationShellPreferencesEdit(
        @RadioGroup PastePolicy pastePolicy
) {
}
