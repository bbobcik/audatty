package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.app.gui.GuiLayouts;
import cz.auderis.audatty.settings.SavedServerProfile;

import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * Read-only overview for an externally-owned saved server.
 */
public final class VirtualServerOverviewPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    public VirtualServerOverviewPanel(SavedServerProfile profile, String sourceId) {
        super(GuiLayouts.settingsForm());
        setOpaque(false);
        add(new JLabel("Source"), "");
        add(new JLabel(sourceId), "growx, wrap");
        var guidance = new javax.swing.JTextArea("Edit the host, port, account, and key path in OpenSSH config. Use Appearance for this profile’s Audatty overrides.");
        guidance.setEditable(false);
        guidance.setOpaque(false);
        guidance.setLineWrap(true);
        guidance.setWrapStyleWord(true);
        add(guidance, "span, growx, wmin 0, wrap");
    }
}
