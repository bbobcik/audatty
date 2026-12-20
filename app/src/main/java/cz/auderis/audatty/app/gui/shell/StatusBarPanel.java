package cz.auderis.audatty.app.gui.shell;

import com.google.inject.Inject;
import cz.auderis.audatty.app.gui.GuiDefaults;
import cz.auderis.audatty.app.gui.WorkspaceIcon;
import net.miginfocom.swing.MigLayout;

import javax.swing.JLabel;
import javax.swing.JButton;
import javax.swing.JPanel;

/**
 * Displays selected session and integration status at the bottom of the main window.
 */
public final class StatusBarPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    private final JLabel statusLabel = new JLabel(" ");
    private final JLabel mcpStatusLabel = new JLabel();
    private final JButton retryShutdown = new JButton("Retry");
    private boolean showDetails = true;
    private boolean shuttingDown;
    private boolean mcpVisible;

    @Inject
    public StatusBarPanel() {
        super(new MigLayout("fillx, hidemode 3, insets 1 8 1 8", "[0,grow,fill][][]", ""));
        setBackground(GuiDefaults.TOOL_SURFACE);
        setBorder(javax.swing.BorderFactory.createMatteBorder(1, 0, 0, 0, GuiDefaults.TOOL_EDGE));
        statusLabel.putClientProperty("html.disable", true);
        GuiDefaults.applyInfoFont(statusLabel);
        GuiDefaults.applyInfoFont(mcpStatusLabel);
        add(statusLabel, "growx");
        retryShutdown.setVisible(false);
        add(retryShutdown);
        add(mcpStatusLabel);
        mcpStatusLabel.setVisible(false);
    }

    /**
     * Updates the primary status text.
     */
    public void setStatusText(String text) {
        setStatus(text, null, text);
    }

    public void setStatus(String text, WorkspaceIcon icon, String details) {
        statusLabel.setText(text);
        statusLabel.setIcon(icon);
        var role = icon == WorkspaceIcon.ERROR ? cz.auderis.audatty.app.gui.GuiPalette.FAILURE
                : cz.auderis.audatty.app.gui.GuiPalette.BODY;
        statusLabel.setForeground(role.on(this));
        statusLabel.setToolTipText(details);
    }

    /**
     * Updates the MCP status text.
     */
    public void setMcpStatusText(String text) {
        mcpStatusLabel.setText(text);
        mcpVisible = !text.isBlank();
        mcpStatusLabel.setVisible(showDetails && mcpVisible);
    }

    public void setDetailsVisible(boolean visible) {
        showDetails = visible;
        statusLabel.setVisible(showDetails || shuttingDown);
        mcpStatusLabel.setVisible(showDetails && mcpVisible);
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
