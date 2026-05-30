package cz.auderis.audatty.ssh.hostkey;

/**
 * Carries host key verification result data across host-key verification boundaries.
 */

public record HostKeyVerificationResult(
        HostKeyIdentity identity,
        HostKeyVerificationStatus status,
        boolean accepted
) {

    /**
     * Handles the accepted operation.
     */
    public static HostKeyVerificationResult accepted(HostKeyIdentity identity, HostKeyVerificationStatus status) {
        return new HostKeyVerificationResult(identity, status, true);
    }

    /**
     * Handles the rejected operation.
     */
    public static HostKeyVerificationResult rejected(HostKeyIdentity identity, HostKeyVerificationStatus status) {
        return new HostKeyVerificationResult(identity, status, false);
    }
}
