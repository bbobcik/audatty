package cz.auderis.audatty.app.session;

import cz.auderis.audatty.settings.ShellTimeoutSettings;
import cz.auderis.audatty.terminal.core.ShellTimeoutSignal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static cz.auderis.audatty.terminal.core.ShellTimeoutSignal.Kind.*;
import static org.assertj.core.api.Assertions.assertThat;

class ShellTimeoutTest {
    @ParameterizedTest
    @CsvSource({"false,false", "true,true"})
    void onlyAutomaticAttemptsConsumeFuturePromptsUntilKeyboardInput(boolean automatic, boolean suppressed) {
        var state = new ShellTimeout();
        var policy = new ShellTimeoutSettings(null, 0, 120, ShellTimeoutSettings.Hold.WHEN_UNATTENDED,
                900, "default", false, false);
        var first = direct(PROMPT, 1);
        state.receive(first, 0, policy);
        state.markAttempted(first, automatic);
        assertThat(state.candidate(295, policy, false)).isNull();
        state.receive(direct(PROMPT, 2), 300, policy);
        assertThat(state.candidate(595, policy, false) == null).isEqualTo(suppressed);
        state.acknowledgeDirect(596, policy);
        state.receive(direct(PROMPT, 3), 600, policy);
        assertThat(state.candidate(895, policy, false)).isNotNull();
    }

    @ParameterizedTest
    @CsvSource({"-1,unknown", "0,disabled"})
    void manualHoldRemainsAvailableWithoutAnAutomaticDeadline(int seconds, String reason) {
        var state = new ShellTimeout();
        var policy = new ShellTimeoutSettings(null, 0, 120, ShellTimeoutSettings.Hold.WHEN_UNATTENDED,
                9999, "default", false, false);
        state.receive(new ShellTimeoutSignal(PROMPT, "-", "-", "bash", 1, seconds, 0, "hold", 2), 0, policy);
        assertThat(state.manualCandidate(1, policy)).isNotNull();
        assertThat(state.candidate(1, policy, true)).isNull();
        assertThat(state.deadlineDiagnostic(policy)).contains(reason, "Fixed estimate");
        var fixed = new ShellTimeoutSettings(ShellTimeoutSettings.Source.FIXED, 60, 30, policy.hold(),
                9999, "default", false, false);
        assertThat(state.deadlineDiagnostic(fixed)).isEmpty();
        assertThat(state.candidate(55, fixed, false)).isNotNull();
        assertThat(state.deadlineDiagnostic(ShellTimeoutSettings.defaults())).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({
            "900, default, Bash reports a 900-second hold",
            "86400, custom, The hold action differs"
    })
    void explainsWhyAnIncompatibleSnippetCannotHold(int seconds, String action, String reason) {
        var state = new ShellTimeout();
        var policy = new ShellTimeoutSettings(null, 0, 120, ShellTimeoutSettings.Hold.WHEN_UNATTENDED,
                86400, "default", false, false);
        state.receive(new ShellTimeoutSignal(PROMPT, "-", "-", "bash", 1, 900, seconds, action), 0, policy);
        assertThat(state.manualCandidate(1, policy)).isNull();
        assertThat(state.candidate(895, policy, false)).isNull();
        assertThat(state.directHoldMismatch(policy)).contains(reason, "replace the old block");
        state.receive(new ShellTimeoutSignal(PROMPT, "-", "-", "bash", 2, 900, 86400, "default"), 901, policy);
        assertThat(state.manualCandidate(902, policy)).isNotNull();
        assertThat(state.directHoldMismatch(policy)).isEmpty();
    }

    @Test
    void holdsInTheLastTenSecondsAndReportsAnUnrequestedHoldOnlyOnce() {
        var state = new ShellTimeout();
        var policy = new ShellTimeoutSettings(null, 0, 120, ShellTimeoutSettings.Hold.WHEN_UNATTENDED,
                900, "default", false, false);
        state.receive(direct(PROMPT, 1), 0, policy);
        assertThat(state.candidate(289, policy, false)).isNull();
        assertThat(state.candidate(290, policy, false)).isNotNull();
        assertThat(state.takeMissedDirectHold(299, policy, false)).isFalse();
        assertThat(state.takeMissedDirectHold(300, policy, false)).isTrue();
        assertThat(state.takeMissedDirectHold(301, policy, true)).isFalse();
    }

    @Test
    void automaticHoldForAShortWarningWaitsForTheWarningWindow() {
        var state = new ShellTimeout();
        var policy = new ShellTimeoutSettings(null, 0, 3, ShellTimeoutSettings.Hold.WHEN_UNATTENDED,
                900, "default", false, false);
        state.receive(direct(PROMPT, 1), 0, policy);
        assertThat(state.candidate(295, policy, false)).isNull();
        assertThat(state.candidate(297, policy, false)).isNotNull();
        state.acknowledgeDirect(298, policy);
        assertThat(state.candidate(299, policy, false)).isNull();
    }

    @Test
    void roundsWarningsAndAcknowledgesOnlyTheSamePrompt() {
        var state = new ShellTimeout();
        var policy = new ShellTimeoutSettings(null, 0, 120, ShellTimeoutSettings.Hold.WHEN_UNATTENDED,
                900, "default", false, false);
        state.receive(direct(PROMPT, 1), 0, policy);
        assertThat(state.warning(179, policy)).isNull();
        assertThat(state.warning(180, policy).text()).isEqualTo("02:00");
        assertThat(state.warning(180, policy).protection()).isEqualTo(ShellTimeout.Protection.ARMED);
        assertThat(state.warning(184, policy).text()).isEqualTo("02:00");
        assertThat(state.warning(185, policy).text()).isEqualTo("01:55");
        state.acknowledgeDirect(190, policy);
        assertThat(state.warning(190, policy).protection()).isEqualTo(ShellTimeout.Protection.ACKNOWLEDGED);
        state.receive(direct(PROMPT, 1), 191, policy);
        assertThat(state.candidate(295, policy, true)).isNull();
        assertThat(state.warning(295, policy).text()).isEqualTo("00:05");
        assertThat(state.warning(300, policy)).isNull();
        state.receive(direct(PROMPT, 2), 302, policy);
        assertThat(state.candidate(597, policy, true)).isNotNull();
        assertThat(state.warning(597, policy).protection()).isEqualTo(ShellTimeout.Protection.ARMED);
    }

    @Test
    void independentPanesAndStaleLeaveReports() {
        var state = new ShellTimeout();
        var policy = ShellTimeoutSettings.defaults();
        state.receive(pane(PROMPT, "%7", 1, 60), 0, policy);
        state.receive(pane(PROMPT, "%8", 1, 30), 0, policy);
        assertThat(state.warning(0, policy).text()).isEqualTo("00:30");
        assertThat(state.warning(0, policy).protection()).isEqualTo(ShellTimeout.Protection.NONE);
        state.receive(pane(LEAVE, "%8", 1, 0), 2, policy);
        assertThat(state.warning(5, policy).text()).isEqualTo("00:55");
        state.receive(pane(PROMPT, "%8", 2, 20), 5, policy);
        state.receive(pane(LEAVE, "%8", 1, 0), 6, policy);
        assertThat(state.warning(10, policy).text()).isEqualTo("00:15");
        assertThat(state.candidate(20, policy, false)).isNull();
    }

    @Test
    void countdownProtectionFollowsTheEarliestPane() {
        var state = new ShellTimeout();
        var policy = new ShellTimeoutSettings(null, 0, 120, ShellTimeoutSettings.Hold.WHEN_UNATTENDED,
                900, "default", false, true);
        state.receive(pane(PROMPT, "%7", 1, 60), 0, policy);
        state.receive(pane(PROMPT, "%8", 1, 30), 0, policy);
        state.markAcknowledged(new cz.auderis.audatty.ssh.SshTmuxTimeout.Prompt("tmux-10", "%8", "bash", 1));
        var warning = state.warning(0, policy);
        assertThat(warning.protection()).isEqualTo(ShellTimeout.Protection.ACKNOWLEDGED);
        assertThat(warning.panes()).extracting(ShellTimeout.Countdown::protection)
                .containsExactly(ShellTimeout.Protection.ACKNOWLEDGED, ShellTimeout.Protection.ARMED);
    }

    @Test
    void tracksConfirmedTmuxHoldsByPaneUntilTheirNextPromptOrExpiry() {
        var state = new ShellTimeout();
        var policy = ShellTimeoutSettings.defaults();
        state.receive(pane(PROMPT, "%7", 1, 60), 0, policy);
        state.receive(pane(PROMPT, "%8", 2, 60), 0, policy);
        state.receive(pane(STARTED, "%8", 1, 0), 1, policy);
        assertThat(state.held(1)).isFalse();
        state.receive(pane(STARTED, "%7", 1, 0), 2, policy);
        state.receive(pane(STARTED, "%8", 2, 0), 3, policy);
        state.receive(pane(PROMPT, "%8", 3, 60), 4, policy);
        assertThat(state.held(4)).isTrue();
        state.receive(pane(STARTED, "%7", 1, 0), 5, policy);
        assertThat(state.held(901)).isTrue();
        assertThat(state.held(902)).isFalse();
    }

    private static ShellTimeoutSignal direct(ShellTimeoutSignal.Kind kind, long prompt) {
        return new ShellTimeoutSignal(kind, "-", "-", "bash", prompt, 300, 900, "default");
    }

    private static ShellTimeoutSignal pane(ShellTimeoutSignal.Kind kind, String pane, long prompt, int seconds) {
        return new ShellTimeoutSignal(kind, "tmux-10", pane, "bash", prompt, seconds, 900, "default");
    }
}
