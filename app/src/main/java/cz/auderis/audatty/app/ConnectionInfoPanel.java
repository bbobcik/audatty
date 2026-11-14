package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.app.gui.GuiDefaults;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import lombok.extern.slf4j.Slf4j;
import net.miginfocom.swing.MigLayout;

import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPopupMenu;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

/**
 * Provides connection info panel behavior for desktop application code.
 */

@Slf4j
final class ConnectionInfoPanel extends JComponent {

    private static final long serialVersionUID = 1L;

    private final transient SshConnectionParameters parameters;

    ConnectionInfoPanel(SshConnectionParameters parameters) {
        this.parameters = parameters;
        log.debug("Connection info panel created host={} port={} username={} authentication={}",
                parameters.host(),
                parameters.port(),
                parameters.username(),
                authenticationKind(parameters));
        setLayout(new MigLayout("insets 8, fillx", "[grow][]", "[]"));
        final String summaryText = summary(parameters);
        JLabel summary = new JLabel(summaryText);
        GuiDefaults.applySummaryFont(summary);
        add(summary, "growx");
        var details = new javax.swing.JButton("Connection Details…");
        details.addActionListener(event -> showDetails());
        add(details);
        installDetailsGestures();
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
     * Coordinates the install details gestures helper behavior for the surrounding workflow.
     */
    private void installDetailsGestures() {
        JPopupMenu menu = new JPopupMenu();
        JMenuItem details = new JMenuItem("Connection Details");
        details.addActionListener(event -> showDetails());
        menu.add(details);
        addMouseListener(new MouseAdapter() {

            /**
             * {@inheritDoc}
             */
            @Override
            public void mouseClicked(MouseEvent event) {
                if (event.getClickCount() == 2) {
                    showDetails();
                }
            }

            /**
             * {@inheritDoc}
             */
            @Override
            public void mousePressed(MouseEvent event) {
                maybeShowPopup(event);
            }

            private void maybeShowPopup(MouseEvent event) {
                if (event.isPopupTrigger()) {
                    menu.show(ConnectionInfoPanel.this, event.getX(), event.getY());
                }
            }

            @Override
            public void mouseReleased(MouseEvent event) {
                maybeShowPopup(event);
            }
        });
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
