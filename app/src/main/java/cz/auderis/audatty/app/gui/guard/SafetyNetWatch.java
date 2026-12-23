package cz.auderis.audatty.app.gui.guard;

import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;
import cz.auderis.audatty.app.guard.SafetyNet;
import cz.auderis.audatty.ssh.guard.GuardState;
import java.awt.Window;
import java.io.InterruptedIOException;
import java.time.Duration;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.function.LongSupplier;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import org.slf4j.Logger;

/**
 * Follows one countdown on the event thread: the window, the logins, the badge text and the diagnostics.
 * It logs in once after the start, on each button and once after the deadline, and never polls.
 */
public final class SafetyNetWatch {
    public static final String OPERATION = "Lockout safety net";
    /** The server needs a moment to restore after its deadline. */
    private static final int TICKS_AFTER_DEADLINE = 5;

    /** Signs in to the server. */
    public interface Logins {
        /**
         * Called on the event thread, where it may ask for the sign-in.
         *
         * @return the login to run elsewhere, or empty when the operator declined
         */
        Optional<Callable<GuardState>> prepare(SafetyNet.Check check);
    }

    /**
     * @param id the ID of the countdown on the server
     * @param kind the kind of change, for the log
     * @param target the account and server, as shown
     * @param restoreByHand the command to write down
     * @param portAfter the SSH port after the change, when it differs
     * @param automatic false when a login asks too much to start one that the operator did not ask for
     */
    public record Subject(String id, String kind, String target, String restoreByHand, OptionalInt portAfter,
                          boolean automatic) {}

    private final Logger log;
    private final Subject subject;
    private final Window owner;
    private final Logins logins;
    private final Runnable changed;
    private final SafetyNet net;
    private final Timer tick = new Timer(1_000, _ -> tick());
    private final Timer first = new Timer(0, _ -> check(SafetyNet.Check.START));
    private SafetyNetDialog.Monitor monitor;
    private SwingWorker<GuardState, Void> running;
    private String detail = "";
    private int ticksAfterDeadline;
    private boolean disposed;

    public SafetyNetWatch(Logger log, LongSupplier nanos, Subject subject, Window owner, Logins logins, Runnable changed) {
        this.log = log;
        this.subject = subject;
        this.owner = owner;
        this.logins = logins;
        this.changed = changed;
        net = new SafetyNet(nanos);
        first.setRepeats(false);
    }

    /** Opens the window and makes the first login once the command had time to start. */
    public void start(Duration delay) {
        log.info("{} followed id={} kind={}", OPERATION, subject.id(), subject.kind());
        if (!subject.automatic()) {
            detail = "Select Test Login once the command has run in the terminal. Each login opens the route again.";
        }
        show();
        if (subject.automatic()) {
            first.setInitialDelay(Math.toIntExact(delay.toMillis()));
            first.start();
        }
        tick.start();
    }

    public void show() {
        if (disposed) return;
        if (monitor == null) {
            monitor = new SafetyNetDialog.Monitor(owner, subject.target(), subject.restoreByHand(),
                    new SafetyNetDialog.Actions() {
                        @Override public void test() {
                            check(net.confirmed() ? SafetyNet.Check.TEST : SafetyNet.Check.START);
                        }
                        @Override public void keep() { check(SafetyNet.Check.KEEP); }
                        @Override public void restore() { check(SafetyNet.Check.RESTORE); }
                        @Override public void cancelLogin() { cancel(); }
                    }, () -> monitor = null);
        }
        update();
        monitor.show();
    }

    /** True while the server may still restore. */
    public boolean counting() {
        return !disposed && !net.finished();
    }

    /** The text of the badge beside the environment, empty when there is nothing to watch. */
    public String badge() {
        if (!counting()) return "";
        return net.remaining().map(left -> left.isZero() ? "Safety net: time is up" : "Safety net " + clock(left))
                .orElse("Safety net: not confirmed");
    }

    public void dispose() {
        disposed = true;
        first.stop();
        tick.stop();
        if (running != null) running.cancel(true);
        running = null;
        if (monitor != null) monitor.close();
        monitor = null;
    }

    private void check(SafetyNet.Check check) {
        if (disposed || running != null) return;
        first.stop();
        var login = logins.prepare(check);
        if (login.isEmpty() || disposed || running != null) return;
        detail = "";
        var worker = new SwingWorker<GuardState, Void>() {
            @Override protected GuardState doInBackground() throws Exception {
                return login.get().call();
            }

            @Override protected void done() {
                if (running != this) return;
                running = null;
                try {
                    answered(check, get());
                } catch (ExecutionException failure) {
                    if (!(failure.getCause() instanceof InterruptedIOException)) failed(failure.getCause());
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
                update();
            }
        };
        running = worker;
        update();
        worker.execute();
    }

    private void cancel() {
        var cancelled = running;
        if (cancelled == null) return;
        running = null;
        cancelled.cancel(true);
        log.info("{} login cancelled id={}", OPERATION, subject.id());
        update();
    }

    private void answered(SafetyNet.Check check, GuardState state) {
        var reason = net.answer(check, state);
        log.info("{} state id={} kind={} state={}", OPERATION, subject.id(), subject.kind(), net.shown());
        reason.ifPresent(this::report);
        if (net.shown() == SafetyNet.Shown.KEPT && subject.portAfter().isPresent()) {
            detail = "The change stays. Set port " + subject.portAfter().getAsInt()
                    + " in the profile. Audatty leaves the profile as it is.";
        }
        if (net.finished()) tick.stop();
    }

    private void failed(Throwable failure) {
        log.info("{} login failed id={} cause={}", OPERATION, subject.id(), failure.getClass().getSimpleName());
        report(net.loginFailed());
    }

    private void report(SafetyNet.Reason reason) {
        detail = OperationDiagnostics.report(log, OPERATION, reason.code(), reason.recovery());
    }

    private void tick() {
        if (subject.automatic() && net.deadlinePassed() && running == null && ticksAfterDeadline <= TICKS_AFTER_DEADLINE
                && ++ticksAfterDeadline == TICKS_AFTER_DEADLINE) {
            check(SafetyNet.Check.DEADLINE);
        }
        update();
    }

    private void update() {
        if (disposed) return;
        if (monitor != null) {
            var left = net.remaining().map(time -> time.isZero() ? "Time is up" : clock(time) + " left").orElse("");
            monitor.update(new SafetyNetDialog.View(net.shown(), left, detail, running != null, net.canTest(),
                    net.canDecide()));
        }
        changed.run();
    }

    private static String clock(Duration time) {
        long seconds = time.plusMillis(999).toSeconds();
        return "%d:%02d".formatted(seconds / 60, seconds % 60);
    }
}
