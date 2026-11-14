package cz.auderis.audatty.app.gui.shell;

import com.google.inject.Inject;
import net.miginfocom.swing.MigLayout;

import javax.swing.JLabel;
import javax.swing.JButton;
import javax.swing.JPanel;

/**
 * Displays selected session and integration status at the bottom of the main window.
 */
public final class StatusBarPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    private final JLabel statusLabel = new JLabel("DISCONNECTED");
    private final JLabel mcpStatusLabel = new JLabel("MCP: STOPPED");
    private final JButton retryShutdown = new JButton("Retry");
    private boolean showDetails = true;
    private boolean shuttingDown;

    @Inject
    public StatusBarPanel() {
        super(new MigLayout("fillx, insets 4 8 4 8", "[0,grow,fill][][]", ""));
        statusLabel.putClientProperty("html.disable", true);
        add(statusLabel, "growx");
        retryShutdown.setVisible(false);
        add(retryShutdown);
        add(mcpStatusLabel);
    }

    /**
     * Updates the primary status text.
     */
    public void setStatusText(String text) {
        statusLabel.setText(text);
        statusLabel.setToolTipText(text);
    }

    /**
     * Updates the MCP status text.
     */
    public void setMcpStatusText(String text) {
        mcpStatusLabel.setText(text);
    }

    public void setDetailsVisible(boolean visible) {
        showDetails = visible;
        statusLabel.setVisible(showDetails || shuttingDown);
        mcpStatusLabel.setVisible(showDetails);
        setVisible(showDetails || shuttingDown);
    }

    /** Shows shutdown progress and, when provided, offers to resume watching it. */
    public void setShutdownStatus(String text, Runnable retry) {
        shuttingDown = true;
        setDetailsVisible(showDetails);
        setStatusText(text);
        for (var listener : retryShutdown.getActionListeners()) {
            retryShutdown.removeActionListener(listener);
        }
        if (retry != null) {
            retryShutdown.addActionListener(_ -> retry.run());
        }
        retryShutdown.setVisible(retry != null);
    }
}
