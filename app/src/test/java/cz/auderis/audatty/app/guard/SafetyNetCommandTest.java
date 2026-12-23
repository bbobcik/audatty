package cz.auderis.audatty.app.guard;

import cz.auderis.audatty.app.guard.SafetyNetCommand.Elevation;
import cz.auderis.audatty.app.guard.SafetyNetCommand.Kind;
import java.security.SecureRandom;
import java.time.Duration;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SafetyNetCommandTest {
    @ParameterizedTest
    @CsvSource({"SUDO, ops, 'sudo '", "DOAS, ops.admin, 'doas '", "ROOT, root, ''",
            "SUDO, o$ps (on call); true, 'sudo '"})
    void shouldPrepareOneCommandThatEveryShellReadsAlike(Elevation elevation, String account, String prefix) {
        var command = SafetyNetCommand.create(Kind.SSH_SERVER, elevation, account, Duration.ofMinutes(10),
                new SecureRandom());

        assertThat(command.id()).matches("[0-9a-f]{32}");
        assertThat(command.text()).startsWith(prefix + "sh -c '")
                .endsWith("' arm " + command.id() + " ssh 600 '" + account + "'")
                // Inside single quotes, a backslash or a tab would not mean the same to Bash, Zsh and fish.
                .doesNotContain("\\", "\t", "\r");
        assertThat(command.text().chars().filter(c -> c == '\'').count()).isEqualTo(6);
        assertThat(command.restoreByHand())
                .isEqualTo(prefix + "sh /var/lib/audatty-guard/" + command.id() + "/restore.sh");
    }

    @ParameterizedTest
    @EnumSource(Kind.class)
    void shouldPrepareACommandForEveryKind(Kind kind) {
        var command = SafetyNetCommand.create(kind, Elevation.SUDO, "ops", Duration.ofMinutes(10), new SecureRandom());

        assertThat(command.text()).endsWith("' arm " + command.id() + " " + kind.code() + " 600 'ops'")
                .contains("kind_restore()").doesNotContain("\\", "\t", "\r");
        assertThat(command.text().chars().filter(c -> c == '\'').count()).isEqualTo(6);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "o'brien", "DOMAIN\\ops", "ops\nrm -rf /", "ops\t"})
    void shouldRefuseAnAccountThatShellsWouldReadDifferently(String account) {
        assertThatThrownBy(() -> SafetyNetCommand.create(Kind.SSH_SERVER, Elevation.SUDO, account, Duration.ofMinutes(5),
                new SecureRandom())).isInstanceOf(IllegalArgumentException.class);
    }
}
