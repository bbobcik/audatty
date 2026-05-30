package cz.auderis.audatty.ssh;

import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Provides sftp transfer engine behavior for SSH transport code.
 */

@Slf4j
final class SftpTransferEngine {

    private static final int BUFFER_SIZE = 64 * 1024;

    /**
     * Coordinates the download helper behavior for the surrounding workflow.
     */
    void download(RemoteFiles remote, String remotePath, Path localPath, boolean overwrite, AtomicBoolean cancelled, SftpTransferListener listener) throws IOException {
        log.debug("SFTP transfer engine download preparing remotePath={} localPath={} overwrite={}", remotePath, localPath, overwrite);
        if (!overwrite && Files.exists(localPath)) {
            log.warn("SFTP transfer engine download refused because local file exists localPath={}", localPath);
            throw new FileAlreadyExistsException(localPath.toString());
        }
        long totalBytes = remote.size(remotePath);
        final Path localParent = localPath.toAbsolutePath()
                                          .getParent();
        Files.createDirectories(localParent);
        try (
                InputStream input = remote.read(remotePath);
                OutputStream output = Files.newOutputStream(localPath)
        ) {
            copy(input, output, totalBytes, cancelled, listener);
        }
    }

    /**
     * Coordinates the copy helper behavior for the surrounding workflow.
     */
    private void copy(InputStream input, OutputStream output, long totalBytes, AtomicBoolean cancelled, SftpTransferListener listener) throws IOException {
        byte[] buffer = new byte[BUFFER_SIZE];
        long transferred = 0;
        listener.onProgress(new SftpTransferProgress(0, totalBytes, false));
        int read;
        while ((read = input.read(buffer)) >= 0) {
            if (cancelled.get()) {
                log.info("SFTP transfer engine copy cancelled transferredBytes={} totalBytes={}", transferred, totalBytes);
                listener.onProgress(new SftpTransferProgress(transferred, totalBytes, true));
                return;
            }
            output.write(buffer, 0, read);
            transferred += read;
            listener.onProgress(new SftpTransferProgress(transferred, totalBytes, false));
        }
        output.flush();
        log.debug("SFTP transfer engine copy completed transferredBytes={} totalBytes={}", transferred, totalBytes);
    }

    /**
     * Coordinates the upload helper behavior for the surrounding workflow.
     */
    void upload(RemoteFiles remote, Path localPath, String remotePath, boolean overwrite, AtomicBoolean cancelled, SftpTransferListener listener) throws IOException {
        log.debug("SFTP transfer engine upload preparing localPath={} remotePath={} overwrite={}", localPath, remotePath, overwrite);
        if (!overwrite && remote.exists(remotePath)) {
            log.warn("SFTP transfer engine upload refused because remote file exists remotePath={}", remotePath);
            throw new FileAlreadyExistsException(remotePath);
        }
        long totalBytes = Files.size(localPath);
        try (
                InputStream input = Files.newInputStream(localPath);
                OutputStream output = remote.write(remotePath, overwrite)
        ) {
            copy(input, output, totalBytes, cancelled, listener);
        }
    }

    /**
     * Defines the contract for remote files integrations in SSH transport code.
     */
    interface RemoteFiles {

        boolean exists(String remotePath) throws IOException;

        long size(String remotePath) throws IOException;

        InputStream read(String remotePath) throws IOException;

        OutputStream write(String remotePath, boolean overwrite) throws IOException;

    }

}
