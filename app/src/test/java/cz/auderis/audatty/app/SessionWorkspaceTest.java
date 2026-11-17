package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.shell.WorkspacePanel;
import cz.auderis.audatty.terminal.core.TerminalScreen;
import cz.auderis.audatty.terminal.core.TerminalSize;
import cz.auderis.audatty.terminal.swing.TerminalPanel;
import org.junit.jupiter.api.Test;

import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import java.util.ArrayList;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class SessionWorkspaceTest {
    @Test
    void failedRetirementKeepsOnlyTheFailedRowAndDoesNotReselectIt() throws Exception {
        var close = new CompletableFuture<Void>();
        var closes = new AtomicInteger();
        var removed = new ArrayList<ActiveSessionNode>();
        var failed = new ArrayList<ActiveSessionNode>();
        var first = session(1);
        var second = session(2);
        var workspace = new SessionWorkspace(new WorkspacePanel(), new SessionWorkspace.RetirementEffects() {
            @Override public void beforeRetirement(ActiveSessionNode session) { }
            @Override public java.util.concurrent.CompletionStage<Void> close(ActiveSessionNode session) {
                closes.incrementAndGet();
                return close;
            }
            @Override public void retirementStarted(ActiveSessionNode session) { }
            @Override public void retirementCompleted(ActiveSessionNode session, Throwable failure) {
                if (failure == null) removed.add(session); else failed.add(session);
            }
        });
        SwingUtilities.invokeAndWait(() -> {
            workspace.register(first);
            workspace.register(second);
            workspace.commitSession(second);
            var stage = workspace.retire(first);
            assertThat(workspace.retire(first)).isSameAs(stage);
            assertThat(workspace.findSession(first.id)).isEmpty();
            assertThat(workspace.findSession(second.id)).containsSame(second);
            assertThat(workspace.committedSession()).containsSame(second);
            assertThat(closes).hasValue(1);
        });
        close.completeExceptionally(new IllegalStateException("cleanup"));
        SwingUtilities.invokeAndWait(() -> {
            assertThat(first.stateLabel()).isEqualTo("CLOSE FAILED");
            assertThat(removed).isEmpty();
            assertThat(failed).containsExactly(first);
            assertThat(workspace.committedSession()).containsSame(second);
            assertThat(workspace.retiring()).containsExactly(close);
        });
    }

    @Test
    void onlyExposesTheMountedTerminalAndKeepsItsOrdinalWhenAnotherSessionCloses() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var panel = new WorkspacePanel();
            var workspace = new SessionWorkspace(panel);
            var first = session(1);
            var third = session(3);
            first.remoteTitle = "sh";
            third.remoteTitle = "sh";
            workspace.showSession(first);
            assertThat(workspace.selectedSession()).containsSame(first);
            assertThat(panel.getComponent(0)).isSameAs(first.view());
            workspace.showConfiguration(new JLabel("Profile"));
            assertThat(workspace.selectedSession()).isEmpty();
            workspace.showSession(third);
            assertThat(workspace.selectedSession()).containsSame(third);
            assertThat(first.displayLabel()).isEqualTo("gateway #1");
            assertThat(third.displayLabel()).isEqualTo("gateway #3");
            workspace.clear();
            assertThat(workspace.selectedSession()).isEmpty();
        });
    }

    private static ActiveSessionNode session(int ordinal) {
        var terminal = new TerminalPanel(new TerminalScreen(new TerminalSize(80, 24), 8));
        var coordinator = new TerminalSessionCoordinator(terminal,
                (parameters, size, listener) -> { throw new AssertionError("Unexpected connection"); }, null);
        return new ActiveSessionNode("session-" + ordinal, ordinal, "gateway", "", terminal, coordinator);
    }
}
