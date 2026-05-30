package cz.auderis.audatty.app;

import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.ssh.SshAuthentication;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import cz.auderis.audatty.ssh.SshPrivateKeyValidationResult;
import cz.auderis.audatty.ssh.SshPrivateKeyValidator;
import lombok.extern.slf4j.Slf4j;
import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JTextField;
import javax.swing.ButtonGroup;
import java.awt.Frame;
import java.nio.file.Path;
import java.util.Optional;

/**
 * Provides connect dialog behavior for desktop application code.
 */

@Slf4j
public final class ConnectDialog {

    private final JTextField hostField = new JTextField(24);
    private final JTextField portField = new JTextField(6);
    private final JTextField usernameField = new JTextField(20);
    private final JTextField keyFileField = new JTextField(20);
    private final JRadioButton passwordAuthentication = new JRadioButton("Password", true);
    private final JRadioButton publicKeyAuthentication = new JRadioButton("Public key");
    private final SshPrivateKeyValidator keyValidator = new SshPrivateKeyValidator();

    /**
     * Handles the show operation.
     */
    public Optional<SshConnectionParameters> show(Frame owner, ApplicationSettings settings) {
        log.trace("Showing ad-hoc SSH connection dialog");
        hostField.setText(settings.lastHost());
        final int lastPort = settings.lastPort();
        final String lastPortText = Integer.toString(lastPort);
        portField.setText(lastPortText);
        usernameField.setText(settings.lastUsername());
        keyFileField.setText(settings.lastPrivateKeyFile());
        if (!settings.lastPrivateKeyFile()
                     .isBlank()) {
            publicKeyAuthentication.setSelected(true);
        }
        JPanel panel = contentPanel(owner);
        while (true) {
            int result = JOptionPane.showConfirmDialog(owner, panel, "Connect", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            if (result != JOptionPane.OK_OPTION) {
                log.debug("Ad-hoc SSH connection dialog cancelled");
                return Optional.empty();
            }
            try {
                Optional<SshConnectionParameters> parameters = toParameters(owner);
                parameters.ifPresent(value -> log.info(
                        "Ad-hoc SSH connection accepted host={} port={} username={} authentication={}",
                        value.host(),
                        value.port(),
                        value.username(),
                        value.authentication()
                             .getClass()
                             .getSimpleName()));
                return parameters;
            } catch (IllegalArgumentException exception) {
                log.warn("Ad-hoc SSH connection settings validation failed", exception);
                final String errorMessage = exception.getMessage();
                JOptionPane.showMessageDialog(owner, errorMessage, "Invalid Connection Settings", JOptionPane.ERROR_MESSAGE);
            }
        }
    }

    /**
     * Coordinates the content panel helper behavior for the surrounding workflow.
     */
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
        panel.add(publicKeyAuthentication, "span 2, wrap");
        panel.add(new JLabel("Private key"));
        panel.add(keyFileField, "split 3, growx");
        panel.add(browse);
        panel.add(validate, "wrap");
        return panel;
    }

    /**
     * Converts the current state into the to parameters representation.
     */
    private Optional<SshConnectionParameters> toParameters(Frame owner) {
        String host = hostField.getText()
                               .trim();
        if (host.isBlank()) {
            throw new IllegalArgumentException("Host must be specified");
        }
        String username = usernameField.getText()
                                       .trim();
        if (username.isBlank()) {
            throw new IllegalArgumentException("Username must be specified");
        }
        int port = parsePort();
        SshAuthentication authentication;
        if (passwordAuthentication.isSelected()) {
            Optional<char[]> password = SensitiveTextDialog.promptPassword(owner, "SSH Password", "Password for " + username + "@" + host);
            if (password.isEmpty()) {
                log.debug("Ad-hoc SSH connection cancelled while requesting password host={} port={} username={}", host, port, username);
                return Optional.empty();
            }
            authentication = new SshAuthentication.Password(password.get());
        } else {
            authentication = validatedPublicKeyAuthentication();
        }
        return Optional.of(new SshConnectionParameters(
                host,
                port,
                username,
                authentication));
    }

    /**
     * Lets the user choose the choose key file value.
     */
    private void chooseKeyFile(Frame owner) {
        JFileChooser chooser = new JFileChooser();
        if (chooser.showOpenDialog(owner) == JFileChooser.APPROVE_OPTION) {
            final Path selectedKeyPath = chooser.getSelectedFile()
                                                .toPath();
            final String selectedKeyFile = selectedKeyPath.toString();
            keyFileField.setText(selectedKeyFile);
            publicKeyAuthentication.setSelected(true);
            log.debug("Private key file selected for ad-hoc SSH connection path={}", selectedKeyPath);
            validateKeyFile(owner);
        }
    }

    /**
     * Validates the validate key file input before it is used.
     */
    private void validateKeyFile(Frame owner) {
        if (keyFileField.getText()
                        .isBlank()) {
            log.warn("Private key validation requested without selected file");
            JOptionPane.showMessageDialog(owner, "Private key file is not selected", "Private Key", JOptionPane.WARNING_MESSAGE);
            return;
        }
        final String privateKeyFile = keyFileField.getText()
                                                  .trim();
        final Path privateKeyPath = Path.of(privateKeyFile);
        SshPrivateKeyValidationResult result = keyValidator.validate(privateKeyPath);
        log.info("Private key validation completed valid={} message={}", result.valid(), result.message());
        int type = result.valid() ? JOptionPane.INFORMATION_MESSAGE : JOptionPane.ERROR_MESSAGE;
        JOptionPane.showMessageDialog(owner, result.message(), "Private Key", type);
    }

    /**
     * Parses the parse port value from user or protocol input.
     */
    private int parsePort() {
        try {
            final String portText = portField.getText()
                                             .trim();
            int port = Integer.parseInt(portText);
            if (port <= 0 || port > 65_535) {
                throw new IllegalArgumentException("Port must be between 1 and 65535");
            }
            return port;
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Port must be a number between 1 and 65535", exception);
        }
    }

    /**
     * Validates the validated public key authentication input before it is used.
     */
    private SshAuthentication validatedPublicKeyAuthentication() {
        final String privateKeyFile = keyFileField.getText()
                                                  .trim();
        Path path = Path.of(privateKeyFile);
        SshPrivateKeyValidationResult result = keyValidator.validate(path);
        if (!result.valid()) {
            throw new IllegalArgumentException(result.message());
        }
        return new SshAuthentication.PublicKeyFile(path);
    }
}
