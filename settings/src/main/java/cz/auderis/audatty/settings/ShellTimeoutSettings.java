package cz.auderis.audatty.settings;

/** Profile policy for the shell's primary-prompt timeout. */
public record ShellTimeoutSettings(Source source, int fixedSeconds, int warningSeconds, Hold hold,
                                   int holdSeconds, String action, boolean backgroundSound,
                                   boolean protectDetachedTmux) {
    public enum Source { FROM_SHELL, FIXED }

    public enum Hold { OFF, ON_DISPLAY_SLEEP, WHEN_UNATTENDED }

    public static final int DEFAULT_WARNING_SECONDS = 120;
    public static final int DEFAULT_HOLD_SECONDS = 900;
    public static final int MAX_SECONDS = 86_400;

    public ShellTimeoutSettings {
        if (source == null) source = Source.FROM_SHELL;
        if (hold == null) hold = Hold.OFF;
        if (warningSeconds == 0) warningSeconds = DEFAULT_WARNING_SECONDS;
        if (holdSeconds == 0) holdSeconds = DEFAULT_HOLD_SECONDS;
        if (action == null || action.isBlank()) action = "default";
        if (fixedSeconds < 0 || fixedSeconds > MAX_SECONDS || source == Source.FIXED && fixedSeconds == 0) {
            throw new IllegalArgumentException("Enter a fixed timeout from 1 to 86400 seconds.");
        }
        if (warningSeconds < 1 || warningSeconds > MAX_SECONDS || holdSeconds < 1 || holdSeconds > MAX_SECONDS) {
            throw new IllegalArgumentException("Enter warning and hold durations from 1 to 86400 seconds.");
        }
        if (!action.matches("[a-zA-Z_][a-zA-Z0-9_]{0,63}")) {
            throw new IllegalArgumentException("Enter a shell function name containing letters, digits or underscores.");
        }
    }

    public static ShellTimeoutSettings defaults() {
        return new ShellTimeoutSettings(null, 0, 0, null, 0, null, false, false);
    }
}
