package cz.auderis.audatty.ssh;

public record SshShellSessionEvent(SshShellSessionEventType type, byte[] bytes, String message) {

    public SshShellSessionEvent {
        if (type == null) {
            throw new IllegalArgumentException("SSH shell session event type must be specified");
        }
        bytes = bytes == null ? new byte[0] : bytes.clone();
        message = message == null ? "" : message;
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

    public static SshShellSessionEvent failure(Throwable failure) {
        return new SshShellSessionEvent(SshShellSessionEventType.FAILURE, new byte[0], failure.getMessage());
    }
}
