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
    private boolean open;
    private Runnable afterDrain;

    SessionOutputQueue(Consumer<byte[]> consume, Runnable afterBatch) {
        this.consume = consume;
        this.afterBatch = afterBatch;
    }

    void accept(byte[] bytes) {
        if (bytes.length == 0) {
            return;
        }
        boolean schedule;
        synchronized (this) {
            while (!closed && afterDrain == null && pending.size() >= MAX_PENDING_CHUNKS) {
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
            if (closed || afterDrain != null) {
                return;
            }
            pending.addLast(bytes);
            schedule = scheduleDrain();
        }
        if (schedule) {
            SwingUtilities.invokeLater(this::drain);
        }
    }

    boolean open() {
        boolean finished;
        boolean schedule;
        synchronized (this) {
            finished = afterDrain != null;
            open = true;
            schedule = scheduleDrain();
        }
        if (schedule) {
            SwingUtilities.invokeLater(this::drain);
        }
        return !finished;
    }

    void finish(Runnable completion) {
        boolean schedule;
        synchronized (this) {
            if (closed || afterDrain != null) {
                return;
            }
            afterDrain = completion;
            notifyAll();
            schedule = scheduleDrain();
        }
        if (schedule) {
            SwingUtilities.invokeLater(this::drain);
        }
    }

    private boolean scheduleDrain() {
        if (scheduled || closed || !open || (pending.isEmpty() && afterDrain == null)) {
            return false;
        }
        scheduled = true;
        return true;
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
            finishTurn();
        }
    }

    private void finishTurn() {
        Runnable completion = null;
        boolean schedule;
        synchronized (this) {
            scheduled = false;
            if (!closed && pending.isEmpty() && afterDrain != null) {
                closed = true;
                completion = afterDrain;
                afterDrain = null;
            }
            schedule = scheduleDrain();
        }
        if (completion != null) {
            completion.run();
        } else if (schedule) {
            SwingUtilities.invokeLater(this::drain);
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
        afterDrain = null;
        notifyAll();
    }
}
