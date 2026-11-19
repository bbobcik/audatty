package cz.auderis.audatty.app.snippets;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;

/** Bounded UTF-8 reads and absence checks shared by templates and dotenv files. */
final class SnippetSourceFiles {
    private static final int MAX_BYTES = 256 * 1024;

    private SnippetSourceFiles() {}

    static boolean present(Path file) throws IOException {
        try {
            Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            return true;
        } catch (NoSuchFileException absent) {
            return false;
        }
    }

    static Path within(Path root, Path path) throws IOException {
        Path realRoot = root.toRealPath();
        Path realPath = path.toRealPath();
        if (!realPath.startsWith(realRoot)) throw new IOException("Path leaves source root");
        return realPath;
    }

    static String read(Path root, Path file) throws IOException {
        Path real = within(root, file);
        if (!Files.isRegularFile(real, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Expected regular file");
        try (var stream = Files.newInputStream(real, LinkOption.NOFOLLOW_LINKS)) {
            return read(stream);
        }
    }

    static String read(InputStream stream) throws IOException {
        byte[] bytes = stream.readNBytes(MAX_BYTES + 1);
        if (bytes.length > MAX_BYTES) throw new IOException("Text exceeds the snippet source limit");
        String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        if (text.startsWith("\uFEFF")) text = text.substring(1);
        return text.replace("\r\n", "\n");
    }
}
