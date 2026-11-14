package cz.auderis.audatty.ssh;

import java.io.IOException;

/** A connection failed before delivering a handle and its resources could not all be released. */
public final class SshConnectCleanupException extends IOException {
    private static final long serialVersionUID = 1L;

    public SshConnectCleanupException(Throwable connectionFailure, Throwable cleanupFailure) {
        super("Releasing resources after an SSH connection failed", cleanupFailure);
        addSuppressed(connectionFailure);
    }
}
