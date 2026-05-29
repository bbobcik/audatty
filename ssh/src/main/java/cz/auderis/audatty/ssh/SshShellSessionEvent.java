package cz.auderis.audatty.ssh;

import java.util.Map;

public record SshShellSessionEvent(SshShellSessionEventType type, byte[] bytes, String message, Map<String, String> attributes) {

    public SshShellSessionEvent {
        if (type == null) {
            throw new IllegalArgumentException("SSH shell session event type must be specified");
        }
        bytes = bytes == null ? new byte[0] : bytes.clone();
        message = message == null ? "" : message;
        attributes = attributes == null ? Map.of() : Map.copyOf(attributes);
    }

    public SshShellSessionEvent(SshShellSessionEventType type, byte[] bytes, String message) {
        this(type, bytes, message, Map.of());
    }

    @Override
    public byte[] bytes() {
        return bytes.clone();
    }

    public static SshShellSessionEvent output(byte[] bytes) {
        return new SshShellSessionEvent(SshShellSessionEventType.OUTPUT, bytes, "");
    }

    public static SshShellSessionEvent state(SshConnectionState state) {
        return new SshShellSessionEvent(SshShellSessionEventType.STATE, new byte[0], state.name());
    }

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

    public static SshShellSessionEvent failure(Throwable failure) {
        String message = failure.getMessage();
        if (message == null || message.isBlank()) {
            message = failure.getClass().getSimpleName();
        } else {
            message = failure.getClass().getSimpleName() + ": " + message;
        }
        return new SshShellSessionEvent(SshShellSessionEventType.FAILURE, new byte[0], message);
    }
}
