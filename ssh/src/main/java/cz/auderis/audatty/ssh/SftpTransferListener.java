package cz.auderis.audatty.ssh;

/**
 * Receives progress and one terminal event from an SFTP transfer.
 * The terminal event follows stream, connection, and staging cleanup.
 */
public interface SftpTransferListener {

    void onProgress(SftpTransferProgress progress);

    default void onCompleted() {
    }

    default void onCancelled() {
    }

    default void onFailed(Exception exception) {
    }

}
