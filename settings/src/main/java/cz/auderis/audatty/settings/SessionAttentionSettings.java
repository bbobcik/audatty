package cz.auderis.audatty.settings;

public record SessionAttentionSettings(Trigger trigger, Activity activity, int silenceSeconds,
                                       int acknowledgementSeconds, boolean flash, boolean icon, boolean sound) {
    public enum Trigger { EITHER, OSC, ACTIVITY }
    public enum Activity { ANY_OUTPUT, CONTENT, NEW_LINES }

    public static final SessionAttentionSettings DEFAULTS = new SessionAttentionSettings(
            Trigger.EITHER, Activity.CONTENT, 30, 15, true, true, false);

    public SessionAttentionSettings {
        if (trigger == null) trigger = Trigger.EITHER;
        if (activity == null) activity = Activity.CONTENT;
        if (silenceSeconds <= 0) silenceSeconds = 30;
        if (acknowledgementSeconds <= 0) acknowledgementSeconds = 15;
    }
}
