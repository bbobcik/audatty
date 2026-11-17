package cz.auderis.audatty.mcp.server;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.List;
import cz.auderis.audatty.settings.McpTokenVerifierStore;

/** A salted verifier owned by one MCP listener. */
final class McpTokenVerifier implements AutoCloseable {
    private final byte[] salt = new byte[32];
    private final byte[] expected;
    private boolean closed;

    McpTokenVerifier(char[] token) {
        if (token == null || token.length == 0 || token.length > 1024) {
            throw new IllegalArgumentException("Enter a token of 1 to 1024 visible ASCII characters.");
        }
        for (char character : token) {
            if (character < 0x21 || character > 0x7e) {
                throw new IllegalArgumentException("Enter a token of 1 to 1024 visible ASCII characters.");
            }
        }
        new SecureRandom().nextBytes(salt);
        expected = digest(token);
    }

    private McpTokenVerifier(byte[] persisted) {
        System.arraycopy(persisted, 1, salt, 0, salt.length);
        expected = Arrays.copyOfRange(persisted, 1 + salt.length, McpTokenVerifierStore.LENGTH);
    }

    static McpTokenVerifier restore(byte[] persisted) {
        return new McpTokenVerifier(persisted);
    }

    byte[] encode() {
        byte[] persisted = new byte[McpTokenVerifierStore.LENGTH];
        persisted[0] = McpTokenVerifierStore.VERSION;
        System.arraycopy(salt, 0, persisted, 1, salt.length);
        System.arraycopy(expected, 0, persisted, 1 + salt.length, expected.length);
        return persisted;
    }

    synchronized boolean matches(List<String> values) {
        if (closed || values == null || values.size() != 1 || values.getFirst().length() > 1024) {
            return false;
        }
        char[] input = values.getFirst().toCharArray();
        byte[] candidate = digest(input);
        try {
            return MessageDigest.isEqual(expected, candidate);
        } finally {
            Arrays.fill(input, '\0');
            Arrays.fill(candidate, (byte) 0);
        }
    }

    private byte[] digest(char[] value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(salt);
            for (char character : value) {
                digest.update((byte) (character >>> 8));
                digest.update((byte) character);
            }
            return digest.digest();
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 unavailable", exception);
        }
    }

    @Override
    public synchronized void close() {
        closed = true;
        Arrays.fill(expected, (byte) 0);
        Arrays.fill(salt, (byte) 0);
    }
}
