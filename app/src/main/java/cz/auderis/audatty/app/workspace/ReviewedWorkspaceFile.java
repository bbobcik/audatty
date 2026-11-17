package cz.auderis.audatty.app.workspace;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;

/** Serializes review-checked workspace writes across app instances. */
final class ReviewedWorkspaceFile {
    static final int MAX_BYTES = 256 * 1024;

    @FunctionalInterface
    interface Write {
        void run() throws IOException;
    }

    private ReviewedWorkspaceFile() { }

    static synchronized void whileLocked(Path file, Write write) throws IOException {
        Files.createDirectories(file.getParent());
        String filename = file.getFileName().toString();
        Path lockFile = file.resolveSibling(filename.substring(0, filename.lastIndexOf('.')) + ".lock");
        try (var channel = FileChannel.open(lockFile, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
             var lock = channel.lock()) {
            if (!lock.isValid()) throw new IOException("Could not lock the workspace file");
            write.run();
        }
    }

    static void replace(Path file, byte[] contents) throws IOException {
        replace(file, contents, MAX_BYTES);
    }

    static void replace(Path file, byte[] contents, int limit) throws IOException {
        if (contents.length > limit) throw new IOException("Workspace storage limit exceeded");
        Path temporary = Files.createTempFile(file.getParent(), "workspace-", ".tmp");
        try {
            Files.write(temporary, contents);
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
