package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.shell.WorkspacePanel;
import cz.auderis.audatty.app.gui.shell.DetachedSessionWindow;
import cz.auderis.audatty.settings.WindowPlacement;

import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** Owns the mounted workspace view and the committed session on the EDT. */
final class SessionWorkspace {
    private final WorkspacePanel panel;
    private final Map<ActiveSessionNode, DetachedSessionWindow> detached = new HashMap<>();
    private ActiveSessionNode session;
    private ActiveSessionNode committed;

    SessionWorkspace(WorkspacePanel panel) {
        this.panel = panel;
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
