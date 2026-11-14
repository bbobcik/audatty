package cz.auderis.audatty.app;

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

    private final ThreadPoolExecutor executor;
    private final BiConsumer<SshShellSession, IOException> failureHandler;

    SessionInputWriter(int capacity, BiConsumer<SshShellSession, IOException> failureHandler) {
        this.failureHandler = failureHandler;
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
        final byte[] copy = bytes.clone();
        final boolean accepted = submit(() -> {
            try {
                if (!executor.isShutdown() && session.state() == SshConnectionState.CONNECTED) {
                    session.write(copy);
                } else {
                    log.trace("Skipping queued SSH write because session is {}", session.state());
                }
            } catch (IOException exception) {
                failureHandler.accept(session, exception);
            } finally {
                Arrays.fill(copy, (byte) 0);
            }
        });
        if (!accepted) {
            Arrays.fill(copy, (byte) 0);
        }
        return accepted;
    }

    /**
     * Queues a terminal window-change request behind previously queued input.
     */
    boolean resize(SshShellSession session, TerminalSize size) {
        return submit(() -> {
            try {
                if (!executor.isShutdown() && session.state() == SshConnectionState.CONNECTED) {
                    session.resize(size);
                }
            } catch (IOException exception) {
                failureHandler.accept(session, exception);
            }
        });
    }

    private boolean submit(Runnable task) {
        try {
            executor.execute(task);
            return true;
        } catch (RejectedExecutionException exception) {
            log.warn("SSH input queue rejected a write queued={} shutdown={}", executor.getQueue()
                                                                                      .size(), executor.isShutdown());
            return false;
        }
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
        executor.shutdownNow().forEach(Runnable::run);
    }

    void awaitStopped() throws InterruptedException {
        executor.awaitTermination(Long.MAX_VALUE, TimeUnit.NANOSECONDS);
    }
}
