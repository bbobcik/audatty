package cz.auderis.audatty.app.gui.connection;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.gui.dialog.ResizableFileChooser;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.app.gui.GuiLayouts;
import cz.auderis.audatty.ssh.SshAuthentication;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import cz.auderis.audatty.ssh.SshReviewedRoute;

import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import java.awt.Window;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.BooleanSupplier;

public final class ReviewedSshRouteDialog {

    private final JPanel editor = new JPanel(GuiLayouts.settingsForm());
    private final JTextField name = new JTextField(28);
    private final JTextField destinationPin = new JTextField(28);
    private final List<HopEditor> bastions = new ArrayList<>();
    private final JPanel hops = new JPanel(GuiLayouts.settingsForm());
    private final JButton add = new JButton("Add Bastion");

    private ReviewedSshRouteDialog(SshConnectionParameters destination) {
        editor.add(new JLabel("Destination"), "");
        var endpoint = new JTextField(endpoint(destination));
        endpoint.setEditable(false);
        editor.add(endpoint, "growx, wrap");
        editor.add(new JLabel("Route name"), "");
        editor.add(name, "growx, wrap");
        editor.add(new JLabel("Destination host fingerprint"), "");
        editor.add(destinationPin, "growx, wrap");
        editor.add(hops, "span, growx, wrap");
        editor.add(add, "span, left");
        add.addActionListener(event -> addHop());
        addHop();
    }

    /** A route that was reviewed before, so that the operator need not type it again. It holds no secret. */
    public record Prefill(String name, List<Row> bastions, String destinationPin) {
        /** @param privateKeyFile the key file chosen before, or an empty string */
        public record Row(String host, int port, String account, String fingerprint, String privateKeyFile) {}
    }

    public static Optional<SshConnectionParameters> show(Window owner, SshConnectionParameters destination, BooleanSupplier currentProfile) {
        return show(owner, destination, currentProfile, null);
    }

    public static Optional<SshConnectionParameters> show(Window owner, SshConnectionParameters destination,
                                                         BooleanSupplier currentProfile, Prefill prefill) {
        var dialog = new ReviewedSshRouteDialog(destination);
        if (prefill != null) dialog.fill(prefill);
        var editor = new JScrollPane(dialog.editor);
        editor.setPreferredSize(new java.awt.Dimension(560, 365));
        while (currentProfile.getAsBoolean()) {
            if (ResizableOptionPane.showOptionDialog(owner, HelpSurfaces.withHelp(editor, "ssh.route"), "SSH route", JOptionPane.DEFAULT_OPTION,
                    JOptionPane.PLAIN_MESSAGE, null, new String[]{"Review Path", "Cancel"}, "Cancel") != 0) {
                return Optional.empty();
            }
            try {
                var route = dialog.build(owner, destination, currentProfile);
                var path = new JTextArea(8, 46);
                path.setEditable(false);
                path.setLineWrap(true);
                path.setWrapStyleWord(true);
                path.setText(format(route));
                path.setCaretPosition(0);
                if (ResizableOptionPane.showOptionDialog(owner, HelpSurfaces.withHelp(new JScrollPane(path), "ssh.route"), "Review SSH route", JOptionPane.DEFAULT_OPTION,
                        JOptionPane.PLAIN_MESSAGE, null, new String[]{"Open Route", "Back"}, "Back") == 0) {
                    return currentProfile.getAsBoolean() ? Optional.of(destination.withReviewedRoute(route)) : Optional.empty();
                }
            } catch (IllegalArgumentException invalid) {
                ResizableOptionPane.showMessageDialog(owner, invalid.getMessage(), "SSH route", JOptionPane.WARNING_MESSAGE);
            }
        }
        return Optional.empty();
    }

    private void fill(Prefill prefill) {
        name.setText(prefill.name());
        destinationPin.setText(prefill.destinationPin());
        bastions.clear();
        for (var row : prefill.bastions()) {
            addHop();
            var hop = bastions.getLast();
            hop.host.setText(row.host());
            hop.port.setText(Integer.toString(row.port()));
            hop.account.setText(row.account());
            hop.fingerprint.setText(row.fingerprint());
            hop.key.setText(row.privateKeyFile());
        }
        redrawHops();
    }

    static String format(SshReviewedRoute route) {
        var path = new StringBuilder(route.name()).append('\n').append('\n');
        path.append("All endpoints must match their saved SSH host pins.\n\n");
        for (int index = 0; index < route.bastions().size(); index++) {
            path.append("Bastion ").append(index + 1).append('\n').append(route.bastions().get(index)).append("\n\n");
        }
        return path.append("Destination\n").append(route.destination()).toString();
    }

    private SshReviewedRoute build(Window owner, SshConnectionParameters destination, BooleanSupplier currentProfile) {
        var target = new SshReviewedRoute.Hop(destination.host(), destination.port(), destination.username(),
                destinationPin.getText().strip(), destination.authentication());
        return new SshReviewedRoute(name.getText().strip(), bastions.stream().map(hop -> hop.read(owner, currentProfile)).toList(), target, () -> true);
    }

    private void addHop() {
        var hop = new HopEditor();
        bastions.add(hop);
        hop.remove.addActionListener(event -> {
            bastions.remove(hop);
            redrawHops();
        });
        redrawHops();
    }

    private void redrawHops() {
        hops.removeAll();
        for (int index = 0; index < bastions.size(); index++) {
            var hop = bastions.get(index);
            hop.title.setText("Bastion " + (index + 1));
            hops.add(hop.panel, "span, growx, wrap");
        }
        add.setEnabled(bastions.size() < 4);
        hops.revalidate();
        hops.repaint();
    }

    private static String endpoint(SshConnectionParameters destination) {
        String host = destination.host().contains(":") ? "[" + destination.host() + "]" : destination.host();
        return destination.username() + "@" + host + ":" + destination.port();
    }

    private static final class HopEditor {
        private final JPanel panel = new JPanel(GuiLayouts.settingsForm());
        private final JLabel title = new JLabel();
        private final JTextField host = new JTextField(24);
        private final JTextField port = new JTextField("22", 6);
        private final JTextField account = new JTextField(24);
        private final JTextField fingerprint = new JTextField(28);
        private final JTextField key = new JTextField(24);
        private final JButton remove = new JButton("Remove");

        HopEditor() {
            var browse = new JButton("Choose Key…");
            browse.addActionListener(event -> {
                var chooser = new ResizableFileChooser();
                if (chooser.showOpenDialog(panel) == JFileChooser.APPROVE_OPTION) {
                    key.setText(chooser.getSelectedFile().toString());
                }
            });
            panel.add(title, "span, split 2");
            panel.add(remove, "right, wrap");
            field("Host", host);
            field("Port", port);
            field("Account", account);
            field("Host fingerprint", fingerprint);
            key.setEditable(false);
            panel.add(new JLabel("Private key file"), "");
            panel.add(key, "growx, split 2");
            panel.add(browse, "wrap");
        }

        private void field(String label, JTextField field) {
            var text = new JLabel(label);
            text.setLabelFor(field);
            panel.add(text);
            panel.add(field, "growx, wrap");
        }

        SshReviewedRoute.Hop read(Window owner, BooleanSupplier currentProfile) {
            int sshPort;
            try {
                sshPort = Integer.parseInt(port.getText().strip());
            } catch (NumberFormatException invalid) {
                throw new IllegalArgumentException("Enter an SSH port from 1 to 65535.");
            }
            if (key.getText().isBlank()) {
                throw new IllegalArgumentException("Choose a private key for each bastion.");
            }
            return new SshReviewedRoute.Hop(host.getText().strip(), sshPort, account.getText().strip(),
                    fingerprint.getText().strip(), new SshAuthentication.PublicKeyFile(Path.of(key.getText()),
                    SwingSshAuthPrompt.passphrase(owner, currentProfile)));
        }
    }
}
