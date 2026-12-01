package cz.auderis.audatty.settings;

import java.util.Objects;

/** Application preferences for desktop lifecycle and command-history presentation. */
public record SystemPreferences(WakePolicy wakePolicy, CommandHistorySettings commandHistory, int gestureIntervalMillis,
                                SessionAttentionSettings sessionAttention, SftpNavigationPreferences sftpNavigation) {
    public static final int DEFAULT_GESTURE_INTERVAL_MILLIS = 250;
    public static final int MAX_GESTURE_INTERVAL_MILLIS = 5_000;

    public SystemPreferences(WakePolicy wakePolicy, CommandHistorySettings commandHistory) {
        this(wakePolicy, commandHistory, DEFAULT_GESTURE_INTERVAL_MILLIS);
    }

    public SystemPreferences(WakePolicy wakePolicy, CommandHistorySettings commandHistory, int gestureIntervalMillis) {
        this(wakePolicy, commandHistory, gestureIntervalMillis, SessionAttentionSettings.DEFAULTS);
    }

    public SystemPreferences(WakePolicy wakePolicy, CommandHistorySettings commandHistory, int gestureIntervalMillis,
                             SessionAttentionSettings sessionAttention) {
        this(wakePolicy, commandHistory, gestureIntervalMillis, sessionAttention, null);
    }

    public SystemPreferences {
        sessionAttention = Objects.requireNonNullElse(sessionAttention, SessionAttentionSettings.DEFAULTS);
        sftpNavigation = Objects.requireNonNullElseGet(sftpNavigation, SftpNavigationPreferences::empty);
        wakePolicy = Objects.requireNonNullElse(wakePolicy, WakePolicy.REMAIN_DISCONNECTED);
        commandHistory = Objects.requireNonNullElseGet(commandHistory, CommandHistorySettings::defaults);
        if (gestureIntervalMillis < 1 || gestureIntervalMillis > MAX_GESTURE_INTERVAL_MILLIS) {
            gestureIntervalMillis = DEFAULT_GESTURE_INTERVAL_MILLIS;
        }
    }

    public SystemPreferences withSessionAttention(SessionAttentionSettings attention) {
        return new SystemPreferences(wakePolicy, commandHistory, gestureIntervalMillis, attention, sftpNavigation);
    }

    public SystemPreferences withSftpNavigation(SftpNavigationPreferences navigation) {
        return new SystemPreferences(wakePolicy, commandHistory, gestureIntervalMillis, sessionAttention, navigation);
    }

    public static SystemPreferences defaults() {
        return new SystemPreferences(null, null);
    }

    public enum WakePolicy { REMAIN_DISCONNECTED, IF_IP_UNCHANGED, ALWAYS }
}
