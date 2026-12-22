package cz.auderis.audatty.app.gui.forwarding;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;

import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import cz.auderis.audatty.ssh.SshPortForwardingKind;
import lombok.extern.slf4j.Slf4j;
import cz.auderis.audatty.ssh.SshPortForwardingRule;
import net.miginfocom.swing.MigLayout;

import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.Timer;
import java.awt.BorderLayout;
import java.awt.Desktop;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.net.URI;
import java.util.List;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;

/** Starts reviewed forwarding rules independently of terminal sessions. */
@Slf4j
public final class NamedForwardingDialog {
    private NamedForwardingDialog() {}

    /** What tells a saved profile apart from others that carry the same name. */
    public record ProfileIdentity(String key, String name, String group, String destination) {}

    /** The profile name, qualified by group or address only when another profile shares it. */
    public static String profileLabel(ProfileIdentity profile, List<ProfileIdentity> saved) {
        var namesakes = saved.stream()
                .filter(other -> other.name().equals(profile.name()) && !other.key().equals(profile.key())).toList();
        if (namesakes.isEmpty()) {
            return profile.name();
        }
        List<Function<ProfileIdentity, String>> qualifiers = List.of(ProfileIdentity::group, ProfileIdentity::destination,
                value -> value.group() + ", " + value.destination());
        for (var qualifier : qualifiers) {
            String own = qualifier.apply(profile);
            if (!own.isBlank() && namesakes.stream().noneMatch(other -> qualifier.apply(other).equals(own))) {
                return profile.name() + " [" + own + "]";
            }
        }
        // Nothing visible differs, so number the namesakes in saved order.
        var keys = saved.stream().filter(other -> other.name().equals(profile.name()))
                .map(ProfileIdentity::key).distinct().toList();
        return profile.name() + " [" + profile.destination() + " #" + (keys.indexOf(profile.key()) + 1) + "]";
    }

    public static void show(JFrame owner, NamedForwarding manager, String profile, String profileName, String destination,
                     List<SshPortForwardingRule> candidates, Supplier<Optional<SshConnectionParameters>> resolve,
                     BooleanSupplier current) {
        var dialog = new JDialog(owner, "Named Tunnels", false);
        var keys = candidates.stream().filter(SshPortForwardingRule::enabled)
                .map(rule -> new NamedForwarding.Key(profile, rule)).toArray(NamedForwarding.Key[]::new);
        var rules = new JComboBox<>(keys);
        rules.setRenderer((view, key, index, selected, focus) -> {
            var label = new JLabel(key == null ? " " : key.label(profileName));
            label.putClientProperty("html.disable", true);
            label.setOpaque(selected);
            if (selected) {
                label.setBackground(view.getSelectionBackground());
                label.setForeground(view.getSelectionForeground());
            }
            return label;
        });
        var start = new JButton("Review and Start");
        var stop = new JButton("Stop Selected");
        var browse = new JButton("Open Web Endpoint…");
        browse.setEnabled(false);
        var status = new JLabel(keys.length == 0 ? "Select a saved profile with enabled forwarding rules." : destination);
        status.putClientProperty("html.disable", true);
        var listModel = new DefaultListModel<NamedForwarding.Status>();
        var list = new JList<>(listModel);
        list.setCellRenderer((view, item, index, selected, focus) -> {
            var label = new JLabel(item.label() + " — " + item.state() + (item.reason().isBlank() ? "" : " — " + item.reason()));
            label.putClientProperty("html.disable", true);
            label.setOpaque(selected);
            if (selected) {
                label.setBackground(view.getSelectionBackground());
                label.setForeground(view.getSelectionForeground());
            }
            return label;
        });
        rules.getAccessibleContext().setAccessibleName("Forwarding rule");
        list.getAccessibleContext().setAccessibleName("Running tunnels");
        start.setEnabled(keys.length > 0);
        stop.setEnabled(false);
        start.addActionListener(event -> {
            var key = (NamedForwarding.Key) rules.getSelectedItem();
            if (key == null || !current.getAsBoolean()) {
                return;
            }
            var rule = key.rule();
            var target = rule.targetHost().isBlank() ? "SOCKS endpoint" : rule.targetHost() + ":" + rule.targetPort();
            Object[] choices = { "Start", "Cancel" };
            if (ResizableOptionPane.showOptionDialog(dialog, destination + "\n" + key.label(profileName) + "\nTarget " + target,
                    "Review Tunnel", JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, choices, choices[1]) == 0) {
                resolve.get().ifPresent(parameters -> {
                    boolean started = manager.start(key, profileName, parameters, current);
                    status.setText(started ? "Connecting…" : "Tunnel already active or target changed.");
                });
            }
        });
        stop.addActionListener(event -> {
            var selected = list.getSelectedValue();
            if (selected != null && ResizableOptionPane.confirm(dialog,
                    "Stop this tunnel?\nConnections through it are closed.\n" + selected.label(),
                    "Stop Tunnel", "Stop Tunnel", JOptionPane.WARNING_MESSAGE)) {
                manager.stop(selected.key());
            }
        });
        list.addListSelectionListener(event -> {
            stop.setEnabled(list.getSelectedValue() != null);
            browse.setEnabled(webEndpoint(list.getSelectedValue(), true).isPresent());
        });
        browse.addActionListener(event -> {
            var selected = list.getSelectedValue();
            if (webEndpoint(selected, true).isEmpty()) {
                return;
            }
            Object[] choices = { "Open HTTPS", "Open HTTP", "Cancel" };
            var endpoint = new JLabel(selected.label());
            endpoint.putClientProperty("html.disable", true);
            int choice = ResizableOptionPane.showOptionDialog(dialog, new Object[]{endpoint, "Open this local web endpoint in the browser?"},
                    "Review Web Endpoint", JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, choices, choices[2]);
            if ((choice == 0 || choice == 1) && manager.isReady(selected)) {
                webEndpoint(selected, choice == 0).ifPresent(uri -> {
                    try {
                        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                            Desktop.getDesktop().browse(uri);
                        } else {
                            status.setText(OperationDiagnostics.report(log, "Open named tunnel in browser", "DESKTOP_UNAVAILABLE",
                                    "This desktop cannot open the browser automatically. Open " + uri + " in your browser while the tunnel stays ready."));
                        }
                    } catch (java.io.IOException | SecurityException failure) {
                        status.setText(OperationDiagnostics.report(log, "Open named tunnel in browser", "BROWSER_LAUNCH_FAILED",
                                "The browser did not open. Open " + uri + " manually while the tunnel stays ready."));
                    }
                });
            }
        });
        var timer = new Timer(500, event -> {
            var snapshot = manager.status();
            if (!snapshot.equals(java.util.Collections.list(listModel.elements()))) {
                var selected = list.getSelectedValue();
                listModel.clear();
                listModel.addAll(snapshot);
                if (selected != null) {
                    snapshot.stream().filter(item -> item.key().equals(selected.key())).findFirst()
                            .ifPresent(item -> list.setSelectedValue(item, true));
                }
            }
        });
        var controls = new JPanel(new MigLayout("insets 8, fillx", "[][grow][]"));
        var ruleLabel = new JLabel("Rule");
        ruleLabel.setLabelFor(rules);
        var listLabel = new JLabel("Tunnels");
        listLabel.setLabelFor(list);
        controls.add(ruleLabel);
        controls.add(rules, "growx, wmin 0");
        controls.add(start, "wrap");
        controls.add(status, "span 3, wmin 0, wrap");
        controls.add(listLabel);
        // Commands that act on a running tunnel sit under the list that selects it.
        var close = new JButton("Close");
        close.addActionListener(event -> dialog.dispose());
        var actions = new JPanel(new MigLayout("insets 8, fillx", "[][][grow][]"));
        actions.add(stop);
        actions.add(browse);
        actions.add(close, "skip 1, right");
        dialog.add(controls, BorderLayout.NORTH);
        dialog.add(new JScrollPane(list), BorderLayout.CENTER);
        dialog.add(actions, BorderLayout.SOUTH);
        dialog.getRootPane().registerKeyboardAction(event -> dialog.dispose(),
                javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0),
                javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.addWindowListener(new WindowAdapter() {
            @Override public void windowOpened(WindowEvent event) { timer.start(); }
            @Override public void windowClosed(WindowEvent event) { timer.stop(); }
        });
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        dialog.getContentPane().setPreferredSize(new java.awt.Dimension(750, 300));
        HelpSurfaces.attach(dialog, "tunnels.named");
        dialog.pack();
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
    }

    static Optional<URI> webEndpoint(NamedForwarding.Status status, boolean https) {
        if (status == null || status.state() != NamedForwarding.State.READY) {
            return Optional.empty();
        }
        var rule = status.key().rule();
        if (rule.kind() != SshPortForwardingKind.LOCAL) {
            return Optional.empty();
        }
        String host = switch (rule.bindHost()) {
            case "127.0.0.1" -> "127.0.0.1";
            case "::1" -> "[::1]";
            default -> null;
        };
        return host == null ? Optional.empty()
                : Optional.of(URI.create((https ? "https://" : "http://") + host + ":" + rule.bindPort() + "/"));
    }
}
