package cz.auderis.audatty.ssh;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.LongConsumer;

/** Transfers bytes between the SSH transport adapter and local files. */
final class SftpTransferEngine {
    private static final int BUFFER_SIZE = 64 * 1024;

    void download(RemoteConnection remoteConnection, String remotePath, Path localDirectory, String localName,
                  boolean overwrite, SftpTransferTask task, SftpTransferListener listener) throws IOException {
        task.checkCancelled();
        var destination = SftpDownloadDestination.resolve(localDirectory, localName, overwrite);
        try (var staging = new StagedSftpDownload(destination)) {
            // Close both streams and the connection before changing the destination.
            try (RemoteFiles remote = task.interruptible(remoteConnection::open)) {
                long totalBytes = task.interruptible(() -> remote.size(remotePath));
                task.checkCancelled();
                try (InputStream input = task.interruptible(() -> remote.read(remotePath)); OutputStream output = staging.open()) {
                    long transferred = copy(input, output, totalBytes, task, listener);
                    if (totalBytes >= 0 && totalBytes != transferred) {
                        throw new IOException("Download size changed during transfer");
                    }
                }
            }
            staging.publish(task);
        }
    }

    void upload(RemoteConnection remoteConnection, Path localPath, String remotePath, boolean overwrite,
                SftpTransferTask task, SftpTransferListener listener) throws IOException {
        task.checkCancelled();
        try (RemoteFiles remote = task.interruptible(remoteConnection::open)) {
            if (!overwrite && task.interruptible(() -> remote.exists(remotePath))) {
                throw new FileAlreadyExistsException(remotePath);
            }
            long totalBytes = Files.size(localPath);
            task.checkCancelled();
            try (InputStream input = Files.newInputStream(localPath);
                 OutputStream output = task.interruptible(() -> remote.write(remotePath, overwrite))) {
                copy(input, output, totalBytes, task, listener);
            }
        }
        task.beginCommit();
    }

    private long copy(InputStream input, OutputStream output, long totalBytes, SftpTransferTask task,
                      SftpTransferListener listener) throws IOException {
        return copyBytes(input, output, task,
                bytes -> listener.onProgress(new SftpTransferProgress(bytes, totalBytes, false)));
    }

    static long copyBytes(InputStream input, OutputStream output, SftpTransferTask task, LongConsumer progress)
            throws IOException {
        byte[] buffer = new byte[BUFFER_SIZE];
        long transferred = 0;
        progress.accept(0);
        task.checkCancelled();
        for (int read; (read = task.interruptible(() -> input.read(buffer))) >= 0; ) {
            int count = read;
            task.interruptible(() -> {
                output.write(buffer, 0, count);
                return null;
            });
            transferred += read;
            progress.accept(transferred);
            task.checkCancelled();
        }
        task.checkCancelled();
        task.interruptible(() -> {
            output.flush();
            return null;
        });
        return transferred;
    }

    interface RemoteFiles extends AutoCloseable {
        boolean exists(String remotePath) throws IOException;

        long size(String remotePath) throws IOException;

        InputStream read(String remotePath) throws IOException;

        OutputStream write(String remotePath, boolean overwrite) throws IOException;

        @Override
        default void close() throws IOException {
        }
    }

    @FunctionalInterface
    interface RemoteConnection {
        RemoteFiles open() throws IOException;
    }
}
