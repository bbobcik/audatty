package cz.auderis.audatty.app.gui.probe;

import cz.auderis.audatty.ssh.probe.SshProbeDefinition;
import cz.auderis.audatty.ssh.probe.SshProbeResult;
import cz.auderis.audatty.ssh.probe.SshProbeStatus;
import cz.auderis.audatty.ssh.probe.StandardProbeCatalog;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class CanaryProbeRunTest {
    private static final CanaryProbeRun.Target ONE = target(1);
    private static final CanaryProbeRun.Target TWO = target(2);
    private static final CanaryProbeRun.Target THREE = target(3);
    private static final SshProbeDefinition PROBE = StandardProbeCatalog.definitions().stream()
            .filter(probe -> probe.id().equals("uname")).findFirst().orElseThrow();

    @Test
    void freezesOrderAndRequiresTwoSeparateApprovalsForSerialWork() {
        var selection = new ArrayList<>(List.of(ONE, TWO, THREE));
        var run = new CanaryProbeRun(PROBE, selection, TWO);
        selection.clear();
        assertThat(run.next()).isEmpty();
        assertThat(run.releaseBatch()).isFalse();
        assertThat(run.approveCanary()).isTrue();
        assertThat(run.next()).contains(TWO);
        assertThat(run.next()).isEmpty();
        assertThat(run.releaseBatch()).isFalse();
        run.record(result("uname", SshProbeStatus.SUCCEEDED, 0, "Linux", 0));
        assertThat(run.next()).isEmpty();
        assertThat(run.releaseBatch()).isTrue();
        assertThat(run.releaseBatch()).isFalse();
        assertThat(run.next()).contains(ONE);
        assertThat(run.next()).isEmpty();
        run.record(result("uname", SshProbeStatus.SUCCEEDED, 0, "Linux", 0));
        assertThat(run.next()).contains(THREE);
        run.record(result("uname", SshProbeStatus.SUCCEEDED, 0, "Linux", 0));
        assertThat(run.phase()).isEqualTo(CanaryProbeRun.Phase.COMPLETE);
        assertThat(run.next()).isEmpty();
        assertThat(run.outcomes()).extracting(CanaryProbeRun.Outcome::target).containsExactly(TWO, ONE, THREE);
    }

    @ParameterizedTest
    @CsvSource({
            "uname, SUCCEEDED, 0, , 0",
            "uname, SUCCEEDED, 0, 'invalid fact', 0",
            "uname, SUCCEEDED, 1, Linux, 0",
            "uname, SUCCEEDED, -1, Linux, 0",
            "uname, SUCCEEDED, 0, Linux, 1",
            "kernel-version, SUCCEEDED, 0, Linux, 0",
            "uname, FAILED, 1, Linux, 0",
            "uname, UNKNOWN, -1, , 0",
            "uname, TIMED_OUT, -1, , 0"
    })
    void uncertainOrFailedCanaryCannotReleaseBatch(String probeId, SshProbeStatus status, int exit, String fact, int stderr) {
        var run = new CanaryProbeRun(PROBE, List.of(ONE, TWO), ONE);
        run.approveCanary();
        assertThat(run.next()).contains(ONE);
        run.record(result(probeId, status, exit, fact, stderr));
        assertThat(run.phase()).isEqualTo(CanaryProbeRun.Phase.STOPPED);
        assertThat(run.releaseBatch()).isFalse();
        assertThat(run.next()).isEmpty();
        assertThat(run.outcomes()).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void stopDiscardsLateEvidenceAndLeavesFurtherTargetsUnstarted(boolean started) {
        var run = new CanaryProbeRun(PROBE, List.of(ONE, TWO, THREE), ONE);
        run.approveCanary();
        run.next();
        run.record(result("uname", SshProbeStatus.SUCCEEDED, 0, "Linux", 0));
        run.releaseBatch();
        run.next();
        run.stop("Profile or authority changed.", started);
        run.record(result("uname", SshProbeStatus.SUCCEEDED, 0, "Linux", 0));
        assertThat(run.next()).isEmpty();
        assertThat(run.outcomes()).extracting(CanaryProbeRun.Outcome::state)
                .containsExactly(CanaryProbeRun.State.VERIFIED,
                        started ? CanaryProbeRun.State.UNKNOWN : CanaryProbeRun.State.NOT_RUN);
    }

    @ParameterizedTest
    @CsvSource({"FAILED, 1, FAILED", "UNKNOWN, -1, UNKNOWN"})
    void firstBatchFailureOrUncertaintyLeavesLaterProfilesUnstarted(SshProbeStatus status, int exit, CanaryProbeRun.State state) {
        var run = new CanaryProbeRun(PROBE, List.of(ONE, TWO, THREE), ONE);
        run.approveCanary();
        run.next();
        run.record(result("uname", SshProbeStatus.SUCCEEDED, 0, "Linux", 0));
        run.releaseBatch();
        assertThat(run.next()).contains(TWO);
        run.record(result("uname", status, exit, "Linux", 0));
        assertThat(run.next()).isEmpty();
        assertThat(run.outcomes()).extracting(CanaryProbeRun.Outcome::state).containsExactly(CanaryProbeRun.State.VERIFIED, state);
    }

    @Test
    void refusesAmbiguousOutsideOrOversizedSelectionsAndNonCatalogCommands() {
        assertThatIllegalArgumentException().isThrownBy(() -> new CanaryProbeRun(PROBE, List.of(ONE, ONE), ONE));
        var duplicateEndpoint = new CanaryProbeRun.Target(new HumanProbeDialog.Target("server:ssh-config:duplicate",
                ONE.destination().host().toUpperCase(java.util.Locale.ROOT), ONE.destination().port(),
                ONE.destination().account()), "Duplicate", ONE.fingerprint());
        assertThatIllegalArgumentException().isThrownBy(() -> new CanaryProbeRun(PROBE, List.of(ONE, duplicateEndpoint), ONE));
        assertThatIllegalArgumentException().isThrownBy(() -> new CanaryProbeRun(PROBE, List.of(ONE, TWO), THREE));
        assertThatIllegalArgumentException().isThrownBy(() -> new CanaryProbeRun(PROBE, List.of(ONE, TWO, THREE, target(4), target(5)), ONE));
        var replacedCommand = SshProbeDefinition.readOnly("uname", "Operating system", "", "pwd", List.of("pwd"));
        assertThatIllegalArgumentException().isThrownBy(() -> new CanaryProbeRun(replacedCommand, List.of(ONE, TWO), ONE));
    }

    private static CanaryProbeRun.Target target(int id) {
        return new CanaryProbeRun.Target(new HumanProbeDialog.Target("server:internal:" + id,
                "fixture-" + id, 22, "operator"), "Fixture " + id, "SHA256:fixture-" + id);
    }

    private static SshProbeResult result(String id, SshProbeStatus status, int exit, String fact, int stderr) {
        return new SshProbeResult(id, status, Duration.ZERO, exit < 0 ? OptionalInt.empty() : OptionalInt.of(exit),
                fact == null ? 0 : fact.length(), stderr, false, fact == null ? Map.of() : Map.of("system", fact));
    }
}
