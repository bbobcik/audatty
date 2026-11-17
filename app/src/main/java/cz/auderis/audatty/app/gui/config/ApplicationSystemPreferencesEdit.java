package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.settings.CommandHistorySettings;
import cz.auderis.audatty.settings.SystemPreferences;
import cz.auderis.audatty.settings.SystemPreferences.WakePolicy;
import cz.auderis.corusco.annotations.form.CoruscoForm;
import cz.auderis.corusco.annotations.form.RadioGroup;
import cz.auderis.corusco.annotations.form.TextField;
import cz.auderis.corusco.annotations.validation.Regex;
import cz.auderis.corusco.annotations.validation.IntRange;
import cz.auderis.corusco.annotations.validation.Required;

@CoruscoForm(id = "preferences/application/system")
record ApplicationSystemPreferencesEdit(
        @RadioGroup WakePolicy wakePolicy,
        @TextField String firstCodes,
        @TextField @Required @Regex("#[0-9a-fA-F]{6}") String firstColor,
        @TextField String secondCodes,
        @TextField @Required @Regex("#[0-9a-fA-F]{6}") String secondColor,
        @TextField @Required @IntRange(min = 1, max = SystemPreferences.MAX_GESTURE_INTERVAL_MILLIS) int gestureIntervalMillis
) {
    static ApplicationSystemPreferencesEdit from(SystemPreferences preferences) {
        var first = preferences.commandHistory().first();
        var second = preferences.commandHistory().second();
        return new ApplicationSystemPreferencesEdit(preferences.wakePolicy(), first.codes(), first.color(),
                second.codes(), second.color(), preferences.gestureIntervalMillis());
    }

    SystemPreferences toPreferences() {
        return new SystemPreferences(wakePolicy, new CommandHistorySettings(
                new CommandHistorySettings.ExitHighlight(firstCodes, firstColor),
                new CommandHistorySettings.ExitHighlight(secondCodes, secondColor)), gestureIntervalMillis);
    }
}
