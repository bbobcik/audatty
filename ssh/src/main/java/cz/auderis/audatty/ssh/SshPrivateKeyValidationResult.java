package cz.auderis.audatty.ssh;

/**
 * Carries ssh private key validation result data across SSH transport boundaries.
 */

public record SshPrivateKeyValidationResult(boolean valid, String message) {

    /**
     * Handles the valid operation.
     */
    public static SshPrivateKeyValidationResult valid(String message) {
        return new SshPrivateKeyValidationResult(true, message);
    }

    /**
     * Handles the invalid operation.
     */
    public static SshPrivateKeyValidationResult invalid(String message) {
        return new SshPrivateKeyValidationResult(false, message);
    }
}
