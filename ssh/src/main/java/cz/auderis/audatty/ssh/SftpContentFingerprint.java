package cz.auderis.audatty.ssh;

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
