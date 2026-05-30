package cz.auderis.audatty.ssh;

import java.util.Map;

/**
 * Carries ssh shell session event data across SSH transport boundaries.
 */

public record SshShellSessionEvent(SshShellSessionEventType type, byte[] bytes, String message, Map<String, String> attributes) {

    public SshShellSessionEvent(SshShellSessionEventType type, byte[] bytes, String message) {
        this(type, bytes, message, Map.of());
    }

    public SshShellSessionEvent {
        if (type == null) {
            throw new IllegalArgumentException("SSH shell session event type must be specified");
        }
        bytes = bytes == null ? new byte[0] : bytes.clone();
        message = message == null ? "" : message;
        attributes = attributes == null ? Map.of() : Map.copyOf(attributes);
    }

    /**
     * Handles the output operation.
     */
    public static SshShellSessionEvent output(byte[] bytes) {
        return new SshShellSessionEvent(SshShellSessionEventType.OUTPUT, bytes, "");
    }

    /**
     * Handles the state operation.
     */
    public static SshShellSessionEvent state(SshConnectionState state) {
        return new SshShellSessionEvent(SshShellSessionEventType.STATE, new byte[0], state.name());
    }

    /**
     * Handles the connection step operation.
     */
    public static SshShellSessionEvent connectionStep(String step, String status, String detail) {
        return new SshShellSessionEvent(
                SshShellSessionEventType.CONNECTION_STEP,
                new byte[0],
                step == null ? "" : step,
                Map.of(
                        "step", step == null ? "" : step,
                        "status", status == null ? "" : status,
                        "detail", detail == null ? "" : detail));
    }

    /**
     * Handles the failure operation.
     */
    public static SshShellSessionEvent failure(Throwable failure) {
        String message = failure.getMessage();
        if (message == null || message.isBlank()) {
            message = failure.getClass()
                             .getSimpleName();
        } else {
            message = failure.getClass()
                             .getSimpleName() + ": " + message;
        }
        return new SshShellSessionEvent(SshShellSessionEventType.FAILURE, new byte[0], message);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public byte[] bytes() {
        return bytes.clone();
    }
}
