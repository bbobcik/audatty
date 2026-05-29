package cz.auderis.audatty.ssh;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;

final class SftpTransferEngine {

    private static final int BUFFER_SIZE = 64 * 1024;

    void download(RemoteFiles remote, String remotePath, Path localPath, boolean overwrite, AtomicBoolean cancelled, SftpTransferListener listener) throws IOException {
        if (!overwrite && Files.exists(localPath)) {
            throw new FileAlreadyExistsException(localPath.toString());
        }
        long totalBytes = remote.size(remotePath);
        Files.createDirectories(localPath.toAbsolutePath().getParent());
        try (InputStream input = remote.read(remotePath);
             OutputStream output = Files.newOutputStream(localPath)) {
            copy(input, output, totalBytes, cancelled, listener);
        }
    }

    void upload(RemoteFiles remote, Path localPath, String remotePath, boolean overwrite, AtomicBoolean cancelled, SftpTransferListener listener) throws IOException {
        if (!overwrite && remote.exists(remotePath)) {
            throw new FileAlreadyExistsException(remotePath);
        }
        long totalBytes = Files.size(localPath);
        try (InputStream input = Files.newInputStream(localPath);
             OutputStream output = remote.write(remotePath, overwrite)) {
            copy(input, output, totalBytes, cancelled, listener);
        }
    }

    private void copy(InputStream input, OutputStream output, long totalBytes, AtomicBoolean cancelled, SftpTransferListener listener) throws IOException {
        byte[] buffer = new byte[BUFFER_SIZE];
        long transferred = 0;
        listener.onProgress(new SftpTransferProgress(0, totalBytes, false));
        int read;
        while ((read = input.read(buffer)) >= 0) {
            if (cancelled.get()) {
                listener.onProgress(new SftpTransferProgress(transferred, totalBytes, true));
                return;
            }
            output.write(buffer, 0, read);
            transferred += read;
            listener.onProgress(new SftpTransferProgress(transferred, totalBytes, false));
        }
        output.flush();
    }

    interface RemoteFiles {

        boolean exists(String remotePath) throws IOException;

        long size(String remotePath) throws IOException;

        InputStream read(String remotePath) throws IOException;

        OutputStream write(String remotePath, boolean overwrite) throws IOException;

    }

}
