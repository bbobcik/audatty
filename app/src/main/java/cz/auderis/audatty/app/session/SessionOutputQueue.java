package cz.auderis.audatty.app.session;

import javax.swing.SwingUtilities;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Arrays;
import java.util.function.Consumer;
import java.util.function.BiFunction;
import java.util.concurrent.locks.ReentrantLock;

/** Hands ordered shell output to the EDT in bounded batches. */
final class SessionOutputQueue implements AutoCloseable {

    private static final int MAX_PENDING_CHUNKS = 128;
    private static final int MAX_PENDING_BYTES = 1_048_576;
    private static final int MAX_CHUNKS_PER_TURN = 32;
    private static final long NANOS_PER_TURN = 4_000_000L;

    private final Deque<byte[]> pending = new ArrayDeque<>();
    private final ReentrantLock producerLock = new ReentrantLock();
    private final Consumer<byte[]> consume;
    private final Runnable afterBatch;
    private boolean scheduled;
    private boolean closed;
    private boolean open;
    private int pendingBytes;
    private int highWaterBytes;
    private int pendingCount;
    private Runnable afterDrain;

    SessionOutputQueue(Consumer<byte[]> consume, Runnable afterBatch) {
        this.consume = consume;
        this.afterBatch = afterBatch;
    }

    void accept(byte[] bytes) {
        accept(bytes, false);
    }

    void accept(byte[] bytes, boolean cannotWaitForOpen) {
        accept(bytes.length, (offset, length) -> Arrays.copyOfRange(bytes, offset, offset + length), cannotWaitForOpen);
    }

    void accept(int byteCount, BiFunction<Integer, Integer, byte[]> copyRange, boolean cannotWaitForOpen) {
        if (byteCount == 0) {
            return;
        }
        if (cannotWaitForOpen) {
            if (!producerLock.tryLock()) {
                throw new IllegalStateException("Connector output cannot wait for another producer before returning its session");
            }
        } else {
            try {
                producerLock.lockInterruptibly();
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                return;
            }
        }
        try {
            for (int offset = 0; offset < byteCount;) {
                int length = Math.min(8_192, byteCount - offset);
                if (!acceptChunk(copyRange, offset, length, cannotWaitForOpen)) {
                    return;
                }
                offset += length;
            }
        } finally {
            producerLock.unlock();
        }
    }

    private boolean acceptChunk(BiFunction<Integer, Integer, byte[]> copyRange, int offset, int length, boolean cannotWaitForOpen) {
        boolean schedule;
        synchronized (this) {
            while (!closed && afterDrain == null && (pendingCount >= MAX_PENDING_CHUNKS
                    || pendingBytes > MAX_PENDING_BYTES - length)) {
                if (cannotWaitForOpen && !open) {
                    throw new IllegalStateException("Connector emitted too much output before returning its session");
                }
                if (SwingUtilities.isEventDispatchThread()) {
                    throw new IllegalStateException("SSH output must be produced off the EDT");
                }
                try {
                    wait();
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    return false;
                }
            }
            if (closed || afterDrain != null) {
                return false;
            }
            pendingBytes += length;
            pendingCount++;
            try {
                pending.addLast(copyRange.apply(offset, length));
            } catch (RuntimeException | Error failure) {
                pendingBytes -= length;
                pendingCount--;
                notifyAll();
                throw failure;
            }
            highWaterBytes = Math.max(highWaterBytes, pendingBytes);
            schedule = scheduleDrain();
        }
        if (schedule) {
            SwingUtilities.invokeLater(this::drain);
        }
        return true;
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
                try {
                    consume.accept(bytes);
                } finally {
                    release(bytes.length);
                }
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

    /** Renders exactly the chunks admitted before this cutover, on the EDT. */
    void renderBeforeCaptureClear() {
        if (!SwingUtilities.isEventDispatchThread()) throw new IllegalStateException("Capture clear requires the EDT");
        Deque<byte[]> fence;
        synchronized (this) {
            fence = new ArrayDeque<>(pending);
            pending.clear();
        }
        while (!fence.isEmpty()) {
            byte[] bytes = fence.removeFirst();
            try {
                consume.accept(bytes);
            } finally {
                release(bytes.length);
            }
        }
    }

    private synchronized byte[] nextChunk() {
        byte[] bytes = pending.pollFirst();
        notifyAll();
        return bytes;
    }

    private synchronized void release(int length) {
        pendingBytes -= length;
        pendingCount--;
        notifyAll();
    }

    synchronized int highWaterBytes() {
        return highWaterBytes;
    }

    @Override
    public synchronized void close() {
        closed = true;
        for (byte[] bytes : pending) {
            pendingBytes -= bytes.length;
            pendingCount--;
        }
        pending.clear();
        afterDrain = null;
        notifyAll();
    }
}
