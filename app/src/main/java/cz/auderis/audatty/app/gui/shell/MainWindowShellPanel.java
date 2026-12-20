package cz.auderis.audatty.app.gui.shell;

import cz.auderis.audatty.settings.UiLayoutSettings;
import net.miginfocom.swing.MigLayout;

import javax.swing.JSplitPane;
import javax.swing.JPanel;
import javax.swing.Action;

/**
 * High-level composition component for the main application window.
 */
public final class MainWindowShellPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    private final JSplitPane splitPane;
    private final ConnectionManagerPanel managerPanel;
    private final StatusBarPanel statusBar;
    private final WorkspaceToolStrip controls;
    private final int dividerSize;
    private int expandedDivider;
    private int fittedDivider = -1;
    private transient UiLayoutSettings.ChromeVisibility visibility;

    public MainWindowShellPanel(
            ConnectionManagerPanel connectionManagerPanel,
            WorkspacePanel workspacePanel,
            StatusBarPanel statusBarPanel,
            UiLayoutSettings layoutSettings,
            Action connections,
            Action overview,
            Action compact,
            MainWindowActionSet actions,
            Action findConnections
    ) {
        super(new MigLayout("insets 0, fill, gap 0, hidemode 3", "[][0,grow,fill]", "[0,grow,fill][]"));
        this.managerPanel = connectionManagerPanel;
        this.statusBar = statusBarPanel;
        splitPane = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, connectionManagerPanel, workspacePanel);
        splitPane.setResizeWeight(0.0);
        dividerSize = splitPane.getDividerSize();
        expandedDivider = layoutSettings.connectionManagerDividerLocation();
        controls = new WorkspaceToolStrip(connections, overview, compact, actions, findConnections);
        add(controls, "cell 0 0, growy");
        add(splitPane, "cell 1 0, grow");
        add(statusBarPanel, "cell 0 1 2 1, growx");
        setChromeVisibility(layoutSettings.chromeVisibility());
    }

    public void setCompactMode(boolean compact) {
        controls.setVisible(!compact);
    }

    /**
     * Returns the current connection manager divider location.
     */
    public int dividerLocation() {
        return splitPane.getDividerLocation();
    }

    public int expandedDividerLocation() {
        if (fittedDivider >= 0 && splitPane.getDividerLocation() == fittedDivider) return expandedDivider;
        return visibility.manager() && splitPane.getDividerLocation() > 0 ? splitPane.getDividerLocation() : expandedDivider;
    }

    public void fitTerminal(int missingWidth) {
        if (!visibility.manager() || missingWidth <= 0) return;
        expandedDivider = expandedDividerLocation();
        fittedDivider = Math.max(0, splitPane.getDividerLocation() - missingWidth);
        splitPane.setDividerLocation(fittedDivider);
    }

    public void setExpandedDividerLocation(int pixels) {
        fittedDivider = -1;
        expandedDivider = pixels;
        if (visibility.manager()) splitPane.setDividerLocation(pixels);
    }

    public UiLayoutSettings.ChromeVisibility chromeVisibility() {
        return visibility;
    }

    public void setChromeVisibility(UiLayoutSettings.ChromeVisibility next) {
        if (visibility != null && visibility.manager()) expandedDivider = expandedDividerLocation();
        boolean managerChanged = visibility == null || visibility.manager() != next.manager();
        visibility = next;
        statusBar.setDetailsVisible(next.detailedStatus());
        if (managerChanged) {
            fittedDivider = -1;
            splitPane.setLeftComponent(next.manager() ? managerPanel : null);
            splitPane.setDividerSize(next.manager() ? dividerSize : 0);
            splitPane.setDividerLocation(next.manager() ? expandedDivider : 0);
        }
        revalidate();
        repaint();
    }
}
