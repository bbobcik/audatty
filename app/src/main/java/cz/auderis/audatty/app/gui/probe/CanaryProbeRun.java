package cz.auderis.audatty.app.gui.probe;

import cz.auderis.audatty.ssh.probe.SshProbeDefinition;
import cz.auderis.audatty.ssh.probe.SshProbeResult;
import cz.auderis.audatty.ssh.probe.SshProbeStatus;
import cz.auderis.audatty.ssh.probe.StandardProbeCatalog;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** EDT-owned approval and serial progress for one frozen selection. */
public final class CanaryProbeRun {
    static final int MAX_TARGETS = 4;

    enum Phase { REVIEW_CANARY, CANARY, REVIEW_BATCH, BATCH, COMPLETE, STOPPED }
    enum State { VERIFIED, FAILED, UNKNOWN, NOT_RUN }

    public record Target(HumanProbeDialog.Target destination, String name, String fingerprint) {
        String label() {
            return (name + " · " + destination.caption() + " [" + destination.profileKey() + "]").replaceAll("\\p{Cntrl}", " ");
        }

        String caption() {
            return label() + "\nHost key " + fingerprint;
        }
    }

    record Outcome(Target target, State state, String detail, SshProbeResult evidence) {}

    private record Endpoint(String host, int port, String account) {}

    private final SshProbeDefinition probe;
    private final List<Target> order;
    private final List<Outcome> outcomes = new ArrayList<>();
    private Phase phase = Phase.REVIEW_CANARY;
    private Target inFlight;
    private String stopReason = "";

    CanaryProbeRun(SshProbeDefinition probe, List<Target> selection, Target canary) {
        if (!StandardProbeCatalog.definitions().contains(probe) || selection.size() < 2
                || selection.size() > MAX_TARGETS || !selection.contains(canary)) {
            throw new IllegalArgumentException("Select a catalog probe, two to four profiles, and a canary from that selection.");
        }
        var keys = new HashSet<String>();
        var endpoints = new HashSet<Endpoint>();
        for (var target : selection) {
            var destination = target.destination();
            if (destination.account().isBlank() || destination.host().isBlank()
                    || target.fingerprint() == null || !target.fingerprint().startsWith("SHA256:")
                    || !keys.add(destination.profileKey())
                    || !endpoints.add(new Endpoint(destination.host().toLowerCase(Locale.ROOT), destination.port(), destination.account()))) {
                throw new IllegalArgumentException("Select distinct saved destinations with an SSH account and pinned host key.");
            }
        }
        var executionOrder = new ArrayList<Target>();
        executionOrder.add(canary);
        selection.stream().filter(target -> !target.equals(canary)).forEach(executionOrder::add);
        this.order = List.copyOf(executionOrder);
        this.probe = probe;
    }

    SshProbeDefinition probe() { return probe; }
    List<Target> order() { return order; }
    List<Outcome> outcomes() { return List.copyOf(outcomes); }
    Phase phase() { return phase; }
    String stopReason() { return stopReason; }

    boolean approveCanary() {
        if (phase != Phase.REVIEW_CANARY) {
            return false;
        }
        phase = Phase.CANARY;
        return true;
    }

    boolean releaseBatch() {
        if (phase != Phase.REVIEW_BATCH) {
            return false;
        }
        phase = Phase.BATCH;
        return true;
    }

    Optional<Target> next() {
        if (inFlight != null || (phase != Phase.CANARY && phase != Phase.BATCH)) {
            return Optional.empty();
        }
        inFlight = order.get(outcomes.size());
        return Optional.of(inFlight);
    }

    void record(SshProbeResult result) {
        if (inFlight == null) {
            return;
        }
        if (result == null) {
            stop("The probe completed without a result.", true);
            return;
        }
        if (StandardProbeCatalog.hasPositiveEvidence(probe, result, inFlight.destination().account())) {
            finish(State.VERIFIED, "Verified", result);
            if (phase == Phase.CANARY) {
                phase = Phase.REVIEW_BATCH;
            } else if (outcomes.size() == order.size()) {
                phase = Phase.COMPLETE;
            }
            return;
        }
        boolean failed = probe.id().equals(result.probeId()) && result.status() == SshProbeStatus.FAILED
                && result.exitCode().isPresent() && result.exitCode().getAsInt() != 0;
        finish(failed ? State.FAILED : State.UNKNOWN, result.status().toString(), result);
        stop("The probe did not produce positive evidence.", false);
    }

    void stop(String reason, boolean started) {
        if (phase == Phase.STOPPED || phase == Phase.COMPLETE) {
            return;
        }
        if (inFlight != null) {
            finish(started ? State.UNKNOWN : State.NOT_RUN, reason, null);
        }
        stopReason = reason;
        phase = Phase.STOPPED;
    }

    private void finish(State state, String detail, SshProbeResult evidence) {
        outcomes.add(new Outcome(inFlight, state, detail, evidence));
        inFlight = null;
    }
}
