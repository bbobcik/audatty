package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.shell.WorkspacePanel;
import cz.auderis.audatty.app.gui.shell.DetachedSessionWindow;
import cz.auderis.audatty.settings.WindowPlacement;

import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.List;
import java.util.Set;
import java.util.HashSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/** Owns the mounted workspace view and the committed session on the EDT. */
final class SessionWorkspace {
    private final WorkspacePanel panel;
    private final RetirementEffects retirementEffects;
    private final Map<String, ActiveSessionNode> live = new HashMap<>();
    private final Set<CompletionStage<Void>> retiring = new HashSet<>();
    private final Map<ActiveSessionNode, DetachedSessionWindow> detached = new HashMap<>();
    private ActiveSessionNode session;
    private ActiveSessionNode committed;

    SessionWorkspace(WorkspacePanel panel) {
        this(panel, null);
    }

    SessionWorkspace(WorkspacePanel panel, RetirementEffects retirementEffects) {
        this.panel = panel;
        this.retirementEffects = retirementEffects;
    }

    interface RetirementEffects {
        void beforeRetirement(ActiveSessionNode session);
        CompletionStage<Void> close(ActiveSessionNode session);
        void retirementStarted(ActiveSessionNode session);
        void retirementCompleted(ActiveSessionNode session, Throwable failure);
    }

    void register(ActiveSessionNode active) {
        if (live.putIfAbsent(active.id, active) != null) throw new IllegalStateException("Duplicate session ID");
    }

    Optional<ActiveSessionNode> findSession(String runtimeId) {
        return Optional.ofNullable(live.get(runtimeId == null ? "" : runtimeId.trim()));
    }

    Set<ActiveSessionNode> sessions() {
        return Set.copyOf(live.values());
    }

    boolean contains(ActiveSessionNode active) {
        return active != null && live.get(active.id) == active;
    }

    List<CompletionStage<Void>> retiring() {
        return List.copyOf(retiring);
    }

    CompletionStage<Void> retire(ActiveSessionNode active) {
        retirementEffects.beforeRetirement(active);
        if (!live.remove(active.id, active)) {
            return active.retirement == null ? CompletableFuture.completedFuture(null) : active.retirement;
        }
        CompletionStage<Void> cleanup = retirementEffects.close(active);
        active.retirement = cleanup;
        retirementEffects.retirementStarted(active);
        retiring.add(cleanup);
        cleanup.whenComplete((_, failure) -> SwingUtilities.invokeLater(() -> {
            if (failure == null) retiring.remove(cleanup);
            else active.retirementFailed = true;
            retirementEffects.retirementCompleted(active, failure);
        }));
        return cleanup;
    }

    Optional<ActiveSessionNode> selectedSession() {
        return Optional.ofNullable(session).filter(active -> !active.isRetiring());
    }

    void showSession(ActiveSessionNode active) {
        if (session != active || !SwingUtilities.isDescendingFrom(active.view(), panel)) {
            session = active;
            panel.showContent(active.view());
        }
    }

    Optional<ActiveSessionNode> committedSession() {
        return Optional.ofNullable(committed).filter(active -> !active.isRetiring());
    }

    boolean isCommitted(ActiveSessionNode active) {
        return committed == active;
    }

    void commitSession(ActiveSessionNode active) {
        committed = active;
    }

    Optional<DetachedSessionWindow> detachedWindow(ActiveSessionNode active) {
        return Optional.ofNullable(detached.get(active));
    }

    Optional<WindowPlacement> detachedPlacement(ActiveSessionNode active) {
        return detachedWindow(active).flatMap(DetachedSessionWindow::placement);
    }

    void registerDetached(ActiveSessionNode active, DetachedSessionWindow window) {
        detached.put(active, window);
    }

    DetachedSessionWindow removeDetached(ActiveSessionNode active) {
        return detached.remove(active);
    }

    void showConfiguration(JComponent content) {
        session = null;
        panel.showContent(content);
    }

    void clear() {
        session = null;
        panel.clearContent();
    }
}
