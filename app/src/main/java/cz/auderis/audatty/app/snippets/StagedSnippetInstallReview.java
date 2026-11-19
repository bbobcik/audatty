package cz.auderis.audatty.app.snippets;

import cz.auderis.audatty.terminal.core.SnippetInstallSignal;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import static cz.auderis.audatty.app.snippets.SnippetInstallPlan.*;

/** Receive-only state for one v2 phase. All calls are owned by the EDT. */
public final class StagedSnippetInstallReview {
    public enum State { WAITING, REVIEWED, FINISHED, FAILED, EXPIRED, INVALIDATED }
    public record Snapshot(State state, SnippetInstallPlan plan, Context context, List<SnippetInstallSignal.Effect> effects,
                           List<String> outcomes, boolean warning, SnippetFailure issue) {
        @Override public String toString() { return "Snippet review " + state; }
    }
    private final Key key;
    private final Phase phase;
    private final Clock clock;
    private final ByteArrayOutputStream manifest = new ByteArrayOutputStream();
    private final List<SnippetInstallSignal.Effect> effects = new ArrayList<>();
    private final List<String> outcomes = new ArrayList<>();
    private final Set<String> effectIds = new HashSet<>();
    private int next = 1, records, bytes;
    private State state = State.WAITING;
    private SnippetInstallPlan plan;
    private Context context;
    private Instant lastReport;
    private boolean warning;
    private SnippetFailure issue;

    public StagedSnippetInstallReview(Key key, Phase phase, Clock clock) {
        this.key = key; this.phase = phase; this.clock = clock; lastReport = clock.instant();
    }
    public Snapshot snapshot() { return new Snapshot(state, plan, context, List.copyOf(effects), List.copyOf(outcomes), warning, issue); }
    public void invalidate() { state = State.INVALIDATED; plan = null; warning = false; }
    public void disconnected() { fail("UNCONFIRMED", "The result is unconfirmed. Close the wizard, check the target prompt, and inspect again."); }
    public void tick(Instant now) {
        if (state == State.REVIEWED && !now.isBefore(plan.deadline())) {
            state = State.EXPIRED; plan = null; warning = false;
            issue = new SnippetFailure("SNIPPET_INSTALL_EXPIRED", null, 0, "The review expired. Inspect again before applying changes.");
        } else if (state == State.WAITING) warning = Duration.between(lastReport, now).getSeconds() >= 60;
    }

    public boolean accept(SnippetInstallSignal signal) {
        if (state != State.WAITING || signal.version() != 2 || !key.token().equals(signal.run())
                || key.revision() != signal.revision() || !phase.name().equalsIgnoreCase(signal.phase())) return false;
        if (signal.sequence() != next++) { fail("INVALID_REPORT", "The installer report is incomplete. Inspect a fresh selection."); return true; }
        if (++records > 2048) { fail("LIMIT", "The review exceeds a limit. Prepare a smaller selection."); return true; }
        lastReport = clock.instant(); warning = false;
        try { observe(signal); }
        catch (IllegalArgumentException invalid) { fail("INVALID_REPORT", "The installer report is invalid. Inspect a fresh selection."); }
        return true;
    }

    private void observe(SnippetInstallSignal signal) {
        var detail = signal.detail();
        if (detail instanceof SnippetInstallSignal.Failure failure) {
            fail(failure.reason().toUpperCase(Locale.ROOT), "Installation stopped (" + failure.reason() + "). Check the target and inspect again.");
        } else if (detail instanceof SnippetInstallSignal.Context reported) {
            if (context != null) throw new IllegalArgumentException();
            context = new Context(reported.account(), reported.host(), reported.home(), reported.shell(), reported.fingerprint(), reported.cwd(), reported.startupRoot());
            budget(reported.account(), reported.host(), reported.home(), reported.shell(), reported.fingerprint(), reported.cwd(), reported.startupRoot());
        } else if (phase == Phase.INSPECT && detail instanceof SnippetInstallSignal.Effect effect) {
            if (effects.size() >= 256 || !effectIds.add(signal.item() + "/" + effect.id())) throw new IllegalArgumentException();
            budget(effect.id(), effect.action(), effect.path(), effect.summary()); effects.add(effect);
        } else if (phase == Phase.INSPECT && detail instanceof SnippetInstallSignal.ManifestChunk chunk) {
            var decoded = HexFormat.of().parseHex(chunk.hex());
            if (chunk.offset() != manifest.size()) throw new IllegalArgumentException();
            budget(decoded.length); manifest.writeBytes(decoded);
        } else if (phase == Phase.INSPECT && detail instanceof SnippetInstallSignal.InspectionEnd end) {
            finalizeReview(end);
        } else if (phase != Phase.INSPECT && detail == SnippetInstallSignal.Boundary.END) {
            if (context == null) throw new IllegalArgumentException();
            state = State.FINISHED;
        } else if (phase == Phase.APPLY && detail instanceof SnippetInstallSignal.EffectResult result) {
            budget(result.id(), result.outcome()); outcomes.add(signal.item() + "/" + result.id() + ": " + result.outcome());
        } else if (phase == Phase.APPLY && detail instanceof SnippetInstallSignal.Result result) {
            budget(result.outcome()); outcomes.add("Item " + signal.item() + ": " + result.outcome());
        } else throw new IllegalArgumentException();
    }

    private void finalizeReview(SnippetInstallSignal.InspectionEnd end) {
        if (context == null || end.recordCount() != records - 1 || end.effectCount() != effects.size()
                || end.manifestBytes() != manifest.size() || !Instant.ofEpochSecond(end.expiresAt()).isAfter(clock.instant()))
            throw new IllegalArgumentException();
        var parsed = SnippetInstallManifest.parse(manifest.toByteArray());
        if (!SnippetInstallManifest.sha256(parsed).equals(end.digest())) throw new IllegalArgumentException();
        var target = parsed.records().stream().filter(r -> r.kind() == RecordKind.CONTEXT).findFirst().orElseThrow(IllegalArgumentException::new).fields();
        if (!Objects.equals(target.get("account"), context.account()) || !Objects.equals(target.get("host"), context.host())
                || !Objects.equals(target.get("home"), context.home()) || !Objects.equals(target.get("fingerprint"), context.fingerprint())
                || !Objects.equals(target.get("cwd"), context.cwd()) || !Objects.equals(target.get("shell"), context.shell())
                || !Objects.equals(target.get("startup-root"), context.startupRoot())) throw new IllegalArgumentException();
        var declared = parsed.records().stream().filter(r -> r.kind() == RecordKind.EFFECT).toList();
        if (declared.size() != effects.size()) throw new IllegalArgumentException();
        for (int i = 0; i < effects.size(); i++) {
            var fields = declared.get(i).fields(); var effect = effects.get(i);
            if (!effect.path().equals(fields.get("path")) || !effect.action().equals(fields.get("action"))
                    || !effect.id().equals(fields.get("id")) || !effect.summary().equals(fields.get("summary"))) throw new IllegalArgumentException();
        }
        var deadline = parsed.records().stream().filter(r -> r.kind() == RecordKind.DEADLINE).findFirst().orElseThrow(IllegalArgumentException::new);
        if (!Long.toString(end.expiresAt()).equals(deadline.fields().get("expires"))) throw new IllegalArgumentException();
        plan = new SnippetInstallPlan(key, context, Instant.ofEpochSecond(end.expiresAt()), parsed, end.digest());
        state = State.REVIEWED;
    }

    private void budget(String... fields) { for (var field : fields) budget(field.getBytes(StandardCharsets.UTF_8).length); }
    private void budget(int added) {
        if (added > SnippetInstallManifest.MAX_BYTES - bytes) {
            fail("LIMIT", "The review exceeds a limit. Prepare a smaller selection.");
            throw new IllegalArgumentException();
        }
        bytes += added;
    }
    private void fail(String reason, String recovery) {
        if (state == State.FAILED || state == State.INVALIDATED) return;
        issue = new SnippetFailure("SNIPPET_INSTALL_" + reason, null, 0, recovery);
        state = State.FAILED; plan = null; warning = false;
    }
}
