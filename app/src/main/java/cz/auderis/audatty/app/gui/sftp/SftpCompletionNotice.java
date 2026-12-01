package cz.auderis.audatty.app.gui.sftp;

import javax.swing.SwingUtilities;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/** Measures execution and posts redacted terminal results to the SFTP workspace. */
final class SftpCompletionNotice {
    private static final long THRESHOLD_NANOS = Duration.ofSeconds(10).toNanos();

    enum Operation {
        COPY("File transfer"), CREATE_DIRECTORY("New folder"), RENAME("Rename"), MOVE("Move"), DELETE("Delete");

        private final String label;
        Operation(String label) { this.label = label; }
    }

    enum Outcome { SUCCEEDED, PARTIAL, FAILED, CANCELLED }

    record Event(Operation operation, Outcome outcome, int completed, int remaining) {
        String summary() {
            return operation.label + switch (outcome) {
                case SUCCEEDED -> " completed";
                case PARTIAL -> " partly completed";
                case FAILED -> " failed";
                case CANCELLED -> " cancelled";
            } + " · " + completed + " complete" + (remaining == 0 ? "" : " · " + remaining + " incomplete");
        }
    }

    private final LongSupplier monotonicNanos;
    private final Consumer<Event> deliver;

    SftpCompletionNotice(LongSupplier monotonicNanos, Consumer<Event> deliver) {
        this.monotonicNanos = monotonicNanos;
        this.deliver = deliver;
    }

    long time() { return monotonicNanos.getAsLong(); }
    Ticket started(Operation operation) { return new Ticket(operation, time()); }

    static void backgroundCue(boolean background, boolean flash, Runnable pulse) {
        if (background && flash) pulse.run();
    }

    static Outcome outcome(int completed, int remaining, boolean cancelled) {
        if (cancelled) return Outcome.CANCELLED;
        if (remaining == 0) return Outcome.SUCCEEDED;
        return completed > 0 ? Outcome.PARTIAL : Outcome.FAILED;
    }

    final class Ticket {
        private final Operation operation;
        private final long started;
        private final AtomicBoolean finished = new AtomicBoolean();

        Ticket(Operation operation, long started) {
            this.operation = operation;
            this.started = started;
        }

        void finish(Outcome outcome, int completed, int remaining) {
            finishAt(time(), outcome, completed, remaining);
        }

        void finishAt(long finishedAt, Outcome outcome, int completed, int remaining) {
            if (!finished.compareAndSet(false, true) || outcome == Outcome.CANCELLED
                    || finishedAt - started < THRESHOLD_NANOS) return;
            var event = new Event(operation, outcome, completed, remaining);
            SwingUtilities.invokeLater(() -> deliver.accept(event));
        }
    }
}
