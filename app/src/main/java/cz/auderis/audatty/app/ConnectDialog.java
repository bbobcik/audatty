package cz.auderis.audatty.app;

import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.ssh.SshAuthentication;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JRadioButton;
import javax.swing.JTextField;
import javax.swing.ButtonGroup;
import java.awt.Frame;
import java.nio.file.Path;
import java.util.Optional;

public final class ConnectDialog {

    private final JTextField hostField = new JTextField(24);
    private final JTextField portField = new JTextField(6);
    private final JTextField usernameField = new JTextField(20);
    private final JPasswordField passwordField = new JPasswordField(20);
    private final JTextField keyFileField = new JTextField(20);
    private final JRadioButton passwordAuthentication = new JRadioButton("Password", true);
    private final JRadioButton publicKeyAuthentication = new JRadioButton("Public key");

    public Optional<SshConnectionParameters> show(Frame owner, ApplicationSettings settings) {
        hostField.setText(settings.lastHost());
        portField.setText(Integer.toString(settings.lastPort()));
        usernameField.setText(settings.lastUsername());
        JPanel panel = contentPanel(owner);
        int result = JOptionPane.showConfirmDialog(owner, panel, "Connect", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (result != JOptionPane.OK_OPTION) {
            return Optional.empty();
        }
        return Optional.of(toParameters());
    }

    private JPanel contentPanel(Frame owner) {
        ButtonGroup authenticationGroup = new ButtonGroup();
        authenticationGroup.add(passwordAuthentication);
        authenticationGroup.add(publicKeyAuthentication);
        JButton browse = new JButton("Browse");
        browse.addActionListener(event -> chooseKeyFile(owner));

        JPanel panel = new JPanel(new MigLayout("fillx, insets 0", "[][grow]", ""));
        panel.add(new JLabel("Host"));
        panel.add(hostField, "growx, wrap");
        panel.add(new JLabel("Port"));
        panel.add(portField, "growx, wrap");
        panel.add(new JLabel("Username"));
        panel.add(usernameField, "growx, wrap");
        panel.add(passwordAuthentication, "span 2, wrap");
        panel.add(new JLabel("Password"));
        panel.add(passwordField, "growx, wrap");
        panel.add(publicKeyAuthentication, "span 2, wrap");
        panel.add(new JLabel("Private key"));
        panel.add(keyFileField, "split 2, growx");
        panel.add(browse, "wrap");
        return panel;
    }

    private void chooseKeyFile(Frame owner) {
        JFileChooser chooser = new JFileChooser();
        if (chooser.showOpenDialog(owner) == JFileChooser.APPROVE_OPTION) {
            keyFileField.setText(chooser.getSelectedFile().toPath().toString());
            publicKeyAuthentication.setSelected(true);
        }
    }

    private SshConnectionParameters toParameters() {
        SshAuthentication authentication = passwordAuthentication.isSelected()
                ? new SshAuthentication.Password(passwordField.getPassword())
                : new SshAuthentication.PublicKeyFile(Path.of(keyFileField.getText()));
        return new SshConnectionParameters(
                hostField.getText().trim(),
                Integer.parseInt(portField.getText().trim()),
                usernameField.getText().trim(),
                authentication);
    }
}
