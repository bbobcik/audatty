package cz.auderis.audatty.app.gui.config;

import net.miginfocom.swing.MigLayout;

import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * Read-only overview for an externally-owned configuration group.
 */
public final class VirtualGroupOverviewPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    public VirtualGroupOverviewPanel(String groupName, String sourceType) {
        super(new MigLayout("insets 16 18 16 18, fillx", "[right]16[grow,fill]", ""));
        add(new JLabel("Virtual group"), "");
        add(new JLabel(groupName), "growx, wrap");
        add(new JLabel("Source"), "");
        add(new JLabel(sourceType), "growx, wrap");
        add(new JLabel("Editability"), "");
        add(new JLabel("Connection fields are owned by the external source."), "growx, wrap");
    }
}
