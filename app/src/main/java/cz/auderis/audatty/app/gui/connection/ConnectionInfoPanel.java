package cz.auderis.audatty.app.gui.connection;

import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.app.gui.GuiDefaults;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import lombok.extern.slf4j.Slf4j;
import net.miginfocom.swing.MigLayout;

import javax.swing.JComponent;
import javax.swing.AbstractAction;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPopupMenu;
import java.awt.event.ActionEvent;

/**
 * Provides connection info panel behavior for desktop application code.
 */

@Slf4j
public final class ConnectionInfoPanel extends JComponent {

    private static final long serialVersionUID = 1L;

    private final transient SshConnectionParameters parameters;

    public ConnectionInfoPanel(SshConnectionParameters parameters) {
        this.parameters = parameters;
        log.debug("Connection info panel created host={} port={} username={} authentication={}",
                parameters.host(),
                parameters.port(),
                parameters.username(),
                authenticationKind(parameters));
        setLayout(new MigLayout("insets 8, fillx", "[grow][]", "[]"));
        final String summaryText = summary(parameters);
        JLabel summary = new JLabel(summaryText);
        summary.putClientProperty("html.disable", true);
        GuiDefaults.applySummaryFont(summary);
        add(summary, "growx");
        var details = new AbstractAction("Connection Details…") {
            @Override public void actionPerformed(ActionEvent event) { showDetails(); }
        };
        add(new javax.swing.JButton(details));
        var menu = new JPopupMenu();
        menu.add(new JMenuItem(details));
        setComponentPopupMenu(menu);
        summary.setInheritsPopupMenu(true);
    }

    private static String authenticationKind(SshConnectionParameters parameters) {
        return parameters.authentication()
                         .getClass()
                         .getSimpleName()
                         .replace("File", "");
    }

    private static String summary(SshConnectionParameters parameters) {
        return parameters.username() + "@" + parameters.host() + ":" + parameters.port();
    }

    /**
     * Shows the show details UI or diagnostic view.
     */
    private void showDetails() {
        log.info("Connection details requested host={} port={} username={}",
                parameters.host(),
                parameters.port(),
                parameters.username());
        ResizableOptionPane.showMessageDialog(
                this,
                /* language=text */ """
                        Host: %s
                        Port: %d
                        Username: %s
                        Authentication: %s""".formatted(
                        parameters.host(),
                        parameters.port(),
                        parameters.username(),
                        authenticationKind(parameters)),
                "Connection Details",
                JOptionPane.INFORMATION_MESSAGE);
    }
}
