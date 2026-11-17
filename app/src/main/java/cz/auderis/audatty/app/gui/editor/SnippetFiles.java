package cz.auderis.audatty.app.gui.editor;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;

/** Strict file encoding. The caller authorizes replacement and runs the I/O off the EDT. */
final class SnippetFiles {
    static final class BomConflict extends IOException {
        private static final long serialVersionUID = 1L;
        private final transient Charset detected;

        BomConflict(Charset detected) {
            super("Text file byte-order mark conflicts with the selected encoding.");
            this.detected = detected;
        }

        Charset detected() {
            return detected;
        }
    }

    private SnippetFiles() {}

    static String open(Path file, Charset charset) throws IOException {
        byte[] bytes = Files.readAllBytes(file);
        try {
            Charset bom = null;
            int start = 0;
            if (startsWith(bytes, 0xef, 0xbb, 0xbf)) {
                bom = StandardCharsets.UTF_8;
                start = 3;
            } else if (startsWith(bytes, 0xff, 0xfe)) {
                bom = StandardCharsets.UTF_16LE;
                start = 2;
            } else if (startsWith(bytes, 0xfe, 0xff)) {
                bom = StandardCharsets.UTF_16BE;
                start = 2;
            }
            if (bom != null && !bom.equals(charset)) throw new BomConflict(bom);
            return SnippetText.decode(ByteBuffer.wrap(bytes, start, bytes.length - start), charset);
        } finally {
            Arrays.fill(bytes, (byte) 0);
        }
    }

    private static boolean startsWith(byte[] bytes, int... prefix) {
        if (bytes.length < prefix.length) return false;
        for (int index = 0; index < prefix.length; index++) {
            if (Byte.toUnsignedInt(bytes[index]) != prefix[index]) return false;
        }
        return true;
    }

    static void save(Path file, String text, Charset charset, boolean overwrite) throws IOException {
        byte[] bytes = SnippetText.encode(text, charset);
        try {
            Path staged = Files.createTempFile(file.toAbsolutePath().getParent(), ".audatty-text-", ".tmp");
            try {
                Files.write(staged, bytes);
                if (overwrite) {
                    try {
                        Files.move(staged, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                    } catch (AtomicMoveNotSupportedException unsupported) {
                        Files.move(staged, file, StandardCopyOption.REPLACE_EXISTING);
                    }
                } else {
                    Files.move(staged, file);
                }
            } finally {
                Files.deleteIfExists(staged);
            }
        } finally {
            Arrays.fill(bytes, (byte) 0);
        }
    }
}
