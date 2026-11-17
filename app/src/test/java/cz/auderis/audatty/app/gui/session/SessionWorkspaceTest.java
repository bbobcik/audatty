package cz.auderis.audatty.app.gui.session;

import cz.auderis.audatty.app.mcp.AppMcpSessionLifecycleService;
import cz.auderis.audatty.app.session.TerminalSessionCoordinator;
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
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.CompletionStage;

import static org.assertj.core.api.Assertions.assertThat;

class SessionWorkspaceTest {
    @Test
    void lifecycleDelegateRechecksAdmissionAndForwardsTheLivePermit() throws Exception {
        var accepted = new AtomicBoolean(true);
        var permit = new AtomicBoolean(false);
        var opened = new AtomicReference<String>();
        var reconnected = new AtomicReference<ActiveSessionNode>();
        var forwarded = new AtomicReference<java.util.function.BooleanSupplier>();
        var refreshes = new AtomicInteger();
        var target = session(1);
        var workspace = new SessionWorkspace(new WorkspacePanel(), new SessionWorkspace.RetirementEffects() {
            @Override public void withdraw(ActiveSessionNode session) { }
            @Override public void beforeRetirement(ActiveSessionNode session) { }
            @Override public CompletionStage<Void> close(ActiveSessionNode session) { return new CompletableFuture<>(); }
            @Override public void retirementStarted(ActiveSessionNode session) { }
            @Override public void retirementCompleted(ActiveSessionNode session, Throwable failure) { }
        });
        var delegate = new SwingSessionLifecycleDelegate(workspace, accepted::get,
                (id, guard) -> { opened.set(id); forwarded.set(guard); },
                (node, guard) -> { reconnected.set(node); forwarded.set(guard); }, refreshes::incrementAndGet);
        java.util.function.BooleanSupplier guard = permit::get;
        SwingUtilities.invokeAndWait(() -> {
            workspace.register(target);
            delegate.run(AppMcpSessionLifecycleService.Action.OPEN, "gateway", "", guard);
            assertThat(opened.get()).isNull();
            permit.set(true);
            accepted.set(false);
            delegate.run(AppMcpSessionLifecycleService.Action.OPEN, "gateway", "", guard);
            assertThat(opened.get()).isNull();
            accepted.set(true);
            delegate.run(AppMcpSessionLifecycleService.Action.OPEN, "gateway", "", guard);
            assertThat(opened.get()).isEqualTo("gateway");
            assertThat(forwarded.get()).isSameAs(guard);
            delegate.run(AppMcpSessionLifecycleService.Action.RECONNECT, "", target.id(), guard);
            assertThat(reconnected.get()).isSameAs(target);
            assertThat(forwarded.get()).isSameAs(guard);
            delegate.run(AppMcpSessionLifecycleService.Action.CLOSE, "", target.id(), guard);
            assertThat(workspace.findSession(target.id())).isEmpty();
            assertThat(refreshes).hasValue(1);
        });
    }

    @Test
    void activationChecksLivenessAndEditorBeforeMountingWithoutFocus() throws Exception {
        var allow = new AtomicBoolean(false);
        var commits = new AtomicInteger();
        var focuses = new AtomicInteger();
        var currentWorkspace = new AtomicReference<SessionWorkspace>();
        var events = new ArrayList<String>();
        var effects = new SessionWorkspace.WindowEffects() {
            @Override public boolean acceptsSessions() { return true; }
            @Override public boolean canActivateDocked(boolean focus) { return allow.get(); }
            @Override public boolean canLeaveEditor() { return true; }
            @Override public boolean hasRow(ActiveSessionNode session) { return true; }
            @Override public void prepareMount(ActiveSessionNode session, boolean focus) { }
            @Override public void mounted(ActiveSessionNode session) { }
            @Override public void reveal(ActiveSessionNode session) { events.add("reveal"); }
            @Override public void publish(ActiveSessionNode session) {
                assertThat(currentWorkspace.get().committedSession()).containsSame(session);
                events.add("publish");
                commits.incrementAndGet();
            }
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
            currentWorkspace.set(workspace);
            var target = session(1);
            assertThat(workspace.activate(target, false)).isFalse();
            workspace.register(target);
            assertThat(workspace.activate(target, false)).isFalse();
            assertThat(workspace.selectedSession()).isEmpty();
            allow.set(true);
            assertThat(workspace.activate(target, false)).isTrue();
            assertThat(workspace.selectedSession()).containsSame(target);
            assertThat(workspace.committedSession()).containsSame(target);
            assertThat(commits).hasValue(1);
            assertThat(focuses).hasValue(0);
            assertThat(events).containsExactly("reveal", "publish");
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
            @Override public void withdraw(ActiveSessionNode session) { }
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
            assertThat(workspace.findSession(first.id())).isEmpty();
            assertThat(workspace.findSession(second.id())).containsSame(second);
            assertThat(workspace.committedSession()).containsSame(second);
            assertThat(closes).hasValue(1);
        });
        close.completeExceptionally(new IllegalStateException("cleanup"));
        SwingUtilities.invokeAndWait(() -> {
            assertThat(first.stateLabel()).isEqualTo("CLOSE FAILED");
            assertThat(removed).isEmpty();
            assertThat(failed).containsExactly(first);
            assertThat(workspace.committedSession()).containsSame(second);
            assertThat(workspace.retiring()).containsExactly(workspace.retire(first));
        });
    }

    @Test
    void retirementIsPublishedBeforeReentrantEffectsAndRejectsForeignNodes() throws Exception {
        var holder = new AtomicReference<SessionWorkspace>();
        var observed = new AtomicReference<CompletionStage<Void>>();
        var events = new ArrayList<String>();
        var close = new CompletableFuture<Void>();
        var target = session(1);
        var foreign = session(1);
        var workspace = new SessionWorkspace(new WorkspacePanel(), new SessionWorkspace.RetirementEffects() {
            @Override public void withdraw(ActiveSessionNode session) {
                events.add("withdraw");
                assertThat(holder.get().retiring()).containsExactly(holder.get().retire(session));
                assertThat(holder.get().findSession(session.id())).isEmpty();
                observed.set(holder.get().retire(session));
            }
            @Override public void beforeRetirement(ActiveSessionNode session) { events.add("fullscreen"); }
            @Override public CompletionStage<Void> close(ActiveSessionNode session) { events.add("close"); return close; }
            @Override public void retirementStarted(ActiveSessionNode session) {
                events.add("started");
                assertThat(holder.get().retire(session)).isSameAs(observed.get());
            }
            @Override public void retirementCompleted(ActiveSessionNode session, Throwable failure) { events.add("completed"); }
        });
        holder.set(workspace);
        SwingUtilities.invokeAndWait(() -> {
            workspace.register(target);
            workspace.retire(foreign);
            workspace.retire(foreign);
            assertThat(events).isEmpty();
            var stage = workspace.retire(target);
            assertThat(stage).isSameAs(observed.get());
            assertThat(workspace.retiring()).containsExactly(stage);
            assertThat(events).containsExactly("withdraw", "fullscreen", "close", "started");
            assertThat(workspace.retire(target)).isSameAs(stage);
            assertThat(events).containsExactly("withdraw", "fullscreen", "close", "started");
        });
        close.complete(null);
        SwingUtilities.invokeAndWait(() -> assertThat(events).endsWith("completed"));
    }

    @Test
    void synchronousCloseFailureRemainsTrackedAndCompletesOnEdt() throws Exception {
        var target = session(1);
        var failure = new IllegalStateException("close failed");
        var reported = new AtomicReference<Throwable>();
        var workspace = new SessionWorkspace(new WorkspacePanel(), new SessionWorkspace.RetirementEffects() {
            @Override public void withdraw(ActiveSessionNode session) { }
            @Override public void beforeRetirement(ActiveSessionNode session) { }
            @Override public CompletionStage<Void> close(ActiveSessionNode session) { throw failure; }
            @Override public void retirementStarted(ActiveSessionNode session) { }
            @Override public void retirementCompleted(ActiveSessionNode session, Throwable problem) {
                assertThat(SwingUtilities.isEventDispatchThread()).isTrue();
                reported.set(problem);
            }
        });
        SwingUtilities.invokeAndWait(() -> {
            workspace.register(target);
            var stage = workspace.retire(target);
            assertThat(stage.toCompletableFuture()).isCompletedExceptionally();
            assertThat(workspace.retiring()).containsExactly(stage);
            assertThat(workspace.retire(target)).isSameAs(stage);
        });
        SwingUtilities.invokeAndWait(() -> {
            assertThat(reported.get()).isSameAs(failure);
            assertThat(target.stateLabel()).isEqualTo("CLOSE FAILED");
        });
    }

    @Test
    void onlyExposesTheMountedTerminalAndKeepsItsOrdinalWhenAnotherSessionCloses() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var panel = new WorkspacePanel();
            var workspace = new SessionWorkspace(panel);
            var first = session(1);
            var third = session(3);
            first.updateRemoteTitle("sh");
            third.updateRemoteTitle("sh");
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
