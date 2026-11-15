package cz.auderis.audatty.settings;

import java.util.Objects;

/** Application preferences for desktop lifecycle and command-history presentation. */
public record SystemPreferences(WakePolicy wakePolicy, CommandHistorySettings commandHistory) {
    public SystemPreferences {
        wakePolicy = Objects.requireNonNullElse(wakePolicy, WakePolicy.REMAIN_DISCONNECTED);
        commandHistory = Objects.requireNonNullElseGet(commandHistory, CommandHistorySettings::defaults);
    }

    public static SystemPreferences defaults() {
        return new SystemPreferences(null, null);
    }

    public enum WakePolicy { REMAIN_DISCONNECTED, IF_IP_UNCHANGED, ALWAYS }
}
