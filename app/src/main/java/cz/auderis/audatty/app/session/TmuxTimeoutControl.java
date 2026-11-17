package cz.auderis.audatty.app.session;

import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.ssh.SshTmuxTimeout;

import javax.swing.SwingUtilities;
import java.io.IOException;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Serializes companion calls per logical session and delivers typed results on the EDT. */
final class TmuxTimeoutControl {
    private final Consumer<Runnable> dispatch;
    private final ThreadPoolExecutor worker = new ThreadPoolExecutor(
            1, 1, 10, TimeUnit.SECONDS, new ArrayBlockingQueue<>(64),
            Thread.ofVirtual().name("audatty-tmux-timeout-", 0).factory());

    TmuxTimeoutControl() {
        this(SwingUtilities::invokeLater);
    }

    TmuxTimeoutControl(Consumer<Runnable> dispatch) {
        this.dispatch = dispatch;
        worker.allowCoreThreadTimeOut(true);
    }

    boolean submit(SshShellSession channel, SshTmuxTimeout.Request request, BooleanSupplier current,
                   Consumer<SshTmuxTimeout.Response> complete) {
        return enqueue(channel, request, current, complete, false);
    }

    private record Call(Runnable action, boolean cancellation) implements Runnable {
        @Override public void run() { action.run(); }
    }

    private boolean enqueue(SshShellSession channel, SshTmuxTimeout.Request request, BooleanSupplier current,
                            Consumer<SshTmuxTimeout.Response> complete, boolean cancellation) {
        try {
            worker.execute(new Call(() -> {
                if (!current.getAsBoolean()) return;
                var reply = call(channel, request);
                dispatch.accept(() -> {
                    if (current.getAsBoolean()) complete.accept(reply);
                });
            }, cancellation));
            return true;
        } catch (RejectedExecutionException busy) {
            return false;
        }
    }

    void cancel(SshShellSession channel, String generation, Consumer<SshTmuxTimeout.Response> complete) {
        worker.getQueue().removeIf(call -> call instanceof Call pending && !pending.cancellation());
        if (!enqueue(channel, SshTmuxTimeout.cancel(generation), () -> true, complete, true)) {
            complete.accept(SshTmuxTimeout.Response.unavailable());
        }
    }

    void close() {
        worker.shutdown();
    }

    private static SshTmuxTimeout.Response call(SshShellSession channel, SshTmuxTimeout.Request request) {
        try {
            return channel.tmuxTimeout(request);
        } catch (IOException | RuntimeException unavailable) {
            return SshTmuxTimeout.Response.unavailable();
        }
    }
}
