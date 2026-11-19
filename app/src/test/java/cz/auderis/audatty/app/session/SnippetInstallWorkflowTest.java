package cz.auderis.audatty.app.session;

import cz.auderis.audatty.app.snippets.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;

class SnippetInstallWorkflowTest {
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
        final CompletableFuture<CommandReceipt.WriteDisposition> pending = new CompletableFuture<>();
        boolean closed;
        public CompletionStage<CommandReceipt.WriteDisposition> submit(SnippetInstallPlan.Key key, SnippetInstallPlan.Phase phase, String command, boolean ack) {
            commands.add(command); return pending;
        }
        public PromptReadiness promptReadiness() { return PromptReadiness.UNKNOWN; }
        public boolean readyToSubmit() { return !closed; }
        public boolean isCurrent() { return !closed; }
        public void invalidate() {}
        public void close() { closed = true; }
    }
}
