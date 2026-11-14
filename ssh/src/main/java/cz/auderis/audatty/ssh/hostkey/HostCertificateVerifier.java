package cz.auderis.audatty.ssh.hostkey;

import org.apache.sshd.common.config.keys.KeyUtils;
import org.apache.sshd.common.config.keys.OpenSshCertificate;
import org.apache.sshd.common.signature.BuiltinSignatures;
import org.apache.sshd.common.util.buffer.ByteArrayBuffer;

import java.io.IOException;
import java.time.Clock;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** Certificate validation stays separate from raw-key pin storage and first-use decisions. */
final class HostCertificateVerifier {
    private static final Set<String> SIGNATURE_ALGORITHMS = Set.of(
            "ssh-ed25519", "rsa-sha2-256", "rsa-sha2-512",
            "ecdsa-sha2-nistp256", "ecdsa-sha2-nistp384", "ecdsa-sha2-nistp521");

    private final Map<HostKeyAddress, HostCertificateAuthority> authorities;
    private final Clock clock;

    HostCertificateVerifier(Collection<HostCertificateAuthority> authorities, Clock clock) {
        var bindings = new HashMap<HostKeyAddress, HostCertificateAuthority>();
        for (var authority : authorities) {
            if (bindings.putIfAbsent(authority.address(), authority) != null) {
                throw new IllegalArgumentException("Only one explicit host CA binding is supported per endpoint");
            }
        }
        this.authorities = Map.copyOf(bindings);
        this.clock = clock;
    }

    static OpenSshCertificate snapshot(OpenSshCertificate certificate) throws IOException {
        try {
            // Re-parse the actual fields so a mutable certificate cannot carry a stale signed message.
            var buffer = new ByteArrayBuffer();
            buffer.putRawPublicKey(certificate);
            return (OpenSshCertificate) new ByteArrayBuffer(buffer.getCompactData()).getRawPublicKey();
        } catch (Exception invalid) {
            throw new IOException("Could not decode presented SSH host certificate");
        }
    }

    boolean accepts(HostKeyAddress endpoint, OpenSshCertificate certificate) {
        var authority = authorities.get(endpoint);
        if (authority == null) {
            return false;
        }
        try {
            if (certificate.getType() != OpenSshCertificate.Type.HOST
                    || !OpenSshCertificate.isValidAt(certificate, clock.instant())
                    || !certificate.getCriticalOptions().isEmpty()
                    || certificate.getPrincipals().isEmpty()
                    || !certificate.getPrincipals().contains(authority.principal())
                    || certificate.getPrincipals().stream().anyMatch(p -> p.contains("*") || p.contains("?"))
                    || !KeyUtils.compareKeys(authority.authorityKey(), certificate.getCaPubKey())
                    || authority.revokedSerials().contains(certificate.getSerial())) {
                return false;
            }
            String algorithm = certificate.getSignatureAlgorithm();
            if (!SIGNATURE_ALGORITHMS.contains(algorithm)
                    || !KeyUtils.getKeyType(authority.authorityKey()).equals(KeyUtils.getCanonicalKeyType(algorithm))) {
                return false;
            }
            var factory = BuiltinSignatures.fromFactoryName(algorithm);
            if (factory == null || !factory.isSupported()) {
                return false;
            }
            var signature = factory.create();
            signature.initVerifier(null, authority.authorityKey());
            signature.update(null, certificate.getMessage());
            return signature.verify(null, certificate.getSignature());
        } catch (Exception invalid) {
            // Never log certificate contents, principals, IDs or signature material supplied by the peer.
            return false;
        }
    }
}
