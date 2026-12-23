package cz.auderis.audatty.app.guard;

import cz.auderis.audatty.ssh.guard.GuardLogin;
import cz.auderis.audatty.ssh.guard.GuardState;
import java.time.Duration;
import java.util.Optional;
import java.util.function.LongSupplier;

/**
 * What Audatty knows about one safety net, built only from the answers of the server.
 * It has no Swing and no SSH connection.
 */
public final class SafetyNet {
    public enum Shown {
        NOT_CONFIRMED("Not confirmed", "Change nothing yet. Check the terminal, then check again."),
        ARMED("Armed", "Make your change now, then test a new login."),
        LOGIN_WORKS("Login works", "Keep the change, or restore the saved state."),
        LOGIN_FAILED("Login failed", "Correct the change, or let the server restore it."),
        KEPT("Kept", "The change stays."),
        RESTORING("Restoring", "The server is restoring the saved state. Check again."),
        RESTORED("Restored", "The saved state is back. The replaced files are on the server."),
        RESTORE_FAILED("Restore failed", "Run restore.sh on the server, on its console if needed."),
        INTERRUPTED("Interrupted", "The server restarted, so the countdown is gone."),
        NOT_STARTED("Not started", "No countdown runs on the server."),
        UNKNOWN("Unknown", "The state could not be read. Check again.");

        private final String label;
        private final String advice;

        Shown(String label, String advice) {
            this.label = label;
            this.advice = advice;
        }

        public String label() { return label; }
        public String advice() { return advice; }
    }

    /** Every failure has one recovery text, which the window and the application log share. */
    public enum Reason {
        LOGIN_FAILED("GUARD_LOGIN_FAILED", "The new login did not succeed. Change nothing more until a login works, "
                + "correct the change, or let the server restore it when the time is up."),
        NOT_FOUND("GUARD_NOT_FOUND", "This server has no such safety net. Check that the command ran in this session "
                + "and that sudo accepted the password, then check again."),
        ALREADY_ACTIVE("GUARD_ALREADY_ACTIVE", "Another safety net runs on this server. Keep or restore it, or wait "
                + "until it ends, then start a new one."),
        UNSUPPORTED("GUARD_UNSUPPORTED", "This server cannot run the safety net. Read the message in the terminal, "
                + "and protect the change another way, such as with console access."),
        BASELINE_INVALID("GUARD_BASELINE_INVALID", "The current configuration already fails its check, so a restore "
                + "would not help. Repair it, then start a new safety net."),
        RULES_NOT_PERMANENT("GUARD_RULES_NOT_PERMANENT", "firewalld has rules that are not permanent, and a restore "
                + "would drop them. Keep them with firewall-cmd --runtime-to-permanent or drop them with "
                + "firewall-cmd --reload, then start a new safety net."),
        TOO_LATE("GUARD_TOO_LATE", "The restore began before the confirmation. Check the server, and make the change "
                + "again under a new safety net."),
        RESTORE_FAILED("GUARD_RESTORE_FAILED", "The server could not load the saved state. Run restore.sh by hand, on "
                + "the console if needed."),
        INTERRUPTED("GUARD_INTERRUPTED", "The server restarted, so the countdown is gone. Test a login, and run "
                + "restore.sh by hand if needed.");

        private final String code;
        private final String recovery;

        Reason(String code, String recovery) {
            this.code = code;
            this.recovery = recovery;
        }

        public String code() { return code; }
        public String recovery() { return recovery; }
    }

    /** Why a login is made. */
    public enum Check {
        START(GuardLogin.Action.READ), TEST(GuardLogin.Action.READ), KEEP(GuardLogin.Action.KEEP),
        RESTORE(GuardLogin.Action.RESTORE), DEADLINE(GuardLogin.Action.READ);

        private final GuardLogin.Action action;

        Check(GuardLogin.Action action) {
            this.action = action;
        }

        public GuardLogin.Action action() { return action; }
    }

    private final LongSupplier nanos;
    private Shown shown = Shown.NOT_CONFIRMED;
    private boolean confirmed;
    private long deadline;

    public SafetyNet(LongSupplier nanos) {
        this.nanos = nanos;
    }

    /** True once a login has read a running countdown. */
    public boolean confirmed() {
        return confirmed;
    }

    public Shown shown() {
        return shown;
    }

    /** Time until the server restores, known once a login has read the countdown. */
    public Optional<Duration> remaining() {
        if (!confirmed || finished()) return Optional.empty();
        return Optional.of(Duration.ofNanos(Math.max(0, deadline - nanos.getAsLong())));
    }

    public boolean deadlinePassed() {
        return remaining().map(Duration::isZero).orElse(false);
    }

    /** True when no countdown can run on the server any more. */
    public boolean finished() {
        return switch (shown) {
            case KEPT, RESTORED, RESTORE_FAILED, INTERRUPTED, NOT_STARTED -> true;
            default -> false;
        };
    }

    public boolean canTest() {
        return shown != Shown.KEPT && shown != Shown.RESTORED && shown != Shown.NOT_STARTED;
    }

    /** Keeping and restoring need a countdown that a login has confirmed and that has not ended. */
    public boolean canDecide() {
        return (shown == Shown.ARMED || shown == Shown.LOGIN_WORKS) && !deadlinePassed();
    }

    /** Takes over what the server said after a check, and names the failure that it shows. */
    public Optional<Reason> answer(Check check, GuardState state) {
        if (finished()) return Optional.empty();
        boolean keeping = check == Check.KEEP;
        return switch (state) {
            case GuardState.Armed armed -> {
                shown = check == Check.START || check == Check.DEADLINE ? Shown.ARMED : Shown.LOGIN_WORKS;
                confirmed = true;
                deadline = nanos.getAsLong() + armed.remaining().toNanos();
                yield Optional.empty();
            }
            case GuardState.Kept() -> show(Shown.KEPT, null);
            case GuardState.Restoring() -> show(Shown.RESTORING, keeping ? Reason.TOO_LATE : null);
            case GuardState.Restored() -> show(Shown.RESTORED, keeping ? Reason.TOO_LATE : null);
            case GuardState.Failed() -> show(Shown.RESTORE_FAILED, Reason.RESTORE_FAILED);
            case GuardState.Interrupted() -> show(Shown.INTERRUPTED, Reason.INTERRUPTED);
            case GuardState.NotFound() -> show(confirmed ? Shown.UNKNOWN : Shown.NOT_CONFIRMED, Reason.NOT_FOUND);
            case GuardState.Refused(var reason) -> show(Shown.NOT_STARTED, switch (reason) {
                case GUARD_ALREADY_ACTIVE -> Reason.ALREADY_ACTIVE;
                case GUARD_UNSUPPORTED -> Reason.UNSUPPORTED;
                case GUARD_BASELINE_INVALID -> Reason.BASELINE_INVALID;
                case GUARD_RULES_NOT_PERMANENT -> Reason.RULES_NOT_PERMANENT;
            });
            case GuardState.Unknown() -> show(Shown.UNKNOWN, null);
        };
    }

    /** A new login did not succeed, so nothing was asked. */
    public Reason loginFailed() {
        if (!finished()) {
            shown = !confirmed ? Shown.NOT_CONFIRMED : deadlinePassed() ? Shown.UNKNOWN : Shown.LOGIN_FAILED;
        }
        return Reason.LOGIN_FAILED;
    }

    private Optional<Reason> show(Shown state, Reason reason) {
        shown = state;
        return Optional.ofNullable(reason);
    }
}
