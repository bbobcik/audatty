package cz.auderis.audatty.app;

import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.ssh.SshAuthentication;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import cz.auderis.audatty.ssh.SshPrivateKeyValidationResult;
import cz.auderis.audatty.ssh.SshPrivateKeyValidator;
import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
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
    private final SshPrivateKeyValidator keyValidator = new SshPrivateKeyValidator();

    public Optional<SshConnectionParameters> show(Frame owner, ApplicationSettings settings) {
        hostField.setText(settings.lastHost());
        portField.setText(Integer.toString(settings.lastPort()));
        usernameField.setText(settings.lastUsername());
        keyFileField.setText(settings.lastPrivateKeyFile());
        if (!settings.lastPrivateKeyFile().isBlank()) {
            publicKeyAuthentication.setSelected(true);
        }
        JPanel panel = contentPanel(owner);
        int result = JOptionPane.showConfirmDialog(owner, panel, "Connect", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (result != JOptionPane.OK_OPTION) {
            return Optional.empty();
        }
        try {
            return Optional.of(toParameters());
        } catch (IllegalArgumentException exception) {
            JOptionPane.showMessageDialog(owner, exception.getMessage(), "Invalid Connection Settings", JOptionPane.ERROR_MESSAGE);
            return Optional.empty();
        }
    }

    private JPanel contentPanel(Frame owner) {
        ButtonGroup authenticationGroup = new ButtonGroup();
        authenticationGroup.add(passwordAuthentication);
        authenticationGroup.add(publicKeyAuthentication);
        JButton browse = new JButton("Browse");
        browse.addActionListener(event -> chooseKeyFile(owner));
        JButton validate = new JButton("Validate Key");
        validate.addActionListener(event -> validateKeyFile(owner));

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
        panel.add(keyFileField, "split 3, growx");
        panel.add(browse);
        panel.add(validate, "wrap");
        return panel;
    }

    private void chooseKeyFile(Frame owner) {
        JFileChooser chooser = new JFileChooser();
        if (chooser.showOpenDialog(owner) == JFileChooser.APPROVE_OPTION) {
            keyFileField.setText(chooser.getSelectedFile().toPath().toString());
            publicKeyAuthentication.setSelected(true);
            validateKeyFile(owner);
        }
    }

    private SshConnectionParameters toParameters() {
        SshAuthentication authentication = passwordAuthentication.isSelected()
                ? new SshAuthentication.Password(passwordField.getPassword())
                : validatedPublicKeyAuthentication();
        return new SshConnectionParameters(
                hostField.getText().trim(),
                Integer.parseInt(portField.getText().trim()),
                usernameField.getText().trim(),
                authentication);
    }

    private SshAuthentication validatedPublicKeyAuthentication() {
        Path path = Path.of(keyFileField.getText().trim());
        SshPrivateKeyValidationResult result = keyValidator.validate(path);
        if (!result.valid()) {
            throw new IllegalArgumentException(result.message());
        }
        return new SshAuthentication.PublicKeyFile(path);
    }

    private void validateKeyFile(Frame owner) {
        if (keyFileField.getText().isBlank()) {
            JOptionPane.showMessageDialog(owner, "Private key file is not selected", "Private Key", JOptionPane.WARNING_MESSAGE);
            return;
        }
        SshPrivateKeyValidationResult result = keyValidator.validate(Path.of(keyFileField.getText().trim()));
        int type = result.valid() ? JOptionPane.INFORMATION_MESSAGE : JOptionPane.ERROR_MESSAGE;
        JOptionPane.showMessageDialog(owner, result.message(), "Private Key", type);
    }
}
