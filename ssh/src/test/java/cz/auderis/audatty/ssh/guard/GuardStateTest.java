package cz.auderis.audatty.ssh.guard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

class GuardStateTest {
    private static final String ID = "0123456789abcdef0123456789abcdef";
    private static final String BOOT = "bd356e10-4cec-4843-8cc3-f12de30c36fd";
    private static final String OTHER_BOOT = "00000000-0000-0000-0000-000000000000";

    static Stream<Arguments> answers() {
        return Stream.of(
                Arguments.of(answer("armed", "-", "1000", BOOT, "400"), new GuardState.Armed(Duration.ofSeconds(600))),
                Arguments.of(answer("armed", "-", "1000", BOOT, "1002"), new GuardState.Armed(Duration.ZERO)),
                Arguments.of(answer("armed", "-", "1000", OTHER_BOOT, "400"), new GuardState.Interrupted()),
                Arguments.of(answer("restoring", "-", "1000", BOOT, "1001"), new GuardState.Restoring()),
                Arguments.of(answer("restoring", "-", "1000", OTHER_BOOT, "5"), new GuardState.Interrupted()),
                Arguments.of(answer("kept", "-", "1000", BOOT, "400"), new GuardState.Kept()),
                Arguments.of(answer("kept", "-", "1000", OTHER_BOOT, "5"), new GuardState.Kept()),
                Arguments.of(answer("restored", "-", "1000", BOOT, "1100"), new GuardState.Restored()),
                Arguments.of(answer("failed", "GUARD_RESTORE_FAILED", "1000", BOOT, "1100"), new GuardState.Failed()),
                Arguments.of(answer("refused", "GUARD_ALREADY_ACTIVE", "0", BOOT, "400"),
                        new GuardState.Refused(GuardState.Reason.GUARD_ALREADY_ACTIVE)),
                Arguments.of(answer("refused", "GUARD_UNSUPPORTED", "0", BOOT, "400"),
                        new GuardState.Refused(GuardState.Reason.GUARD_UNSUPPORTED)),
                Arguments.of(answer("refused", "GUARD_BASELINE_INVALID", "0", BOOT, "400"),
                        new GuardState.Refused(GuardState.Reason.GUARD_BASELINE_INVALID)),
                Arguments.of(ID + "\nnone\n", new GuardState.NotFound()));
    }

    @ParameterizedTest
    @MethodSource("answers")
    void readsEveryStateOfTheServer(String output, GuardState expected) {
        assertThat(GuardState.parse(ID, output.getBytes(StandardCharsets.UTF_8))).isEqualTo(expected);
    }

    static Stream<String> unusable() {
        var armed = answer("armed", "-", "1000", BOOT, "400");
        return Stream.of(
                "",
                ID + "\n",
                armed.strip(),
                armed + "extra\n",
                "motd\n" + armed,
                armed.replace(ID, "f".repeat(32)),
                armed.replace("audatty-guard;1;", "audatty-guard;2;"),
                armed.replace(";armed;", ";unheard;"),
                armed.replace(";ssh;", ";ssh;extra;"),
                armed.replace(";1000;", ";-1;"),
                armed.replace(";1000;", ";99999999999999999999;"),
                armed.replace("\n400\n", "\nsoon\n"),
                armed.replace(";-;", ";\u001b[31m;"),
                armed.replace("\n", "\r\n"),
                answer("refused", "GUARD_OTHER", "0", BOOT, "400"),
                ID + "\nnone\n" + "x".repeat(GuardState.LIMIT));
    }

    @ParameterizedTest
    @MethodSource("unusable")
    void treatsAnythingElseAsUnknown(String output) {
        assertThat(GuardState.parse(ID, output.getBytes(StandardCharsets.UTF_8))).isEqualTo(new GuardState.Unknown());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "../etc", "0123456789ABCDEF0123456789ABCDEF", "0123456789abcdef0123456789abcdef;reboot"})
    void refusesAnythingButAnIdInTheCommand(String id) {
        assertThatThrownBy(() -> GuardLogin.command(id, GuardLogin.Action.KEEP))
                .isInstanceOf(IllegalArgumentException.class);
    }

    /** The login shell may be Bash, Zsh or fish, so the script is one plain single-quoted argument of sh. */
    @ParameterizedTest
    @EnumSource(GuardLogin.Action.class)
    void quotesTheScriptForEveryLoginShell(GuardLogin.Action action) {
        var command = GuardLogin.command(ID, action);

        assertThat(command).startsWith("sh -c '").endsWith("'").doesNotContain("\\", "\n", "!");
        assertThat(command.substring(7, command.length() - 1)).doesNotContain("'");
    }

    private static String answer(String state, String reason, String end, String boot, String uptime) {
        return ID + "\naudatty-guard;1;" + state + ";" + reason + ";ssh;" + end + ";" + boot + "\n" + BOOT + "\n" + uptime + "\n";
    }
}
