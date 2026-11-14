package cz.auderis.audatty.ssh.hostkey;

import org.apache.sshd.common.config.keys.KeyUtils;
import org.apache.sshd.common.digest.BuiltinDigests;
import org.apache.sshd.common.util.security.SecurityUtils;

import java.security.GeneralSecurityException;
import java.security.PublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/** An SSH peer's public key stored in Audatty's original X.509 format. */
public record HostKeyIdentity(String host, int port, String algorithm, String encodedKey) {

    public HostKeyIdentity {
        HostKeyAddress address = new HostKeyAddress(host, port);
        host = address.host();
        if (algorithm == null || algorithm.isBlank() || encodedKey == null || encodedKey.isBlank()) {
            throw new IllegalArgumentException("Missing SSH host key");
        }
        byte[] keyBytes = Base64.getDecoder().decode(encodedKey);
        decodePublicKey(algorithm, keyBytes);
        encodedKey = Base64.getEncoder().encodeToString(keyBytes);
    }

    public static HostKeyIdentity fromPublicKey(String host, int port, PublicKey key) {
        byte[] encoded = key.getEncoded();
        if (encoded == null) {
            throw new IllegalArgumentException("SSH host key has no X.509 encoding");
        }
        return new HostKeyIdentity(host, port, key.getAlgorithm(), Base64.getEncoder().encodeToString(encoded));
    }

    private static PublicKey decodePublicKey(String algorithm, byte[] encoded) {
        try {
            var key = SecurityUtils.getKeyFactory(algorithm).generatePublic(new X509EncodedKeySpec(encoded));
            if (KeyUtils.getKeyType(key) != null) {
                return key;
            }
        } catch (GeneralSecurityException exception) {
            throw new IllegalArgumentException("Invalid encoded SSH host key", exception);
        }
        throw new IllegalArgumentException("Unsupported SSH host key type");
    }

    HostKeyAddress address() {
        return new HostKeyAddress(host, port);
    }

    PublicKey publicKey() {
        return decodePublicKey(algorithm, Base64.getDecoder().decode(encodedKey));
    }

    boolean sameKey(HostKeyIdentity other) {
        // Provider algorithm names can differ for the same valid X.509 key.
        return encodedKey.equals(other.encodedKey);
    }

    public String hostAndPort() {
        return address().toString();
    }

    public KeyDetails keyDetails() {
        PublicKey key = decodePublicKey(algorithm, Base64.getDecoder().decode(encodedKey));
        String fingerprint = KeyUtils.getFingerPrint(BuiltinDigests.sha256, key);
        if (!fingerprint.startsWith("SHA256:")) {
            throw new IllegalStateException("Could not calculate SSH host-key fingerprint");
        }
        return new KeyDetails(KeyUtils.getKeyType(key), fingerprint);
    }

    public record KeyDetails(String keyType, String fingerprint) { }
}
