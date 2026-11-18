package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.settings.SessionAttentionSettings;
import cz.auderis.audatty.settings.SessionAttentionSettings.Activity;
import cz.auderis.audatty.settings.SessionAttentionSettings.Trigger;
import cz.auderis.audatty.settings.SessionAttentionSettings.SoundCue;
import cz.auderis.audatty.settings.SessionAttentionSettings.SoundMode;
import cz.auderis.corusco.annotations.form.CheckBox;
import cz.auderis.corusco.annotations.form.CoruscoForm;
import cz.auderis.corusco.annotations.form.RadioGroup;
import cz.auderis.corusco.annotations.form.TextField;
import cz.auderis.corusco.annotations.validation.IntRange;
import cz.auderis.corusco.annotations.validation.Required;

@CoruscoForm(id = "preferences/notifications")
record NotificationPreferencesEdit(
        @RadioGroup Trigger trigger,
        @RadioGroup Activity activity,
        @TextField @Required @IntRange(min = 1, max = Integer.MAX_VALUE) int silenceSeconds,
        @TextField @Required @IntRange(min = 1, max = Integer.MAX_VALUE) int acknowledgementSeconds,
        @CheckBox boolean flash,
        @CheckBox boolean icon,
        @TextField String soundSelection
) {
    static NotificationPreferencesEdit from(SessionAttentionSettings settings) {
        return new NotificationPreferencesEdit(settings.trigger(), settings.activity(), settings.silenceSeconds(),
                settings.acknowledgementSeconds(), settings.flash(), settings.icon(), encodeSound(settings.soundCue()));
    }

    SessionAttentionSettings toSettings() {
        return new SessionAttentionSettings(trigger, activity, silenceSeconds, acknowledgementSeconds, flash, icon,
                decodeSound(soundSelection));
    }

    static String encodeSound(SoundCue cue) {
        return switch (cue.mode()) {
            case NONE -> "none";
            case DEFAULT -> "default";
            case CUSTOM -> "custom:" + cue.file();
        };
    }

    static SoundCue decodeSound(String value) {
        if ("default".equals(value)) return SoundCue.DEFAULT;
        if (value != null && value.startsWith("custom:")) return new SoundCue(SoundMode.CUSTOM, value.substring(7));
        return SoundCue.NONE;
    }
}
