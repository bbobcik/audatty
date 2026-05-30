package cz.auderis.audatty.ssh;

import java.time.Instant;

/**
 * One remote SFTP directory entry.
 *
 * @param name         entry name as reported by the server
 * @param path         resolved remote path
 * @param directory    whether the entry is a directory
 * @param size         byte size for regular files
 * @param modifiedTime last modification time when reported by the server
 */
public record SftpFileEntry(String name, String path, boolean directory, long size, Instant modifiedTime) {

    public SftpFileEntry {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("SFTP entry name must be specified");
        }
        if (path == null || path.isBlank()) {
            throw new IllegalArgumentException("SFTP entry path must be specified");
        }
        if (size < 0) {
            size = 0;
        }
    }

}
