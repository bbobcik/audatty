package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.app.gui.GuiLayouts;

import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * Read-only overview for an externally-owned configuration group.
 */
public final class VirtualGroupOverviewPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    public VirtualGroupOverviewPanel(String groupName, String sourceType, String sourceStatus) {
        super(GuiLayouts.settingsForm());
        add(new JLabel("Virtual group"), "");
        add(new JLabel(groupName), "growx, wrap");
        add(new JLabel("Source"), "");
        add(new JLabel(sourceType), "growx, wrap");
        if (!sourceStatus.isBlank()) {
            add(new JLabel("Status"), "");
            add(new JLabel(sourceStatus), "growx, wrap");
        }
        add(new JLabel("Editability"), "");
        add(new JLabel("Connection fields are owned by the external source."), "growx, wrap");
    }
}
