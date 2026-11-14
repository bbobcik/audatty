package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.shell.WorkspacePanel;

import javax.swing.JComponent;
import java.util.Optional;

/** Owns the mounted workspace view and the committed session on the EDT. */
final class SessionWorkspace {
    private final WorkspacePanel panel;
    private ActiveSessionNode session;

    SessionWorkspace(WorkspacePanel panel) {
        this.panel = panel;
    }

    Optional<ActiveSessionNode> selectedSession() {
        return Optional.ofNullable(session).filter(active -> !active.isRetiring());
    }

    void showSession(ActiveSessionNode active) {
        if (session != active) {
            session = active;
            panel.showContent(active.view());
        }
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
