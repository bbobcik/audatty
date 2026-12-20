package cz.auderis.audatty.ssh;

import java.time.Duration;

/**
 * SSH transport keepalive policy carried with SSH connection parameters.
 *
 * @param enabled  whether a custom SSH keepalive interval is active
 * @param interval interval between SSH keepalive messages
 */
public record SshKeepalivePolicy(boolean enabled, Duration interval) {
    public static final Duration DEFAULT_SHELL_INTERVAL = Duration.ofMinutes(240);

    public Duration effectiveShellInterval() {
        return enabled ? interval : DEFAULT_SHELL_INTERVAL;
    }

    public SshKeepalivePolicy {
        if (interval == null || interval.isZero() || interval.isNegative()) {
            throw new IllegalArgumentException("SSH keepalive interval must be positive");
        }
    }

    /**
     * Disables the custom override, retaining the editor's initial value.
     *
     * @return policy using the internal shell interval
     */
    public static SshKeepalivePolicy disabled() {
        return new SshKeepalivePolicy(false, Duration.ofSeconds(60));
    }

}
