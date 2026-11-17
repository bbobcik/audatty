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
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

class SessionWorkspaceTest {
    @Test
    void activationChecksLivenessAndEditorBeforeMountingWithoutFocus() throws Exception {
        var allow = new AtomicBoolean(false);
        var commits = new AtomicInteger();
        var focuses = new AtomicInteger();
        var effects = new SessionWorkspace.WindowEffects() {
            @Override public boolean acceptsSessions() { return true; }
            @Override public boolean canActivateDocked(boolean focus) { return allow.get(); }
            @Override public boolean canLeaveEditor() { return true; }
            @Override public boolean hasRow(ActiveSessionNode session) { return true; }
            @Override public void prepareMount(ActiveSessionNode session, boolean focus) { }
            @Override public void mounted(ActiveSessionNode session) { }
            @Override public void commit(ActiveSessionNode session) { commits.incrementAndGet(); }
            @Override public void focus(ActiveSessionNode session, java.awt.Window owner) { focuses.incrementAndGet(); }
            @Override public void refresh() { }
            @Override public void exitFullScreen(ActiveSessionNode session) { }
            @Override public cz.auderis.audatty.app.gui.shell.DetachedSessionWindow createWindow(ActiveSessionNode session) { throw new AssertionError(); }
            @Override public void showPlaceholder(ActiveSessionNode session) { }
            @Override public void validateMain() { }
            @Override public void moveFailed(ActiveSessionNode session, boolean returning) { }
        };
        SwingUtilities.invokeAndWait(() -> {
            var workspace = new SessionWorkspace(new WorkspacePanel(), null, effects);
            var target = session(1);
            assertThat(workspace.activate(target, false)).isFalse();
            workspace.register(target);
            assertThat(workspace.activate(target, false)).isFalse();
            assertThat(workspace.selectedSession()).isEmpty();
            allow.set(true);
            assertThat(workspace.activate(target, false)).isTrue();
            assertThat(workspace.selectedSession()).containsSame(target);
            assertThat(commits).hasValue(1);
            assertThat(focuses).hasValue(0);
        });
    }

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
