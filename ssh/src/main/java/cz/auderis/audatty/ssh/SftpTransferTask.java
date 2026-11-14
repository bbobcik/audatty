package cz.auderis.audatty.ssh;

import java.io.IOException;
import java.util.concurrent.CancellationException;

/** Coordinates cancellation with the point at which a transfer becomes irrevocable. */
final class SftpTransferTask implements SftpTransferHandle {
    private volatile boolean cancelled;
    private boolean committed;
    private Thread worker;

    private synchronized void attach() {
        checkCancelled();
        worker = Thread.currentThread();
    }

    @Override
    public synchronized void cancel() {
        if (!committed) {
            cancelled = true;
            if (worker != null && worker != Thread.currentThread()) {
                worker.interrupt();
            }
        }
    }

    @Override
    public boolean cancelled() {
        return cancelled;
    }

    void checkCancelled() {
        if (cancelled) {
            throw new CancellationException("SFTP transfer cancelled");
        }
    }

    synchronized void beginCommit() {
        checkCancelled();
        committed = true;
    }

    private synchronized void detach() {
        worker = null;
        // Cancellation interrupts blocking work, then cleanup can use the SSH channel normally.
        if (cancelled) {
            Thread.interrupted();
        }
    }

    <T> T interruptible(IoSupplier<T> operation) throws IOException {
        attach();
        try {
            return operation.run();
        } finally {
            detach();
        }
    }

    @FunctionalInterface
    interface IoSupplier<T> {
        T run() throws IOException;
    }

    @FunctionalInterface
    interface IoAction {
        void run() throws IOException;
    }
}
