package cz.auderis.audatty.ssh;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SshTmuxTimeoutTest {
    @ParameterizedTest
    @ValueSource(longs = {900, 999_999_999, Long.MAX_VALUE})
    void sendsTheFullHoldDuration(long seconds) {
        assertThat(SshTmuxTimeout.holdActive(seconds, "default").command())
                .endsWith("prepare_active " + seconds + " default");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "audatty-timeout-1 ready 0123456789abcdefabcdef12|READY",
            "audatty-timeout-1 ready 01234567;other|UNAVAILABLE",
            "audatty-timeout-1 acknowledged tmux-12 %2 Bash-10 5|ACKNOWLEDGED",
            "audatty-timeout-1 acknowledged other %2 Bash-10 5|UNAVAILABLE",
            "audatty-timeout-1 started extra|UNAVAILABLE",
            "audatty-timeout-1 cancelled|CANCELLED"
    })
    void decodesOnlyKnownReplies(String wire, SshTmuxTimeout.Status status) {
        assertThat(SshTmuxTimeout.decode(wire).status()).isEqualTo(status);
    }

    @ParameterizedTest
    @ValueSource(strings = {"run;other", "run other", "$run", "run\nother"})
    void preventsShellSyntaxInFunctionNames(String action) {
        assertThatThrownBy(() -> SshTmuxTimeout.holdActive(900, action)).isInstanceOf(IllegalArgumentException.class);
    }
}
