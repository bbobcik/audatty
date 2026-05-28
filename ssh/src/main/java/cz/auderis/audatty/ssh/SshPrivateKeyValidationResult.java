package cz.auderis.audatty.ssh;

public record SshPrivateKeyValidationResult(boolean valid, String message) {

    public static SshPrivateKeyValidationResult valid(String message) {
        return new SshPrivateKeyValidationResult(true, message);
    }

    public static SshPrivateKeyValidationResult invalid(String message) {
        return new SshPrivateKeyValidationResult(false, message);
    }
}
