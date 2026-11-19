package cz.auderis.audatty.app.session;

import cz.auderis.audatty.app.semantic.SessionShellState;
import cz.auderis.audatty.app.snippets.SnippetInstallPlan;
import cz.auderis.audatty.ssh.*;
import cz.auderis.audatty.terminal.core.TerminalSize;
import cz.auderis.audatty.terminal.swing.TerminalPanel;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import javax.swing.SwingUtilities;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static org.assertj.core.api.Assertions.*;

class SessionSnippetControllerTest {
    @ParameterizedTest
    @CsvSource({"UNKNOWN,false,false", "UNKNOWN,true,true", "COMMAND_RUNNING,true,false", "PROMPT_IDLE,false,true"})
    void admitsOnlyAReadyOrAcknowledgedPrompt(SessionShellState state, boolean acknowledged, boolean expected) throws Exception {
        var writes = new AtomicInteger();
        var result = new AtomicReference<CompletionStage<CommandReceipt.WriteDisposition>>();
        var attempt = new SessionConnectionAttempt((a, b) -> {}, a -> {}, (a, e) -> {});
        attempt.handle = new SshShellSession() {
            public SshConnectionState state() { return SshConnectionState.CONNECTED; }
            public void write(byte[] bytes) { writes.incrementAndGet(); }
            public void resize(TerminalSize size) {}
            public void close() {}
        };
        var owner = new AtomicReference<SessionSnippetController>();
        SwingUtilities.invokeAndWait(() -> {
            var panel = new TerminalPanel();
            panel.setLocalInputBlocked(true);
            var controller = new SessionSnippetController(attempt, attempt.input.beginSnippetLease(), panel, () -> true, () -> false,
                    () -> state, () -> 1, () -> panel.setLocalInputBlocked(false), () -> {});
            owner.set(controller); controller.ready(true);
            result.set(controller.submit(new SnippetInstallPlan.Key(UUID.fromString("12345678-1234-1234-1234-123456789abc"), 1),
                    SnippetInstallPlan.Phase.INSPECT, "printf fixture", acknowledged));
        });
        try {
            assertThat(result.get().toCompletableFuture().get(2, TimeUnit.SECONDS)).isEqualTo(expected
                    ? CommandReceipt.WriteDisposition.SENT : CommandReceipt.WriteDisposition.NOT_SENT);
            assertThat(writes).hasValue(expected ? 1 : 0);
        } finally { SwingUtilities.invokeAndWait(() -> owner.get().close()); attempt.input.close(); attempt.output.close(); }
    }
}
