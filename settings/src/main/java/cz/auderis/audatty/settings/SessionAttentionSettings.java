package cz.auderis.audatty.settings;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

public record SessionAttentionSettings(Trigger trigger, Activity activity, int silenceSeconds,
                                       int acknowledgementSeconds, boolean flash, boolean icon, SoundCue soundCue) {
    public enum Trigger { EITHER, OSC, ACTIVITY }
    public enum Activity { ANY_OUTPUT, CONTENT, NEW_LINES }
    public enum SoundMode { NONE, DEFAULT, CUSTOM }

    public record SoundCue(SoundMode mode, String file) {
        public static final SoundCue NONE = new SoundCue(SoundMode.NONE, null);
        public static final SoundCue DEFAULT = new SoundCue(SoundMode.DEFAULT, null);

        public SoundCue {
            if (mode == null || mode == SoundMode.CUSTOM && (file == null || file.isBlank())) mode = SoundMode.NONE;
            if (mode != SoundMode.CUSTOM) file = null;
        }
    }

    public static final SessionAttentionSettings DEFAULTS = new SessionAttentionSettings(
            Trigger.EITHER, Activity.CONTENT, 30, 15, true, true, false);

    public SessionAttentionSettings {
        if (trigger == null) trigger = Trigger.EITHER;
        if (activity == null) activity = Activity.CONTENT;
        if (silenceSeconds <= 0) silenceSeconds = 30;
        if (acknowledgementSeconds <= 0) acknowledgementSeconds = 15;
        if (soundCue == null) soundCue = SoundCue.NONE;
    }

    public SessionAttentionSettings(Trigger trigger, Activity activity, int silenceSeconds, int acknowledgementSeconds,
                                    boolean flash, boolean icon, boolean sound) {
        this(trigger, activity, silenceSeconds, acknowledgementSeconds, flash, icon, sound ? SoundCue.DEFAULT : SoundCue.NONE);
    }

    @JsonCreator
    private static SessionAttentionSettings read(@JsonProperty("trigger") Trigger trigger,
            @JsonProperty("activity") Activity activity, @JsonProperty("silenceSeconds") int silenceSeconds,
            @JsonProperty("acknowledgementSeconds") int acknowledgementSeconds, @JsonProperty("flash") boolean flash,
            @JsonProperty("icon") boolean icon, @JsonProperty("soundCue") SoundCue soundCue,
            @JsonProperty("sound") boolean legacySound) {
        return new SessionAttentionSettings(trigger, activity, silenceSeconds, acknowledgementSeconds, flash, icon,
                soundCue == null && legacySound ? SoundCue.DEFAULT : soundCue);
    }

    public boolean sound() { return soundCue.mode() != SoundMode.NONE; }
}
