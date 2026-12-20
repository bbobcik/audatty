package cz.auderis.audatty.app.session;

import cz.auderis.audatty.ssh.SshConnectionParameters;
import cz.auderis.audatty.ssh.SshConnectCleanupException;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.ssh.SshShellSessionConnector;
import cz.auderis.audatty.ssh.SshShellSessionEvent;
import cz.auderis.audatty.terminal.core.TerminalSize;

import javax.swing.SwingUtilities;
import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.concurrent.atomic.AtomicInteger;

/** Owns one connect operation, its queues, and the disposal of any handle it acquires. */
final class SessionConnectionAttempt {

    final SessionOutputQueue output;
    final SessionInputWriter input;
    final ShellTraffic traffic = new ShellTraffic(java.time.Clock.systemUTC());
    final boolean automaticResume;
    final CompletableFuture<Void> disposed = new CompletableFuture<>();
    private final CountDownLatch stop = new CountDownLatch(1);
    private final Object connectLock = new Object();
    private Thread connectingThread;
    private volatile boolean stopping;
    // Publication and the first terminal signal have a single ordering, without holding a lock in Swing callbacks.
    private final AtomicInteger lifecycle = new AtomicInteger();

    boolean publishIfLive() {
        return lifecycle.compareAndSet(0, 1);
    }

    boolean terminalSignalled() {
        return lifecycle.get() == 2;
    }

    void finish(Runnable completion, boolean writerAlreadyClosed) {
        if (lifecycle.getAndSet(2) == 2) {
            return;
        }
        if (!writerAlreadyClosed) {
            input.close();
        }
        output.finish(completion);
    }

    boolean isConnectingThread() {
        synchronized (connectLock) {
            return Thread.currentThread() == connectingThread;
        }
    }
    // Published on the EDT; read only there.
    SshShellSession handle;
    SessionSudoApproval desktopSudo;
    final SessionSudoRequest sudoRequest = new SessionSudoRequest();
    Runnable sudoInputRelease;
    ShellTimeoutProtection timeoutProtection;
    SessionSnippetController snippetInstallation;
    volatile java.util.Optional<cz.auderis.audatty.ssh.SshConnectionBinding> verifiedBinding = java.util.Optional.empty();
    boolean inputRejectionReported;
    long inputRejectionReportedAt;

    SessionConnectionAttempt(BiConsumer<SessionConnectionAttempt, byte[]> consume,
                             Consumer<SessionConnectionAttempt> afterBatch,
                             BiConsumer<SessionConnectionAttempt, IOException> writeFailed) {
        this(consume, afterBatch, writeFailed, false);
    }

    SessionConnectionAttempt(BiConsumer<SessionConnectionAttempt, byte[]> consume,
                             Consumer<SessionConnectionAttempt> afterBatch,
                             BiConsumer<SessionConnectionAttempt, IOException> writeFailed, boolean automaticResume) {
        this.automaticResume = automaticResume;
        output = new SessionOutputQueue(bytes -> consume.accept(this, bytes), () -> afterBatch.accept(this));
        input = new SessionInputWriter(SessionInputWriter.DEFAULT_CAPACITY, (_, failure) -> writeFailed.accept(this, failure), traffic);
    }

    void start(SshShellSessionConnector connector, SshConnectionParameters parameters, TerminalSize initialSize,
               Consumer<SshShellSessionEvent> onEvent, Consumer<SshShellSession> onConnected,
               Consumer<Exception> onConnectFailure) {
        // Limit the lifetime of the credential-bearing lambda to the connect call. The worker
        // that waits for disposal captures only the handle and this attempt.
        Thread.ofVirtual().name("audatty-connector").start(() -> connect(
                connector, parameters, initialSize, onEvent, onConnected, onConnectFailure));
    }

    private void connect(SshShellSessionConnector connector, SshConnectionParameters parameters, TerminalSize size,
                         Consumer<SshShellSessionEvent> onEvent, Consumer<SshShellSession> onConnected,
                         Consumer<Exception> onConnectFailure) {
        synchronized (connectLock) {
            if (!stopping) {
                connectingThread = Thread.currentThread();
            }
        }
        SshShellSession session = null;
        Exception failed = null;
        try {
            if (!stopping) {
                session = automaticResume ? connector.connectWithoutPrompts(parameters, size, onEvent::accept)
                        : connector.connect(parameters, size, onEvent::accept);
            }
        } catch (IOException | RuntimeException exception) {
            failed = exception;
        } finally {
            synchronized (connectLock) {
                connectingThread = null;
            }
            // A cancellation may have interrupted connect. Do not carry it into transport disposal.
            Thread.interrupted();
            finishConnect(session, failed, onConnected, onConnectFailure);
        }
    }

    private void finishConnect(SshShellSession session, Exception failed, Consumer<SshShellSession> onConnected,
                               Consumer<Exception> onConnectFailure) {
        if (session != null) {
            Thread.ofVirtual().name("audatty-disposer").start(() -> dispose(session));
            SwingUtilities.invokeLater(() -> onConnected.accept(session));
        } else {
            input.close();
            if (failed != null) {
                SwingUtilities.invokeLater(() -> onConnectFailure.accept(failed));
            }
            if (failed instanceof SshConnectCleanupException) {
                disposed.completeExceptionally(failed);
            } else {
                disposed.complete(null);
            }
        }
    }

    void stop() {
        lifecycle.set(2);
        if (snippetInstallation != null) snippetInstallation.close();
        sudoRequest.close();
        if (sudoInputRelease != null) sudoInputRelease.run();
        if (desktopSudo != null) desktopSudo.close();
        output.close();
        input.close();
        synchronized (connectLock) {
            if (stopping) {
                return;
            }
            stopping = true;
            if (connectingThread != null) {
                connectingThread.interrupt();
            }
        }
        stop.countDown();
    }

    private void dispose(SshShellSession session) {
        try {
            stop.await();
            try {
                session.close();
            } finally {
                input.awaitStopped();
            }
            disposed.complete(null);
        } catch (IOException | InterruptedException | RuntimeException failure) {
            disposed.completeExceptionally(failure);
        }
    }
}
