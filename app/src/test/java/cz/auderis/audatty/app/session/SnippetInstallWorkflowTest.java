package cz.auderis.audatty.app.session;

import cz.auderis.audatty.app.snippets.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import cz.auderis.audatty.terminal.core.SnippetInstallSignal;
import static org.assertj.core.api.Assertions.*;

class SnippetInstallWorkflowTest {
    @ParameterizedTest @ValueSource(booleans = {false, true})
    void staleReportsCannotApproveAndExpiryNeverSends(boolean expire) throws Exception {
        var session = new FakeSession(); session.immediate = true;
        var now = Instant.ofEpochSecond(1000);
        var time = new java.util.concurrent.atomic.AtomicReference<>(now);
        var clock = new Clock() { public ZoneId getZone() { return ZoneOffset.UTC; } public Clock withZone(ZoneId zone) { return this; } public Instant instant() { return time.get(); } };
        var workflow = new SnippetInstallWorkflow(session, clock, s -> {});
        var spec = new SnippetInstallSpec(SnippetInstallSpec.Kind.FILE, Optional.of("~/fixture"));
        var request = new SnippetInstallRequest(List.of(new RenderedInstallItem(new SnippetLibrary.Key(SnippetShell.GENERIC, "fixture"),
                spec, SnippetLibrary.Source.LOCAL, "fixture\n", spec.suggestedPath())));
        workflow.prepare(request); workflow.inspect(true);
        var old = session.keys.getLast();
        workflow.edit(); workflow.prepare(request); workflow.inspect(true);
        var current = session.keys.getLast();
        finishInspection(workflow, old, 1600);
        assertThat(workflow.snapshot().canApply()).isFalse();
        finishInspection(workflow, current, 1600);
        assertThat(workflow.snapshot().canApply()).isTrue();
        if (expire) { time.set(now.plusSeconds(600)); workflow.tick(); assertThat(workflow.snapshot().state()).isEqualTo(SnippetInstallWorkflow.State.EXPIRED); }
        else workflow.edit();
        workflow.apply(true);
        assertThat(session.commands).hasSize(2);
        assertThat(workflow.snapshot().canApply()).isFalse();
        workflow.close();
    }
    private static void finishInspection(SnippetInstallWorkflow workflow, SnippetInstallPlan.Key key, long expires) {
        var fields = new TreeMap<>(Map.of("account", "demo", "host", "host", "home", "/demo", "cwd", "/demo", "shell", "bash", "fingerprint", "f".repeat(64), "startup-root", "/demo"));
        var manifest = new SnippetInstallPlan.Manifest(List.of(new SnippetInstallPlan.ManifestRecord(SnippetInstallPlan.RecordKind.CONTEXT, "target", fields),
                new SnippetInstallPlan.ManifestRecord(SnippetInstallPlan.RecordKind.INPUT, "i1", new TreeMap<>(Map.of("source", SnippetInstallManifest.digest("fixture\n".getBytes(java.nio.charset.StandardCharsets.UTF_8))))),
                new SnippetInstallPlan.ManifestRecord(SnippetInstallPlan.RecordKind.EFFECT, "e1", new TreeMap<>(Map.of("item", "1", "id", "file", "path", "/demo/file", "action", "create", "summary", "Fixture"))),
                new SnippetInstallPlan.ManifestRecord(SnippetInstallPlan.RecordKind.DEADLINE, "window", new TreeMap<>(Map.of("expires", Long.toString(expires))))));
        var bytes = SnippetInstallManifest.canonicalBytes(manifest);
        workflow.accept(new SnippetInstallSignal(key.token(), key.revision(), 1, 0, new SnippetInstallSignal.Context("demo", "host", "/demo", "bash", "f".repeat(64), "/demo", "/demo"), 2, "inspect"));
        workflow.accept(new SnippetInstallSignal(key.token(), key.revision(), 2, 1, new SnippetInstallSignal.Effect("file", "create", "/demo/file", "Fixture"), 2, "inspect"));
        workflow.accept(new SnippetInstallSignal(key.token(), key.revision(), 3, 0, new SnippetInstallSignal.ManifestChunk(0, HexFormat.of().formatHex(bytes)), 2, "inspect"));
        workflow.accept(new SnippetInstallSignal(key.token(), key.revision(), 4, 0, new SnippetInstallSignal.InspectionEnd(3, 1, bytes.length, expires, SnippetInstallManifest.sha256(manifest)), 2, "inspect"));
    }
    @ParameterizedTest @ValueSource(booleans = {false, true})
    void preparationNeverSendsAndCloseRevokesLateCompletion(boolean lateCompletion) throws Exception {
        var session = new FakeSession();
        var workflow = new SnippetInstallWorkflow(session, Clock.fixed(Instant.parse("2026-11-19T12:00:00Z"), ZoneOffset.UTC), s -> {});
        var spec = new SnippetInstallSpec(SnippetInstallSpec.Kind.FILE, Optional.of("~/fixture"));
        workflow.prepare(new SnippetInstallRequest(List.of(new RenderedInstallItem(new SnippetLibrary.Key(SnippetShell.GENERIC, "fixture"),
                spec, SnippetLibrary.Source.LOCAL, "fixture\n", spec.suggestedPath()))));
        assertThat(session.commands).isEmpty();
        assertThat(workflow.snapshot().canInspect()).isTrue();
        workflow.inspect(true);
        assertThat(session.commands).hasSize(1);
        workflow.close();
        if (lateCompletion) session.pending.complete(CommandReceipt.WriteDisposition.SENT);
        assertThat(workflow.snapshot().state()).isEqualTo(SnippetInstallWorkflow.State.CLOSED);
        assertThat(session.closed).isTrue();
        assertThat(workflow.snapshot().canInspect()).isFalse();
    }
    private static final class FakeSession implements SnippetInstallSession {
        final List<String> commands = new ArrayList<>();
        final List<SnippetInstallPlan.Key> keys = new ArrayList<>();
        final CompletableFuture<CommandReceipt.WriteDisposition> pending = new CompletableFuture<>();
        boolean closed;
        boolean immediate;
        public CompletionStage<CommandReceipt.WriteDisposition> submit(SnippetInstallPlan.Key key, SnippetInstallPlan.Phase phase, String command, boolean ack) {
            commands.add(command); keys.add(key); return immediate ? CompletableFuture.completedFuture(CommandReceipt.WriteDisposition.SENT) : pending;
        }
        public PromptReadiness promptReadiness() { return PromptReadiness.UNKNOWN; }
        public boolean readyToSubmit() { return !closed; }
        public boolean isCurrent() { return !closed; }
        public void invalidate() {}
        public void close() { closed = true; }
    }
}
