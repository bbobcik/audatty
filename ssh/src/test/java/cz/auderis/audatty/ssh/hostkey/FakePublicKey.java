package cz.auderis.audatty.ssh.hostkey;

import java.security.PublicKey;
import java.util.Arrays;

/**
 * Provides fake public key behavior for host-key verification code.
 */

final class FakePublicKey implements PublicKey {

    private static final long serialVersionUID = 1L;

    private final String algorithm;
    private final byte[] encoded;

    FakePublicKey(String algorithm, byte[] encoded) {
        this.algorithm = algorithm;
        this.encoded = encoded.clone();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String getAlgorithm() {
        return algorithm;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String getFormat() {
        return "RAW";
    }

    @Override
    public byte[] getEncoded() {
        return encoded.clone();
    }

    @Override
    public String toString() {
        return algorithm + ":" + Arrays.toString(encoded);
    }
}
