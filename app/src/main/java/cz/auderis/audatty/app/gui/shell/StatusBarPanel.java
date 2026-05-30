package cz.auderis.audatty.app.gui.shell;

import com.google.inject.Inject;
import net.miginfocom.swing.MigLayout;

import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * Displays selected session and integration status at the bottom of the main window.
 */
public final class StatusBarPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    private final JLabel statusLabel = new JLabel("DISCONNECTED");
    private final JLabel mcpStatusLabel = new JLabel("MCP: STOPPED");

    @Inject
    public StatusBarPanel() {
        super(new MigLayout("fillx, insets 4 8 4 8", "[grow][]", ""));
        add(statusLabel, "growx");
        add(mcpStatusLabel);
    }

    /**
     * Updates the primary status text.
     */
    public void setStatusText(String text) {
        statusLabel.setText(text);
    }

    /**
     * Updates the MCP status text.
     */
    public void setMcpStatusText(String text) {
        mcpStatusLabel.setText(text);
    }
}
