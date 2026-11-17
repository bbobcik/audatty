package cz.auderis.audatty.app.sftp;

/**
 * Carries sftp transfer activity data across desktop application boundaries.
 */

public record SftpTransferActivity(
        String direction,
        String status,
        boolean overwrite,
        long transferredBytes,
        long totalBytes) {

    public SftpTransferActivity {
        if (direction == null || direction.isBlank()) {
            throw new IllegalArgumentException("SFTP transfer direction must be specified");
        }
        if (status == null || status.isBlank()) {
            throw new IllegalArgumentException("SFTP transfer status must be specified");
        }
        if (transferredBytes < 0) {
            throw new IllegalArgumentException("Transferred byte count must not be negative");
        }
        if (totalBytes < -1) {
            throw new IllegalArgumentException("Total byte count must be -1 or non-negative");
        }
    }

    /**
     * Handles the started operation.
     */
    public static SftpTransferActivity started(String direction, boolean overwrite) {
        return new SftpTransferActivity(direction, "STARTED", overwrite, 0, -1);
    }

    /**
     * Handles the completed operation.
     */
    public SftpTransferActivity completed(long transferredBytes, long totalBytes) {
        return new SftpTransferActivity(direction, "COMPLETED", overwrite, transferredBytes, totalBytes);
    }

    /**
     * Handles the failed operation.
     */
    public SftpTransferActivity failed(long transferredBytes, long totalBytes) {
        return new SftpTransferActivity(direction, "FAILED", overwrite, transferredBytes, totalBytes);
    }

    public SftpTransferActivity cancelled(long transferredBytes, long totalBytes) {
        return new SftpTransferActivity(direction, "CANCELLED", overwrite, transferredBytes, totalBytes);
    }

}
