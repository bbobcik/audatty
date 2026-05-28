package cz.auderis.audatty.app;

import com.google.inject.Inject;
import cz.auderis.audatty.terminal.swing.TerminalPanel;
import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.settings.ApplicationSettingsStore;
import lombok.RequiredArgsConstructor;
import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.WindowConstants;
import java.awt.Dimension;
import java.io.IOException;

@RequiredArgsConstructor(onConstructor_ = @Inject)
public final class MainWindowFactory {

    private final TerminalPanel terminalPanel;
    private final TerminalSessionCoordinator sessionCoordinator;
    private final ApplicationSettingsStore settingsStore;

    public JFrame create() {
        JFrame frame = new JFrame("Audatty");
        frame.setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
        frame.setContentPane(contentPane(frame));
        frame.setMinimumSize(new Dimension(720, 480));
        frame.setLocationByPlatform(true);
        frame.pack();
        return frame;
    }

    private JPanel contentPane(JFrame frame) {
        JLabel statusLabel = new JLabel("DISCONNECTED");
        sessionCoordinator.setStatusConsumer(statusLabel::setText);
        JPanel panel = new JPanel(new MigLayout("fill, insets 16", "[grow]", "[][grow]"));
        panel.add(toolbar(frame, statusLabel), "growx, wrap");
        panel.add(terminalPanel, "grow, push");
        return panel;
    }

    private JPanel toolbar(JFrame frame, JLabel statusLabel) {
        JButton connect = new JButton("Connect");
        connect.addActionListener(event -> showConnectDialog(frame));
        JButton disconnect = new JButton("Disconnect");
        disconnect.addActionListener(event -> sessionCoordinator.disconnect());
        JPanel toolbar = new JPanel(new MigLayout("insets 0", "[][][grow]", ""));
        toolbar.add(connect);
        toolbar.add(disconnect);
        toolbar.add(statusLabel, "align right");
        return toolbar;
    }

    private void showConnectDialog(JFrame frame) {
        try {
            ApplicationSettings settings = settingsStore.load();
            new ConnectDialog().show(frame, settings).ifPresent(parameters -> {
                try {
                    settingsStore.save(new ApplicationSettings(
                            settings.applicationName(),
                            parameters.host(),
                            parameters.port(),
                            parameters.username(),
                            privateKeyFile(parameters),
                            settings.scrollbackSize()));
                } catch (IOException ignored) {
                }
                sessionCoordinator.connect(parameters);
            });
        } catch (IOException exception) {
            javax.swing.JOptionPane.showMessageDialog(frame, exception.getMessage(), "Settings Error", javax.swing.JOptionPane.ERROR_MESSAGE);
        }
    }

    private String privateKeyFile(cz.auderis.audatty.ssh.SshConnectionParameters parameters) {
        return switch (parameters.authentication()) {
            case cz.auderis.audatty.ssh.SshAuthentication.Password ignored -> "";
            case cz.auderis.audatty.ssh.SshAuthentication.PublicKeyFile publicKey -> publicKey.privateKeyFile().toString();
        };
    }
}
