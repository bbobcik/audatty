package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.settings.SavedServerProfile;
import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * Read-only overview for an externally-owned saved server.
 */
public final class VirtualServerOverviewPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    public VirtualServerOverviewPanel(SavedServerProfile profile, String sourceId, Runnable openSessionAction) {
        super(new MigLayout("insets 16 18 16 18, fillx", "[right]16[grow,fill]", ""));
        add(new JLabel("Virtual server"), "");
        add(new JLabel(profile.name()), "growx, wrap");
        add(new JLabel("Endpoint"), "");
        add(new JLabel(profile.username() + "@" + profile.host() + ":" + profile.port()), "growx, wrap");
        add(new JLabel("Source"), "");
        add(new JLabel(sourceId), "growx, wrap");
        add(new JLabel("Editability"), "");
        add(new JLabel("Host, port, user, and key path are owned by OpenSSH config."), "growx, wrap");
        JButton connectButton = new JButton("Open Session");
        connectButton.addActionListener(event -> openSessionAction.run());
        add(connectButton, "skip, right");
    }
}
