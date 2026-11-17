package cz.auderis.audatty.ssh;

import java.io.InterruptedIOException;

final class SshInterruption {
    private SshInterruption() {
    }

    static void check() throws InterruptedIOException {
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedIOException("SSH operation was interrupted");
        }
    }
}
