package cz.auderis.audatty.app.gui.probe;

import cz.auderis.audatty.ssh.probe.SshProbeResult;
import cz.auderis.audatty.ssh.probe.SshProbeStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.OptionalInt;

import static org.assertj.core.api.Assertions.assertThat;

class HumanProbeDialogTest {
    private static final Instant NOW = Instant.parse("2026-11-14T12:00:00Z");
    private static final HumanProbeDialog.Target BASELINE = new HumanProbeDialog.Target("local:one", "fixture", 22, "operator");
    private static final HumanProbeDialog.Target OTHER = new HumanProbeDialog.Target("import:two", "fixture", 22, "operator");

    @Test
    void comparisonCandidatesRequireCurrentCompatibleObservationsFromDistinctProfiles() {
        var history = new HumanProbeDialog.History(Clock.fixed(NOW, ZoneOffset.UTC));
        var baseline = result(BASELINE, "uname", NOW, "Linux");
        var other = result(OTHER, "uname", NOW.minusSeconds(60), "Linux");
        history.remember(result(OTHER, "uname", NOW.minusSeconds(900), "Linux"));
        history.remember(result(OTHER, "kernel-version", NOW, "1"));
        history.remember(baseline);
        assertThat(history.otherTargets(baseline)).isEmpty();
        history.remember(other);
        assertThat(history.otherTargets(baseline)).containsExactly(other);
        history.remember(result(BASELINE, "uname", NOW, "Solaris"));
        assertThat(history.otherTargets(baseline)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"uname,Linux,Observed facts match", "uname,Solaris,Observed facts differ",
            "kernel-version,Linux,Comparison unknown", "uname,,Comparison unknown"})
    void reportsFactComparability(String probe, String field, String summary) {
        var baseline = result(BASELINE, "uname", NOW, "Linux");
        var other = result(OTHER, probe, NOW.minusSeconds(60), field);
        assertThat(HumanProbeDialog.renderComparison(baseline, other))
                .contains(NOW.toString(), other.observedAt().toString(), summary);
    }

    private static HumanProbeDialog.Observation result(HumanProbeDialog.Target target, String probe, Instant time, String fact) {
        Map<String, String> facts = fact == null ? Map.of() : Map.of("system", fact);
        return new HumanProbeDialog.Observation(target, probe, time, new SshProbeResult(probe, SshProbeStatus.SUCCEEDED,
                Duration.ZERO, OptionalInt.of(0), fact == null ? 0 : fact.getBytes(java.nio.charset.StandardCharsets.UTF_8).length,
                0, false, facts));
    }
}
