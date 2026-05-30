package cz.auderis.audatty.settings;

/**
 * Saved-server shell anti-idle settings.
 *
 * @param enabled         whether shell anti-idle is active for sessions launched from the saved server
 * @param intervalSeconds interval between anti-idle sends
 * @param sequence        text sent to the remote shell when anti-idle fires
 */
public record AntiIdleSettings(boolean enabled, int intervalSeconds, String sequence) {

    private static final int DEFAULT_INTERVAL_SECONDS = 300;

    public AntiIdleSettings {
        if (intervalSeconds <= 0) {
            intervalSeconds = DEFAULT_INTERVAL_SECONDS;
        }
        if (sequence == null) {
            sequence = "";
        }
    }

    /**
     * Returns disabled default anti-idle settings.
     *
     * @return disabled settings
     */
    public static AntiIdleSettings disabled() {
        return new AntiIdleSettings(false, DEFAULT_INTERVAL_SECONDS, "");
    }

}
