package cz.auderis.audatty.settings;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import cz.auderis.audatty.settings.SessionAttentionSettings.SoundCue;
import cz.auderis.audatty.settings.SessionAttentionSettings.SoundMode;

/** Profile policy for the shell's primary-prompt timeout. */
public record ShellTimeoutSettings(Source source, int fixedSeconds, int warningSeconds, Hold hold,
                                   long holdSeconds, String action, SoundCue warningSound,
                                   boolean protectDetachedTmux) {
    public enum Source { FROM_SHELL, FIXED }

    public enum Hold { OFF, ON_DISPLAY_SLEEP, WHEN_UNATTENDED }

    public static final int DEFAULT_WARNING_SECONDS = 120;
    public static final int DEFAULT_HOLD_SECONDS = 900;
    public static final int MAX_SECONDS = 86_400;

    public ShellTimeoutSettings {
        if (warningSound == null) warningSound = SoundCue.NONE;
        if (source == null) source = Source.FROM_SHELL;
        if (hold == null) hold = Hold.OFF;
        if (warningSeconds == 0) warningSeconds = DEFAULT_WARNING_SECONDS;
        if (holdSeconds == 0) holdSeconds = DEFAULT_HOLD_SECONDS;
        if (action == null || action.isBlank()) action = "default";
        if (fixedSeconds < 0 || fixedSeconds > MAX_SECONDS || source == Source.FIXED && fixedSeconds == 0) {
            throw new IllegalArgumentException("Enter a fixed timeout from 1 to 86400 seconds.");
        }
        if (warningSeconds < 1 || warningSeconds > MAX_SECONDS) {
            throw new IllegalArgumentException("Enter a warning duration from 1 to 86400 seconds.");
        }
        if (holdSeconds < 1) throw new IllegalArgumentException("Enter a positive hold duration in whole seconds.");
        if (!action.matches("[a-zA-Z_][a-zA-Z0-9_]{0,63}")) {
            throw new IllegalArgumentException("Enter a shell function name containing letters, digits or underscores.");
        }
    }

    public ShellTimeoutSettings(Source source, int fixedSeconds, int warningSeconds, Hold hold,
                                 long holdSeconds, String action, boolean backgroundSound, boolean protectDetachedTmux) {
        this(source, fixedSeconds, warningSeconds, hold, holdSeconds, action,
                backgroundSound ? SoundCue.DEFAULT : SoundCue.NONE, protectDetachedTmux);
    }

    @JsonCreator
    private static ShellTimeoutSettings read(@JsonProperty("source") Source source, @JsonProperty("fixedSeconds") int fixedSeconds,
            @JsonProperty("warningSeconds") int warningSeconds, @JsonProperty("hold") Hold hold,
            @JsonProperty("holdSeconds") long holdSeconds, @JsonProperty("action") String action,
            @JsonProperty("warningSound") SoundCue warningSound, @JsonProperty("backgroundSound") boolean legacySound,
            @JsonProperty("protectDetachedTmux") boolean protectDetachedTmux) {
        return new ShellTimeoutSettings(source, fixedSeconds, warningSeconds, hold, holdSeconds, action,
                warningSound == null && legacySound ? SoundCue.DEFAULT : warningSound, protectDetachedTmux);
    }

    public boolean backgroundSound() { return warningSound.mode() != SoundMode.NONE; }

    public static ShellTimeoutSettings defaults() {
        return new ShellTimeoutSettings(null, 0, 0, null, 0, null, false, false);
    }
}
