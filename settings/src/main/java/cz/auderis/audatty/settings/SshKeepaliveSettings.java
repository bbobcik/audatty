package cz.auderis.audatty.settings;

/**
 * Saved-server SSH transport keepalive settings.
 *
 * @param enabled         whether to override the internal shell heartbeat interval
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
     * Keeps the internal interval in effect until a custom interval is enabled.
     *
     * @return settings with the custom interval disabled
     */
    public static SshKeepaliveSettings disabled() {
        return new SshKeepaliveSettings(false, DEFAULT_INTERVAL_SECONDS);
    }

}
