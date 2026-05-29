package cz.auderis.audatty.ssh;

/**
 * Receives progress and terminal events from an SFTP transfer.
 */
public interface SftpTransferListener {

    void onProgress(SftpTransferProgress progress);

    default void onCompleted() {
    }

    default void onFailed(Exception exception) {
    }

}
