package cz.auderis.audatty.ssh.hostkey;

import java.security.PublicKey;
import java.util.Base64;

public record HostKeyIdentity(String host, int port, String algorithm, String encodedKey) {

    public HostKeyIdentity {
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("Host must be specified");
        }
        if (port <= 0 || port > 65_535) {
            throw new IllegalArgumentException("Port must be between 1 and 65535");
        }
        if (algorithm == null || algorithm.isBlank()) {
            throw new IllegalArgumentException("Host key algorithm must be specified");
        }
        if (encodedKey == null || encodedKey.isBlank()) {
            throw new IllegalArgumentException("Encoded host key must be specified");
        }
    }

    public static HostKeyIdentity fromPublicKey(String host, int port, PublicKey key) {
        return new HostKeyIdentity(
                host,
                port,
                key.getAlgorithm(),
                Base64.getEncoder().encodeToString(key.getEncoded()));
    }

    public String hostAndPort() {
        return host + ":" + port;
    }
}
