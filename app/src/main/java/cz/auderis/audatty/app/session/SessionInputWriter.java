package cz.auderis.audatty.app.session;

import cz.auderis.audatty.app.session.CommandReceipt.WriteDisposition;
import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.terminal.core.TerminalSize;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.time.Duration;
import java.util.Arrays;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Single-writer, bounded queue that moves SSH channel writes off the caller
 * thread.
 * <p>
 * Apache MINA's channel output stream can block when the remote window is
 * exhausted, so writes issued from the Swing event dispatch thread are queued
 * here and performed in submission order by one virtual thread per session.
 * Each queued chunk is a private copy that is zero-filled after it was written.
 * When the queue is full, new chunks are rejected instead of blocking the
 * caller.
 */
@Slf4j
final class SessionInputWriter implements AutoCloseable {

    static final int DEFAULT_CAPACITY = 4_096;
    static final int MAX_PENDING_BYTES = 1_048_576;

    private final ThreadPoolExecutor executor;
    private final BiConsumer<SshShellSession, IOException> failureHandler;
    private final int capacity;
    private final ShellTraffic traffic;
    private final AtomicBoolean closed = new AtomicBoolean();
    private int reservedBytes;
    private int reservedCount;
    private volatile Object operatorLease;
    private volatile Object sudoLease;
    private volatile SnippetLease snippetLease;
    private volatile long inputEpoch;

    boolean operatorOnly() { return operatorLease != null; }
    boolean snippetOnly() { return snippetLease != null; }

    synchronized SnippetLease beginSnippetLease() {
        if (closed.get() || reservedCount != 0 || operatorLease != null || sudoLease != null || snippetLease != null) return null;
        snippetLease = new SnippetLease();
        inputEpoch++;
        return snippetLease;
    }

    final class SnippetLease implements AutoCloseable {
        private long generation;
        private final java.util.Set<String> actions = new java.util.HashSet<>();
        void invalidate() { synchronized (SessionInputWriter.this) { generation++; } }
        @Override public void close() {
            synchronized (SessionInputWriter.this) {
                if (snippetLease == this) { generation++; snippetLease = null; inputEpoch++; }
            }
        }
    }

    boolean writeSnippet(SshShellSession session, byte[] bytes, SnippetLease owner, String action,
                         BooleanSupplier permitted, java.util.function.Consumer<WriteDisposition> completed) {
        final long generation;
        synchronized (this) {
            if (owner == null || snippetLease != owner || owner.actions.contains(action) || !reserve(bytes.length)) return false;
            generation = owner.generation;
            owner.actions.add(action);
        }
        var copy = bytes.clone();
        boolean accepted = submit(() -> {
            WriteDisposition disposition = WriteDisposition.NOT_SENT;
            try {
                boolean commit;
                synchronized (this) {
                    commit = !closed.get() && snippetLease == owner && owner.generation == generation
                            && session.state() == SshConnectionState.CONNECTED && permitted.getAsBoolean();
                }
                if (commit) {
                    disposition = WriteDisposition.OUTCOME_UNKNOWN;
                    session.write(copy);
                    disposition = WriteDisposition.SENT;
                    traffic.written(copy.length);
                }
            } catch (IOException failure) { fail(session, failure); }
            finally { Arrays.fill(copy, (byte) 0); release(copy.length); completed.accept(disposition); }
        });
        if (!accepted) { Arrays.fill(copy, (byte) 0); release(copy.length); }
        return accepted;
    }

    synchronized Runnable restrictToSudo() {
        if (closed.get() || sudoLease != null || operatorLease != null || snippetLease != null) return null;
        Object key = new Object();
        sudoLease = key;
        inputEpoch++;
        return () -> releaseSudo(key);
    }

    private synchronized void releaseSudo(Object key) {
        if (sudoLease == key) {
            sudoLease = null;
            inputEpoch++;
        }
    }

    boolean writeSudo(SshShellSession session, byte[] bytes, BooleanSupplier permitted,
                      java.util.function.Consumer<WriteDisposition> completed) {
        return writeSudo(session, bytes, permitted, () -> {}, completed);
    }

    boolean writeSudo(SshShellSession session, byte[] bytes, BooleanSupplier permitted, Runnable entering,
                      java.util.function.Consumer<WriteDisposition> completed) {
        return writeWithDisposition(session, bytes, permitted, entering, completed, false, true);
    }

    synchronized Runnable restrictToOperator() {
        if (closed.get() || reservedCount != 0 || operatorLease != null || sudoLease != null || snippetLease != null) return null;
        Object key = new Object();
        operatorLease = key;
        return () -> releaseOperator(key);
    }

    private synchronized void releaseOperator(Object key) {
        if (operatorLease == key) operatorLease = null;
    }

    SessionInputWriter(int capacity, BiConsumer<SshShellSession, IOException> failureHandler) {
        this(capacity, failureHandler, new ShellTraffic(java.time.Clock.systemUTC()));
    }

    SessionInputWriter(int capacity, BiConsumer<SshShellSession, IOException> failureHandler, ShellTraffic traffic) {
        this.traffic = traffic;
        this.failureHandler = failureHandler;
        this.capacity = capacity;
        this.executor = new ThreadPoolExecutor(
                1,
                1,
                0L,
                TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(capacity),
                Thread.ofVirtual()
                      .name("audatty-ssh-writer-", 0)
                      .factory(),
                new ThreadPoolExecutor.AbortPolicy());
    }

    /**
     * Queues bytes for the session.
     *
     * @return {@code false} when the queue is full or the writer was closed
     */
    boolean write(SshShellSession session, byte[] bytes) {
        return write(session, bytes, () -> true);
    }

    boolean write(SshShellSession session, byte[] bytes, BooleanSupplier permitted) {
        return write(session, bytes, permitted, ignored -> {});
    }

    boolean write(SshShellSession session, byte[] bytes, BooleanSupplier permitted,
                  java.util.function.Consumer<Boolean> completed) {
        return writeWithDisposition(session, bytes, permitted, () -> {},
                disposition -> completed.accept(disposition == WriteDisposition.SENT));
    }

    boolean writeWithDisposition(SshShellSession session, byte[] bytes, BooleanSupplier permitted,
                                 Runnable entering, java.util.function.Consumer<WriteDisposition> completed) {
        return writeWithDisposition(session, bytes, permitted, entering, completed, false);
    }

    boolean writeWithDisposition(SshShellSession session, byte[] bytes, BooleanSupplier permitted,
                                 Runnable entering, java.util.function.Consumer<WriteDisposition> completed,
                                 boolean operatorInput) {
        return writeWithDisposition(session, bytes, permitted, entering, completed, operatorInput, false);
    }

    private boolean writeWithDisposition(SshShellSession session, byte[] bytes, BooleanSupplier permitted,
                                 Runnable entering, java.util.function.Consumer<WriteDisposition> completed,
                                 boolean operatorInput, boolean sudoInput) {
        final Object lease;
        final long epoch;
        synchronized (this) {
            lease = operatorLease;
            epoch = inputEpoch;
            if (snippetLease != null || (!sudoInput && sudoLease != null) || (lease != null && !operatorInput) || !reserve(bytes.length)) return false;
        }
        final byte[] copy;
        try {
            copy = bytes.clone();
        } catch (Throwable failure) {
            release(bytes.length);
            throw failure;
        }
        final boolean accepted = submit(() -> {
            WriteDisposition disposition = WriteDisposition.NOT_SENT;
            try {
                if (!closed.get() && !executor.isShutdown() && session.state() == SshConnectionState.CONNECTED
                        && permitted.getAsBoolean() && operatorLease == lease && (sudoInput || inputEpoch == epoch)) {
                    entering.run();
                    disposition = WriteDisposition.OUTCOME_UNKNOWN;
                    session.write(copy);
                    disposition = WriteDisposition.SENT;
                    if (!sudoInput) traffic.written(copy.length);
                } else {
                    log.trace("Skipping queued SSH write because the writer, session, or authorization is no longer active");
                }
            } catch (IOException exception) {
                fail(session, exception);
            } finally {
                Arrays.fill(copy, (byte) 0);
                release(copy.length);
                completed.accept(disposition);
            }
        });
        if (!accepted) {
            Arrays.fill(copy, (byte) 0);
            release(copy.length);
        }
        return accepted;
    }

    private synchronized boolean reserve(int length) {
        if (closed.get() || executor.isShutdown() || reservedCount >= capacity || length > MAX_PENDING_BYTES - reservedBytes) {
            return false;
        }
        reservedBytes += length;
        reservedCount++;
        return true;
    }

    private synchronized void release(int length) {
        reservedBytes -= length;
        reservedCount--;
    }

    /**
     * Queues a terminal window-change request behind previously queued input.
     */
    boolean resize(SshShellSession session, TerminalSize size) {
        if (!reserve(0)) {
            return false;
        }
        boolean accepted = submit(() -> {
            try {
                if (!closed.get() && !executor.isShutdown() && session.state() == SshConnectionState.CONNECTED) {
                    session.resize(size);
                }
            } catch (IOException exception) {
                fail(session, exception);
            } finally {
                release(0);
            }
        });
        if (!accepted) {
            release(0);
        }
        return accepted;
    }

    private boolean submit(Runnable task) {
        try {
            executor.execute(task);
            return true;
        } catch (RejectedExecutionException exception) {
            return false;
        }
    }

    private void fail(SshShellSession session, IOException failure) {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        // The worker is already failing; do not interrupt it before reporting the failure.
        executor.shutdown();
        Runnable queued;
        while ((queued = executor.getQueue().poll()) != null) {
            queued.run();
        }
        failureHandler.accept(session, failure);
    }

    /**
     * Waits until every chunk queued before this call was written.
     *
     * @return {@code true} when the queue drained within the timeout
     */
    boolean awaitIdle(Duration timeout) {
        try {
            Future<?> marker = executor.submit(() -> {
            });
            marker.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
            return true;
        } catch (RejectedExecutionException | ExecutionException | TimeoutException exception) {
            return false;
        } catch (InterruptedException exception) {
            Thread.currentThread()
                  .interrupt();
            return false;
        }
    }

    /**
     * Interrupts the current write and discards queued transport work. Running discarded
     * tasks after shutdown only wipes their private input copies.
     */
    @Override
    public void close() {
        closed.set(true);
        executor.shutdownNow().forEach(Runnable::run);
    }

    void awaitStopped() throws InterruptedException {
        executor.awaitTermination(Long.MAX_VALUE, TimeUnit.NANOSECONDS);
    }
}
