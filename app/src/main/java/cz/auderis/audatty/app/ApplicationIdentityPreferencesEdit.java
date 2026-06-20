package cz.auderis.audatty.app;

import cz.auderis.corusco.annotations.form.CoruscoForm;
import cz.auderis.corusco.annotations.form.TextField;
import cz.auderis.corusco.annotations.validation.Required;

/**
 * Corusco form source for the application identity preferences tab.
 */
@CoruscoForm(id = "preferences/application/identity")
record ApplicationIdentityPreferencesEdit(
        @TextField @Required String applicationName
) {
}
