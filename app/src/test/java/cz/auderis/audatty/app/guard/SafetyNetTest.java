package cz.auderis.audatty.app.guard;

import cz.auderis.audatty.app.guard.SafetyNet.Check;
import cz.auderis.audatty.app.guard.SafetyNet.Reason;
import cz.auderis.audatty.app.guard.SafetyNet.Shown;
import cz.auderis.audatty.ssh.guard.GuardState;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import static org.assertj.core.api.Assertions.assertThat;

class SafetyNetTest {
    private static final GuardState ARMED = new GuardState.Armed(Duration.ofMinutes(10));

    /** One login: the check, the answer of the server or null for a failed login, and what follows. */
    private record Step(Check check, GuardState answer, Shown shown, Reason reason, long secondsBefore) {
        Step after(long seconds) {
            return new Step(check, answer, shown, reason, seconds);
        }
    }

    private static Step step(Check check, GuardState answer, Shown shown) {
        return new Step(check, answer, shown, null, 0);
    }

    private static Step step(Check check, GuardState answer, Shown shown, Reason reason) {
        return new Step(check, answer, shown, reason, 0);
    }

    static Stream<Arguments> histories() {
        var start = step(Check.START, ARMED, Shown.ARMED);
        var tested = step(Check.TEST, ARMED, Shown.LOGIN_WORKS);
        return Stream.of(
                Arguments.of("armed", List.of(start), true, true),
                Arguments.of("login works", List.of(start, tested), true, true),
                Arguments.of("login failed", List.of(start, step(Check.TEST, null, Shown.LOGIN_FAILED, Reason.LOGIN_FAILED)),
                        true, false),
                Arguments.of("first login failed", List.of(step(Check.START, null, Shown.NOT_CONFIRMED, Reason.LOGIN_FAILED)),
                        true, false),
                Arguments.of("not started yet", List.of(step(Check.START, new GuardState.NotFound(), Shown.NOT_CONFIRMED,
                        Reason.NOT_FOUND), start), true, true),
                Arguments.of("folder gone", List.of(start, step(Check.TEST, new GuardState.NotFound(), Shown.UNKNOWN,
                        Reason.NOT_FOUND)), true, false),
                Arguments.of("kept", List.of(start, step(Check.KEEP, new GuardState.Kept(), Shown.KEPT)), false, false),
                Arguments.of("lost answer to keep", List.of(start,
                        step(Check.KEEP, new GuardState.Unknown(), Shown.UNKNOWN)), true, false),
                Arguments.of("lost answer read later", List.of(start, step(Check.KEEP, new GuardState.Unknown(), Shown.UNKNOWN),
                        step(Check.TEST, new GuardState.Kept(), Shown.KEPT)), false, false),
                Arguments.of("keep too late", List.of(start,
                        step(Check.KEEP, new GuardState.Restoring(), Shown.RESTORING, Reason.TOO_LATE)), true, false),
                Arguments.of("keep after restore", List.of(start,
                        step(Check.KEEP, new GuardState.Restored(), Shown.RESTORED, Reason.TOO_LATE)), false, false),
                Arguments.of("restored on request", List.of(start,
                        step(Check.RESTORE, new GuardState.Restored(), Shown.RESTORED)), false, false),
                Arguments.of("restore failed", List.of(start,
                        step(Check.DEADLINE, new GuardState.Failed(), Shown.RESTORE_FAILED, Reason.RESTORE_FAILED).after(600)),
                        true, false),
                Arguments.of("server restarted", List.of(start,
                        step(Check.TEST, new GuardState.Interrupted(), Shown.INTERRUPTED, Reason.INTERRUPTED)), true, false),
                Arguments.of("another one runs", List.of(step(Check.START,
                        new GuardState.Refused(GuardState.Reason.GUARD_ALREADY_ACTIVE), Shown.NOT_STARTED,
                        Reason.ALREADY_ACTIVE)), false, false),
                Arguments.of("unsupported server", List.of(step(Check.START,
                        new GuardState.Refused(GuardState.Reason.GUARD_UNSUPPORTED), Shown.NOT_STARTED, Reason.UNSUPPORTED)),
                        false, false),
                Arguments.of("broken configuration", List.of(step(Check.START,
                        new GuardState.Refused(GuardState.Reason.GUARD_BASELINE_INVALID), Shown.NOT_STARTED,
                        Reason.BASELINE_INVALID)), false, false),
                Arguments.of("runtime firewall rules", List.of(step(Check.START,
                        new GuardState.Refused(GuardState.Reason.GUARD_RULES_NOT_PERMANENT), Shown.NOT_STARTED,
                        Reason.RULES_NOT_PERMANENT)), false, false),
                Arguments.of("deadline passed", List.of(start,
                        step(Check.DEADLINE, null, Shown.UNKNOWN, Reason.LOGIN_FAILED).after(601)), true, false),
                Arguments.of("answer after the end", List.of(start, step(Check.KEEP, new GuardState.Kept(), Shown.KEPT),
                        step(Check.TEST, new GuardState.Unknown(), Shown.KEPT)), false, false));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("histories")
    void shouldShowOnlyWhatTheServerSaid(String name, List<Step> steps, boolean canTest, boolean canDecide) {
        var clock = new AtomicLong();
        var net = new SafetyNet(clock::get);
        assertThat(net.shown()).isEqualTo(Shown.NOT_CONFIRMED);
        assertThat(net.remaining()).isEmpty();
        for (var step : steps) {
            clock.addAndGet(Duration.ofSeconds(step.secondsBefore()).toNanos());
            Reason reason = step.answer() == null ? net.loginFailed() : net.answer(step.check(), step.answer()).orElse(null);

            assertThat(net.shown()).isEqualTo(step.shown());
            assertThat(reason).isEqualTo(step.reason());
        }
        assertThat(net.canTest()).isEqualTo(canTest);
        assertThat(net.canDecide()).isEqualTo(canDecide);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"0, 600, true", "599, 1, true", "600, 0, false", "900, 0, false"})
    void shouldCountDownFromTheAnswerOfTheServer(long passed, long left, boolean canDecide) {
        var clock = new AtomicLong(-5);
        var net = new SafetyNet(clock::get);
        net.answer(Check.START, ARMED);

        clock.addAndGet(Duration.ofSeconds(passed).toNanos());

        assertThat(net.remaining()).contains(Duration.ofSeconds(left));
        assertThat(net.canDecide()).isEqualTo(canDecide);
    }
}
