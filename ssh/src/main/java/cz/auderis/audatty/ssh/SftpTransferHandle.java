package cz.auderis.audatty.ssh;

/**
 * Handle for a running asynchronous SFTP transfer.
 */
public interface SftpTransferHandle {

    void cancel();

    boolean cancelled();

}
