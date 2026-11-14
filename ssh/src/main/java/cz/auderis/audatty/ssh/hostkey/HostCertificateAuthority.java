package cz.auderis.audatty.ssh.hostkey;

import java.security.PublicKey;
import java.util.Objects;
import java.util.Set;

/** Explicit trust for one CA, endpoint and exact certificate principal; serials are unsigned SSH values. */
public record HostCertificateAuthority(
        String host, int port, String principal, PublicKey authorityKey, Set<Long> revokedSerials
) {
    public HostCertificateAuthority {
        HostKeyAddress endpoint = new HostKeyAddress(host, port);
        host = endpoint.host();
        requireExactName(host);
        requireExactName(principal);
        // Snapshot a supported raw public key, never another certificate or a mutable key wrapper.
        authorityKey = HostKeyIdentity.fromPublicKey(host, port, Objects.requireNonNull(authorityKey)).publicKey();
        revokedSerials = Set.copyOf(revokedSerials);
    }

    HostKeyAddress address() {
        return new HostKeyAddress(host, port);
    }

    private static void requireExactName(String name) {
        if (name == null || name.isBlank() || name.codePoints().anyMatch(c -> Character.isWhitespace(c)
                || Character.isISOControl(c) || "*?!,|".indexOf(c) >= 0)) {
            throw new IllegalArgumentException("Host CA trust requires an exact endpoint and principal");
        }
    }
}
