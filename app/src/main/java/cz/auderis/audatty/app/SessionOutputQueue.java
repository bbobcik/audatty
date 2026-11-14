package cz.auderis.audatty.app;

import javax.swing.SwingUtilities;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.Consumer;

/** Hands ordered shell output to the EDT in bounded batches. */
final class SessionOutputQueue implements AutoCloseable {

    private static final int MAX_PENDING_CHUNKS = 128;
    private static final int MAX_CHUNKS_PER_TURN = 32;
    private static final long NANOS_PER_TURN = 4_000_000L;

    private final Deque<byte[]> pending = new ArrayDeque<>();
    private final Consumer<byte[]> consume;
    private final Runnable afterBatch;
    private boolean scheduled;
    private boolean closed;

    SessionOutputQueue(Consumer<byte[]> consume, Runnable afterBatch) {
        this.consume = consume;
        this.afterBatch = afterBatch;
    }

    synchronized void accept(byte[] bytes) {
        if (bytes.length == 0) {
            return;
        }
        while (!closed && pending.size() >= MAX_PENDING_CHUNKS) {
            if (SwingUtilities.isEventDispatchThread()) {
                throw new IllegalStateException("SSH output must be produced off the EDT");
            }
            try {
                wait();
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                return;
            }
        }
        if (!closed) {
            pending.addLast(bytes);
            if (!scheduled) {
                scheduled = true;
                SwingUtilities.invokeLater(this::drain);
            }
        }
    }

    private void drain() {
        final long start = System.nanoTime();
        try {
            for (int chunks = 0; chunks < MAX_CHUNKS_PER_TURN; chunks++) {
                byte[] bytes = nextChunk();
                if (bytes == null) {
                    break;
                }
                consume.accept(bytes);
                if (System.nanoTime() - start >= NANOS_PER_TURN) {
                    break;
                }
            }
            afterBatch.run();
        } finally {
            synchronized (this) {
                if (pending.isEmpty()) {
                    scheduled = false;
                } else {
                    SwingUtilities.invokeLater(this::drain);
                }
            }
        }
    }

    private synchronized byte[] nextChunk() {
        byte[] bytes = pending.pollFirst();
        notifyAll();
        return bytes;
    }

    @Override
    public synchronized void close() {
        closed = true;
        pending.clear();
        notifyAll();
    }
}
