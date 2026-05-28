package cz.auderis.audatty.ssh.hostkey;

public record HostKeyVerificationResult(
        HostKeyIdentity identity,
        HostKeyVerificationStatus status,
        boolean accepted
) {

    public static HostKeyVerificationResult accepted(HostKeyIdentity identity, HostKeyVerificationStatus status) {
        return new HostKeyVerificationResult(identity, status, true);
    }

    public static HostKeyVerificationResult rejected(HostKeyIdentity identity, HostKeyVerificationStatus status) {
        return new HostKeyVerificationResult(identity, status, false);
    }
}
