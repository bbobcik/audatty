package cz.auderis.audatty.app.gui.connection;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.gui.dialog.SensitiveTextDialog;

import cz.auderis.audatty.app.gui.dialog.ResizableFileChooser;
import cz.auderis.audatty.app.gui.GuiDefaults;
import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.ssh.SshAuthentication;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import cz.auderis.audatty.ssh.SshPrivateKeyValidationResult;
import cz.auderis.audatty.ssh.SshPrivateKeyValidator;
import cz.auderis.corusco.core.form.TextFieldModel;
import cz.auderis.corusco.swing.behavior.BehaviorScope;
import cz.auderis.corusco.swing.behavior.StandardBehaviors;
import cz.auderis.corusco.swing.command.SwingActionAdapter;
import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.ButtonGroup;
import javax.swing.JRadioButton;
import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.KeyStroke;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import javax.swing.WindowConstants;
import java.awt.Frame;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutionException;

/** Ad hoc connection form with a scoped presentation model and asynchronous key checks. */
public final class ConnectDialog {

    public Optional<SshConnectionParameters> show(Frame owner, ApplicationSettings settings) {
        try (var scope = new BehaviorScope()) {
            var form = new ConnectEditFormModel(new ConnectEdit(settings.lastHost(), settings.lastPort(),
                    settings.lastUsername(), settings.lastPrivateKeyFile()));
            var view = new View(owner, form, !settings.lastPrivateKeyFile().isBlank());
            view.bindInputs(scope);
            try {
                view.dialog.setVisible(true);
                return Optional.ofNullable(view.selection);
            } finally {
                view.close();
            }
        }
    }

    private static final class View {
        private final Frame owner;
        private final JDialog dialog;
        private final ConnectEditFormModel form;
        private final JTextField host = new JTextField(26);
        private final JTextField port = new JTextField(8);
        private final JTextField username = new JTextField(22);
        private final JTextField privateKey = new JTextField(20);
        private final JRadioButton usePassword = new JRadioButton("Password");
        private final JRadioButton useKey = new JRadioButton("Private key");
        private final JRadioButton useChallenge = new JRadioButton("Keyboard-interactive");
        private final JLabel status = new JLabel(" ");
        private final JTextField certificate = new JTextField(20);
        private final JButton connect;
        private final JButton check;
        private final JButton browse = new JButton("Browse…");
        private final JButton browseCertificate = new JButton("Choose Certificate…");
        private final JPanel keyFields = new JPanel(new MigLayout("insets 0, fillx", "[0,grow,fill][][]", ""));
        private SwingWorker<SshPrivateKeyValidationResult, Void> worker;
        private SshConnectionParameters selection;

        View(Frame owner, ConnectEditFormModel form, boolean keySelected) {
            this.owner = owner;
            this.form = form;
            dialog = new JDialog(owner, "Connect", true);
            var methods = new ButtonGroup();
            methods.add(usePassword);
            methods.add(useKey);
            methods.add(useChallenge);
            methods.setSelected((keySelected ? useKey : usePassword).getModel(), true);
            status.putClientProperty("html.disable", true);
            var commands = new ConnectActions(this::connect, () -> checkKey(false), this::close);
            connect = new JButton(new SwingActionAdapter(ConnectActionsActions.connectCommand(commands), key -> "Connect"));
            check = new JButton(new SwingActionAdapter(ConnectActionsActions.validateKeyCommand(commands), key -> "Validate key"));
            var cancel = new JButton(new SwingActionAdapter(ConnectActionsActions.cancelCommand(commands), key -> "Cancel"));
            browse.addActionListener(event -> chooseKeyFile());
            browseCertificate.addActionListener(event -> chooseCertificate());
            usePassword.addActionListener(event -> syncFields());
            useKey.addActionListener(event -> syncFields());
            useChallenge.addActionListener(event -> syncFields());
            dialog.setContentPane(content(cancel));
            HelpSurfaces.attach(dialog, "connection.new");
            dialog.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
            dialog.addWindowListener(new WindowAdapter() {
                @Override public void windowClosing(WindowEvent event) {
                    close();
                }
            });
            var root = dialog.getRootPane();
            root.setDefaultButton(connect);
            root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "cancel-connect");
            root.getActionMap().put("cancel-connect", new AbstractAction() {
                @Override public void actionPerformed(ActionEvent event) { close(); }
            });
            syncFields();
            dialog.setResizable(true);
            dialog.pack();
            dialog.setLocationRelativeTo(owner);
        }

        private void bindInputs(BehaviorScope scope) {
            bindText(scope, host, form.host);
            bindText(scope, port, form.port);
            bindText(scope, username, form.username);
            bindText(scope, privateKey, form.privateKey);
        }

        private static void bindText(BehaviorScope scope, JTextField input, TextFieldModel<?, ?> field) {
            // Connect reports and focuses invalid fields when submitted.
            scope.install(input, List.of(StandardBehaviors.textFieldBinding(field), StandardBehaviors.selectAllOnFocus()));
        }

        private JPanel content(JButton cancel) {
            var panel = new JPanel(cz.auderis.audatty.app.gui.GuiLayouts.compactForm());
            panel.add(heading("Destination"), "span 2, wrap");
            panel.add(label("Host", host, KeyEvent.VK_H));
            panel.add(host, "growx, wmin 0, wrap");
            panel.add(label("Port", port, KeyEvent.VK_P));
            panel.add(port, "wrap");
            panel.add(label("Username", username, KeyEvent.VK_U));
            panel.add(username, "growx, wmin 0, wrap");
            panel.add(heading("Authentication"), "span 2, wrap, gaptop 10");
            panel.add(usePassword, "span 2, split 3");
            panel.add(useKey);
            panel.add(useChallenge, "wrap");
            keyFields.add(label("Private key", privateKey, KeyEvent.VK_K), "span, wrap");
            keyFields.add(privateKey, "growx, wmin 110");
            keyFields.add(browse);
            keyFields.add(check, "wrap");
            var certificateLabel = new JLabel("User certificate (optional)");
            certificateLabel.setLabelFor(certificate);
            keyFields.add(certificateLabel, "span, wrap");
            keyFields.add(certificate, "span 2, growx, wmin 110");
            keyFields.add(browseCertificate, "wrap");
            panel.add(keyFields, "span 2, growx, wrap");
            panel.add(status, "span 2, growx, wrap");
            panel.add(connect, "span 2, split 2, right");
            panel.add(cancel);
            return panel;
        }

        private static JLabel heading(String text) {
            var label = new JLabel(text);
            GuiDefaults.applySummaryFont(label);
            return label;
        }

        private static JLabel label(String name, JTextField field, int mnemonic) {
            var label = new JLabel(name);
            label.setLabelFor(field);
            label.setDisplayedMnemonic(mnemonic);
            return label;
        }

        private void syncFields() {
            boolean idle = worker == null;
            boolean key = idle && useKey.isSelected();
            boolean revealKey = useKey.isSelected() && !keyFields.isVisible();
            keyFields.setVisible(useKey.isSelected());
            host.setEnabled(idle);
            port.setEnabled(idle);
            username.setEnabled(idle);
            usePassword.setEnabled(idle);
            useKey.setEnabled(idle);
            useChallenge.setEnabled(idle);
            privateKey.setEnabled(key);
            browse.setEnabled(key);
            check.setEnabled(key);
            certificate.setEnabled(key);
            browseCertificate.setEnabled(key);
            connect.setEnabled(idle);
            if (dialog.isShowing() && revealKey) {
                var preferred = dialog.getPreferredSize();
                dialog.setSize(Math.max(dialog.getWidth(), preferred.width), Math.max(dialog.getHeight(), preferred.height));
                dialog.validate();
            }
        }

        private void chooseKeyFile() {
            var chooser = new ResizableFileChooser();
            if (chooser.showOpenDialog(dialog) == JFileChooser.APPROVE_OPTION) {
                privateKey.setText(chooser.getSelectedFile().toString());
                checkKey(false);
            }
        }

        private void chooseCertificate() {
            var chooser = new ResizableFileChooser();
            if (chooser.showOpenDialog(dialog) == JFileChooser.APPROVE_OPTION) {
                certificate.setText(chooser.getSelectedFile().toString());
            }
        }

        private void connect() {
            if (host.getText().isBlank() || username.getText().isBlank()) {
                status.setText("Enter a host and username.");
                (host.getText().isBlank() ? host : username).requestFocusInWindow();
                return;
            }
            int requestedPort;
            try {
                requestedPort = Integer.parseInt(port.getText().strip());
                if (requestedPort < 1 || requestedPort > 65_535) {
                    throw new NumberFormatException();
                }
            } catch (NumberFormatException exception) {
                status.setText("Enter a port between 1 and 65535.");
                port.requestFocusInWindow();
                return;
            }
            if (useKey.isSelected()) {
                checkKey(true);
                return;
            }
            if (useChallenge.isSelected()) {
                accept(new SshAuthentication.KeyboardInteractive(SwingSshAuthPrompt.challenge(owner)), requestedPort);
                return;
            }
            String destination = form.username.value().strip() + "@" + form.host.value().strip();
            SensitiveTextDialog.promptPassword(dialog, "SSH Password", "Password for " + destination).ifPresent(password -> {
                try {
                    accept(new SshAuthentication.Password(password), requestedPort);
                } finally {
                    Arrays.fill(password, '\0');
                }
            });
        }

        private void checkKey(boolean acceptOnSuccess) {
            if (worker != null) {
                return;
            }
            Path path;
            Path certificatePath;
            try {
                if (form.privateKey.value().isBlank()) {
                    status.setText("Choose a private key file.");
                    return;
                }
                path = Path.of(form.privateKey.value().strip());
            } catch (InvalidPathException exception) {
                status.setText("Enter a valid private key path.");
                return;
            }
            try {
                certificatePath = certificate.getText().isBlank() ? null : Path.of(certificate.getText().strip());
            } catch (InvalidPathException exception) {
                status.setText("Enter a valid user certificate path.");
                return;
            }
            status.setText("Checking private key…");
            worker = new SwingWorker<>() {
                @Override protected SshPrivateKeyValidationResult doInBackground() {
                    return new SshPrivateKeyValidator().validate(path);
                }

                @Override protected void done() {
                    if (isCancelled() || !dialog.isShowing()) {
                        return;
                    }
                    worker = null;
                    syncFields();
                    try {
                        SshPrivateKeyValidationResult result = get();
                        status.setText(result.valid() ? "Private key is ready." : result.message());
                        if ((result.valid() || result.needsPassphrase()) && acceptOnSuccess) {
                            var prompt = result.needsPassphrase() ? SwingSshAuthPrompt.passphrase(owner) : null;
                            var auth = new SshAuthentication.PublicKeyFile(path, prompt, certificatePath);
                            accept(auth, Integer.parseInt(port.getText().strip()));
                        }
                    } catch (InterruptedException exception) {
                        Thread.currentThread().interrupt();
                        status.setText("Key check interrupted.");
                    } catch (ExecutionException exception) {
                        status.setText("Could not check the private key.");
                    }
                }
            };
            syncFields();
            worker.execute();
        }

        private void accept(SshAuthentication authentication, int requestedPort) {
            selection = new SshConnectionParameters(form.host.value().strip(), requestedPort, form.username.value().strip(), authentication);
            close();
        }

        private void close() {
            if (worker != null) worker.cancel(true);
            dialog.dispose();
        }

    }
}
