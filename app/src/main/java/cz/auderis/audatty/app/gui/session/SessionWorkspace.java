package cz.auderis.audatty.app.gui.session;

import cz.auderis.audatty.app.gui.shell.WorkspacePanel;
import cz.auderis.audatty.app.gui.shell.DetachedSessionWindow;
import cz.auderis.audatty.settings.WindowPlacement;

import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import javax.swing.JFrame;
import java.awt.Window;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.List;
import java.util.Set;
import java.util.HashSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/** Owns the mounted workspace view and the committed session on the EDT. */
public final class SessionWorkspace {
    private final WorkspacePanel panel;
    private final RetirementEffects retirementEffects;
    private final WindowEffects windowEffects;
    private final Map<String, ActiveSessionNode> live = new HashMap<>();
    private final Set<CompletionStage<Void>> retiring = new HashSet<>();
    private final Map<ActiveSessionNode, DetachedSessionWindow> detached = new HashMap<>();
    private ActiveSessionNode session;
    private ActiveSessionNode committed;
    private Object owner;

    public SessionWorkspace(WorkspacePanel panel) {
        this(panel, null);
    }

    public SessionWorkspace(WorkspacePanel panel, RetirementEffects retirementEffects) {
        this(panel, retirementEffects, null);
    }

    public SessionWorkspace(WorkspacePanel panel, RetirementEffects retirementEffects, WindowEffects windowEffects) {
        this.panel = panel;
        this.retirementEffects = retirementEffects;
        this.windowEffects = windowEffects;
    }

    public interface RetirementEffects {
        void withdraw(ActiveSessionNode session);
        void beforeRetirement(ActiveSessionNode session);
        CompletionStage<Void> close(ActiveSessionNode session);
        void retirementStarted(ActiveSessionNode session);
        void retirementCompleted(ActiveSessionNode session, Throwable failure);
    }

    public interface WindowEffects {
        boolean acceptsSessions();
        boolean canActivateDocked(boolean requestKeyboardFocus);
        boolean canLeaveEditor();
        boolean hasRow(ActiveSessionNode session);
        void prepareMount(ActiveSessionNode session, boolean requestKeyboardFocus);
        void mounted(ActiveSessionNode session);
        void reveal(ActiveSessionNode session);
        void publish(ActiveSessionNode session);
        void focus(ActiveSessionNode session, Window owner);
        void refresh();
        void exitFullScreen(ActiveSessionNode session);
        DetachedSessionWindow createWindow(ActiveSessionNode session);
        void showPlaceholder(ActiveSessionNode session);
        void validateMain();
        void moveFailed(ActiveSessionNode session, boolean returning);
    }

    public Object owner() { return owner; }
    public void owner(Object owner) { this.owner = owner; }

    public boolean activate(ActiveSessionNode active, boolean requestKeyboardFocus) {
        if (!windowEffects.acceptsSessions() || !contains(active)) return false;
        if (detachedWindow(active).isEmpty()) {
            if (!windowEffects.canActivateDocked(requestKeyboardFocus)) return false;
            if (!windowEffects.hasRow(active) || !contains(active)) return false;
            mount(active, requestKeyboardFocus);
        }
        commitSelection(active);
        if (requestKeyboardFocus) windowEffects.focus(active, null);
        windowEffects.refresh();
        return true;
    }

    public void mount(ActiveSessionNode active, boolean requestKeyboardFocus) {
        windowEffects.prepareMount(active, requestKeyboardFocus);
        owner = active;
        showSession(active);
        windowEffects.mounted(active);
    }

    public boolean canMove(ActiveSessionNode active) {
        return windowEffects.acceptsSessions() && contains(active)
                && !active.hasVisibleModalDialog();
    }

    public boolean canDock(ActiveSessionNode active, Window window) {
        return canMove(active) && Arrays.stream(window.getOwnedWindows()).noneMatch(Window::isShowing);
    }

    public boolean detach(ActiveSessionNode active, WindowPlacement placement, boolean requestKeyboardFocus) {
        if (!canMove(active) || detachedWindow(active).isPresent()) return false;
        windowEffects.exitFullScreen(active);
        boolean displayed = selectedSession().orElse(null) == active;
        var window = windowEffects.createWindow(active);
        active.terminalPanel().setViewportResizeSuspended(true);
        boolean moved = false;
        try {
            registerDetached(active, window);
            window.mount(active.view());
            window.restore(placement);
            window.setAutoRequestFocus(requestKeyboardFocus);
            window.setVisible(true);
            window.validate();
            if (displayed) windowEffects.showPlaceholder(active);
            moved = true;
        } catch (RuntimeException failure) {
            removeDetached(active);
            if (displayed) showSession(active);
            window.dispose();
        } finally {
            windowEffects.validateMain();
            active.terminalPanel().setViewportResizeSuspended(false);
        }
        if (!moved) {
            windowEffects.moveFailed(active, false);
            return false;
        }
        if (requestKeyboardFocus) {
            commitSelection(active);
            windowEffects.focus(active, window);
        }
        windowEffects.refresh();
        return true;
    }

    public boolean reattach(ActiveSessionNode active, boolean requestKeyboardFocus) {
        var window = detachedWindow(active).orElse(null);
        if (window == null || !canDock(active, window) || !windowEffects.canLeaveEditor() || !canDock(active, window)
                || detachedWindow(active).orElse(null) != window) return false;
        windowEffects.exitFullScreen(active);
        var previousView = panel.getComponentCount() == 0 ? null : (JComponent) panel.getComponent(0);
        var previousSession = selectedSession().orElse(null);
        var previousOwner = owner;
        active.terminalPanel().setViewportResizeSuspended(true);
        boolean moved = false;
        try {
            removeDetached(active);
            owner = active;
            showSession(active);
            windowEffects.validateMain();
            window.dispose();
            moved = true;
        } catch (RuntimeException failure) {
            owner = previousOwner;
            if (previousSession != null) showSession(previousSession);
            else if (previousView != null) showConfiguration(previousView);
            else clear();
            registerDetached(active, window);
            window.mount(active.view());
            window.setVisible(true);
            window.validate();
        } finally {
            active.terminalPanel().setViewportResizeSuspended(false);
        }
        if (!moved) {
            windowEffects.moveFailed(active, true);
            return false;
        }
        return activate(active, requestKeyboardFocus);
    }

    public void park(ActiveSessionNode active, JFrame window) {
        active.terminalPanel().setViewportResizeSuspended(true);
        try {
            removeDetached(active);
            window.setContentPane(new javax.swing.JPanel());
            window.dispose();
        } finally {
            active.terminalPanel().setViewportResizeSuspended(false);
        }
    }

    public void register(ActiveSessionNode active) {
        if (live.putIfAbsent(active.id(), active) != null) throw new IllegalStateException("Duplicate session ID");
    }

    public Optional<ActiveSessionNode> findSession(String runtimeId) {
        return Optional.ofNullable(live.get(runtimeId == null ? "" : runtimeId.trim()));
    }

    public Set<ActiveSessionNode> sessions() {
        return Set.copyOf(live.values());
    }

    public boolean contains(ActiveSessionNode active) {
        return active != null && live.get(active.id()) == active;
    }

    List<CompletionStage<Void>> retiring() {
        return List.copyOf(retiring);
    }

    public boolean hasPendingRetirements() {
        return retiring.stream().anyMatch(stage -> !stage.toCompletableFuture().isDone());
    }

    public CompletableFuture<Void> retirementCompletion() {
        return CompletableFuture.allOf(retiring.stream().map(CompletionStage::toCompletableFuture)
                .toArray(CompletableFuture[]::new));
    }

    public CompletionStage<Void> retire(ActiveSessionNode active) {
        if (!live.remove(active.id(), active)) {
            return active.retirement == null ? CompletableFuture.completedFuture(null) : active.retirement;
        }
        var cleanup = new CompletableFuture<Void>();
        active.retirement = cleanup;
        retiring.add(cleanup);
        cleanup.whenComplete((_, failure) -> SwingUtilities.invokeLater(() -> {
            if (failure == null) retiring.remove(cleanup);
            else active.retirementFailed = true;
            retirementEffects.retirementCompleted(active, failure);
        }));
        RuntimeException startupFailure = null;
        try { retirementEffects.withdraw(active); }
        catch (RuntimeException failure) { startupFailure = failure; }
        try { retirementEffects.beforeRetirement(active); }
        catch (RuntimeException failure) { startupFailure = combine(startupFailure, failure); }
        CompletionStage<Void> closing;
        try { closing = retirementEffects.close(active); }
        catch (RuntimeException failure) { closing = CompletableFuture.failedFuture(failure); }
        try { retirementEffects.retirementStarted(active); }
        catch (RuntimeException failure) { startupFailure = combine(startupFailure, failure); }
        var desktopFailure = startupFailure;
        closing.whenComplete((_, failure) -> {
            if (desktopFailure != null) {
                if (failure != null && failure != desktopFailure) desktopFailure.addSuppressed(failure);
                cleanup.completeExceptionally(desktopFailure);
            } else if (failure != null) cleanup.completeExceptionally(failure);
            else cleanup.complete(null);
        });
        return cleanup;
    }

    private static RuntimeException combine(RuntimeException first, RuntimeException next) {
        if (first == null) return next;
        if (first != next) first.addSuppressed(next);
        return first;
    }

    public Optional<ActiveSessionNode> selectedSession() {
        return Optional.ofNullable(session).filter(active -> !active.isRetiring());
    }

    public void showSession(ActiveSessionNode active) {
        if (session != active || !SwingUtilities.isDescendingFrom(active.view(), panel)) {
            session = active;
            panel.showContent(active.view());
        }
    }

    public Optional<ActiveSessionNode> committedSession() {
        return Optional.ofNullable(committed).filter(active -> !active.isRetiring());
    }

    public boolean isCommitted(ActiveSessionNode active) {
        return committed == active;
    }

    void commitSession(ActiveSessionNode active) {
        committed = active;
    }

    public void commitSelection(ActiveSessionNode active) {
        windowEffects.reveal(active);
        publishSelection(active);
    }

    public void publishSelection(ActiveSessionNode active) {
        commitSession(active);
        windowEffects.publish(active);
    }

    public Optional<DetachedSessionWindow> detachedWindow(ActiveSessionNode active) {
        return Optional.ofNullable(detached.get(active));
    }

    public Optional<WindowPlacement> detachedPlacement(ActiveSessionNode active) {
        return detachedWindow(active).flatMap(DetachedSessionWindow::placement);
    }

    void registerDetached(ActiveSessionNode active, DetachedSessionWindow window) {
        detached.put(active, window);
    }

    public DetachedSessionWindow removeDetached(ActiveSessionNode active) {
        return detached.remove(active);
    }

    public void showConfiguration(JComponent content) {
        session = null;
        panel.showContent(content);
    }

    public void clear() {
        session = null;
        panel.clearContent();
    }
}
