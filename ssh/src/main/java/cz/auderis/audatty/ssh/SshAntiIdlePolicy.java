package cz.auderis.audatty.ssh;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * Runtime shell anti-idle policy carried with SSH connection parameters.
 *
 * @param enabled  whether shell anti-idle is active
 * @param interval interval between anti-idle writes
 * @param sequence text sent to the remote shell when anti-idle fires
 */
public record SshAntiIdlePolicy(boolean enabled, Duration interval, String sequence) {

    public SshAntiIdlePolicy {
        if (interval == null || interval.isZero() || interval.isNegative()) {
            throw new IllegalArgumentException("Anti-idle interval must be positive");
        }
        if (sequence == null) {
            sequence = "";
        }
    }

    /**
     * Returns a disabled anti-idle policy.
     *
     * @return disabled policy
     */
    public static SshAntiIdlePolicy disabled() {
        return new SshAntiIdlePolicy(false, Duration.ofMinutes(5), "");
    }

    /**
     * Returns whether this policy can emit shell input.
     *
     * @return {@code true} when enabled and the sequence is not empty
     */
    public boolean canEmit() {
        return enabled && !sequence.isEmpty();
    }

    /**
     * Encodes the configured anti-idle sequence as UTF-8 bytes.
     *
     * @return encoded sequence
     */
    public byte[] encodedSequence() {
        return sequence.getBytes(StandardCharsets.UTF_8);
    }

}
