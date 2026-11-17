package cz.auderis.audatty.app.gui.session;

import cz.auderis.audatty.app.session.TerminalSessionCoordinator;
import cz.auderis.audatty.app.gui.shell.WorkspacePanel;
import cz.auderis.audatty.terminal.core.TerminalScreen;
import cz.auderis.audatty.terminal.core.TerminalSize;
import cz.auderis.audatty.terminal.swing.TerminalPanel;

import javax.swing.SwingUtilities;
import java.util.ArrayList;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class SessionRetirementEffectsTest {
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void retirementWaitsForTransportWhenDesktopEffectFails(boolean failBeforeClose) throws Exception {
        var target = session(1);
        var failure = new IllegalStateException("desktop effect failed");
        var close = new CompletableFuture<Void>();
        var reported = new AtomicReference<Throwable>();
        var events = new ArrayList<String>();
        var workspace = new SessionWorkspace(new WorkspacePanel(), new SessionWorkspace.RetirementEffects() {
            @Override public void withdraw(ActiveSessionNode session) { events.add("withdraw"); }
            @Override public void beforeRetirement(ActiveSessionNode session) {
                events.add("fullscreen");
                if (failBeforeClose) throw failure;
            }
            @Override public CompletionStage<Void> close(ActiveSessionNode session) { events.add("close"); return close; }
            @Override public void retirementStarted(ActiveSessionNode session) {
                events.add("started");
                if (!failBeforeClose) throw failure;
            }
            @Override public void retirementCompleted(ActiveSessionNode session, Throwable problem) { reported.set(problem); }
        });
        SwingUtilities.invokeAndWait(() -> {
            workspace.register(target);
            var stage = workspace.retire(target);
            assertThat(events).containsExactly("withdraw", "fullscreen", "close", "started");
            assertThat(stage.toCompletableFuture()).isNotDone();
            assertThat(workspace.retiring()).containsExactly(stage);
            assertThat(workspace.retire(target)).isSameAs(stage);
        });
        close.complete(null);
        SwingUtilities.invokeAndWait(() -> {
            var stage = workspace.retire(target);
            assertThat(stage.toCompletableFuture()).isCompletedExceptionally();
            assertThat(workspace.retiring()).containsExactly(stage);
            assertThat(reported.get()).isSameAs(failure);
            assertThat(target.stateLabel()).isEqualTo("CLOSE FAILED");
        });
    }

    private static ActiveSessionNode session(int ordinal) {
        var terminal = new TerminalPanel(new TerminalScreen(new TerminalSize(80, 24), 8));
        var coordinator = new TerminalSessionCoordinator(terminal,
                (parameters, size, listener) -> { throw new AssertionError("Unexpected connection"); }, null);
        return new ActiveSessionNode("session-" + ordinal, ordinal, "gateway", "", terminal, coordinator);
    }
}
