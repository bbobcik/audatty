package cz.auderis.audatty.app.gui.session;

import cz.auderis.audatty.app.gui.session.SessionWorkspace;
import cz.auderis.audatty.app.gui.shell.MainWindowShellPanel;
import cz.auderis.audatty.settings.UiLayoutSettings;

import javax.swing.Action;
import javax.swing.JFrame;
import java.awt.Dimension;
import java.util.function.UnaryOperator;

/** Owns compact mode and the corresponding desktop chrome and action state. */
public final class DesktopChrome {
    private final JFrame frame;
    private final MainWindowShellPanel shell;
    private final SessionWorkspace sessions;
    private final Action manager;
    private final Action detailedStatus;
    private final Action toolbar;
    private final Action compact;
    private final Runnable refreshEditing;
    private UiLayoutSettings.ChromeVisibility beforeCompact;

    public DesktopChrome(JFrame frame, MainWindowShellPanel shell, SessionWorkspace sessions,
                  Action manager, Action detailedStatus, Action toolbar, Action compact,
                  UiLayoutSettings.ChromeVisibility beforeCompact, Runnable refreshEditing) {
        this.frame = frame;
        this.shell = shell;
        this.sessions = sessions;
        this.manager = manager;
        this.detailedStatus = detailedStatus;
        this.toolbar = toolbar;
        this.compact = compact;
        this.beforeCompact = beforeCompact;
        this.refreshEditing = refreshEditing;
    }

    public UiLayoutSettings.ChromeVisibility beforeCompact() {
        return beforeCompact;
    }

    public void toggleCompact() {
        var previous = beforeCompact;
        beforeCompact = previous == null ? shell.chromeVisibility() : null;
        apply(previous == null ? new UiLayoutSettings.ChromeVisibility(false, false, false) : previous);
    }

    public void change(UnaryOperator<UiLayoutSettings.ChromeVisibility> edit) {
        var previous = beforeCompact == null ? shell.chromeVisibility() : beforeCompact;
        beforeCompact = null;
        apply(edit.apply(previous));
    }

    public void restore(UiLayoutSettings.ChromeVisibility visibility, UiLayoutSettings.ChromeVisibility previous) {
        beforeCompact = previous;
        apply(visibility);
    }

    public void apply(UiLayoutSettings.ChromeVisibility visibility) {
        shell.setChromeVisibility(visibility);
        boolean compactMode = beforeCompact != null;
        shell.setCompactMode(compactMode);
        frame.setMinimumSize(compactMode ? new Dimension(640, 420) : new Dimension(920, 560));
        manager.putValue(Action.SELECTED_KEY, visibility.manager());
        detailedStatus.putValue(Action.SELECTED_KEY, visibility.detailedStatus());
        toolbar.putValue(Action.SELECTED_KEY, visibility.sessionToolbar());
        sessions.sessions().forEach(session -> session.view().setToolsVisible(visibility.sessionToolbar()));
        compact.putValue(Action.SELECTED_KEY, compactMode);
        refreshEditing.run();
    }
}
