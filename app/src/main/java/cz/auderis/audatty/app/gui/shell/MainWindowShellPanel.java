package cz.auderis.audatty.app.gui.shell;

import cz.auderis.audatty.settings.UiLayoutSettings;
import net.miginfocom.swing.MigLayout;

import javax.swing.JSplitPane;
import javax.swing.JPanel;

/**
 * High-level composition component for the main application window.
 */
public final class MainWindowShellPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    private final JSplitPane splitPane;

    public MainWindowShellPanel(
            ConnectionManagerPanel connectionManagerPanel,
            WorkspacePanel workspacePanel,
            StatusBarPanel statusBarPanel,
            UiLayoutSettings layoutSettings
    ) {
        super(new MigLayout("insets 0, fill, gap 0", "[grow,fill]", "[grow,fill][]"));
        splitPane = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, connectionManagerPanel, workspacePanel);
        splitPane.setResizeWeight(0.0);
        splitPane.setDividerLocation(layoutSettings.connectionManagerDividerLocation());
        add(splitPane, "cell 0 0, grow");
        add(statusBarPanel, "cell 0 1, growx");
    }

    /**
     * Returns the current connection manager divider location.
     */
    public int dividerLocation() {
        return splitPane.getDividerLocation();
    }
}
