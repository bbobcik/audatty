package cz.auderis.audatty.settings;

/**
 * Saved-server SSH transport keepalive settings.
 *
 * @param enabled         whether SSH protocol keepalive is enabled
 * @param intervalSeconds interval between SSH keepalive messages
 */
public record SshKeepaliveSettings(boolean enabled, int intervalSeconds) {

    private static final int DEFAULT_INTERVAL_SECONDS = 60;

    public SshKeepaliveSettings {
        if (intervalSeconds <= 0) {
            intervalSeconds = DEFAULT_INTERVAL_SECONDS;
        }
    }

    /**
     * Returns disabled default SSH keepalive settings.
     *
     * @return disabled settings
     */
    public static SshKeepaliveSettings disabled() {
        return new SshKeepaliveSettings(false, DEFAULT_INTERVAL_SECONDS);
    }

}
