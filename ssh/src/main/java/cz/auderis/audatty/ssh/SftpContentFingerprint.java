package cz.auderis.audatty.ssh;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

final class SftpContentFingerprint {
    static final int MAX_COMPARE_BYTES = 256 * 1024;

    private SftpContentFingerprint() {}

    static byte[] readLimited(SftpFileSystem filesystem, String path) throws IOException {
        try (var input = filesystem.openRead(path)) {
            return input.readNBytes(MAX_COMPARE_BYTES + 1);
        }
    }

    static String decodeText(byte[] bytes) throws CharacterCodingException {
        for (byte value : bytes) {
            if (value >= 0 && value < 32 && value != '\n' && value != '\r' && value != '\t') {
                throw new CharacterCodingException();
            }
        }
        String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        return text.startsWith("\uFEFF") ? text.substring(1) : text;
    }

    static String sha256(byte[] bytes) {
        return HexFormat.of().formatHex(newDigest().digest(bytes));
    }

    static MessageDigest newDigest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
