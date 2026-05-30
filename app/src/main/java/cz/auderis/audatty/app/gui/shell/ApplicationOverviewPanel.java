package cz.auderis.audatty.app.gui.shell;

import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * Workspace view for the application root node.
 */
public final class ApplicationOverviewPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    public ApplicationOverviewPanel(String applicationName, int sourceCount, Runnable preferencesAction) {
        super(new MigLayout("insets 16 18 16 18, fillx", "[right]16[grow,fill]", ""));
        add(new JLabel("Application"), "");
        add(new JLabel(applicationName), "growx, wrap");
        add(new JLabel("Sources"), "");
        final String sourceCountText = Integer.toString(sourceCount);
        add(new JLabel(sourceCountText), "growx, wrap");
        JButton preferencesButton = new JButton("Application Preferences");
        preferencesButton.addActionListener(event -> preferencesAction.run());
        add(preferencesButton, "skip, right");
    }
}
