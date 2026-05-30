package cz.auderis.audatty.ssh;

/**
 * Progress update for one SFTP transfer.
 *
 * @param transferredBytes bytes copied so far
 * @param totalBytes       expected byte count, or {@code -1} when unknown
 * @param cancelled        whether cancellation was requested
 */
public record SftpTransferProgress(long transferredBytes, long totalBytes, boolean cancelled) {

    public SftpTransferProgress {
        if (transferredBytes < 0) {
            throw new IllegalArgumentException("Transferred byte count must not be negative");
        }
        if (totalBytes < -1) {
            throw new IllegalArgumentException("Total byte count must be -1 or non-negative");
        }
    }

}
