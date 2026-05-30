package cz.auderis.audatty.ssh;

import java.time.Duration;

/**
 * SSH transport keepalive policy carried with SSH connection parameters.
 *
 * @param enabled  whether SSH keepalive is active
 * @param interval interval between SSH keepalive messages
 */
public record SshKeepalivePolicy(boolean enabled, Duration interval) {

    public SshKeepalivePolicy {
        if (interval == null || interval.isZero() || interval.isNegative()) {
            throw new IllegalArgumentException("SSH keepalive interval must be positive");
        }
    }

    /**
     * Returns a disabled SSH keepalive policy.
     *
     * @return disabled policy
     */
    public static SshKeepalivePolicy disabled() {
        return new SshKeepalivePolicy(false, Duration.ofSeconds(60));
    }

}
