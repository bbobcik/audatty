package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.gui.GuiLayouts;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.settings.PortForwardingKind;
import cz.auderis.audatty.settings.PortForwardingRule;
import cz.auderis.audatty.settings.PortForwardingRule.StartupFailurePolicy;
import lombok.extern.slf4j.Slf4j;

import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import java.awt.Component;
import java.awt.event.ItemEvent;
import java.util.Optional;

/** Edits one saved forwarding rule without starting it. */
@Slf4j
final class ForwardingRuleDialog {
    private static final String LOOPBACK = "127.0.0.1";

    private final JPanel form = new JPanel(GuiLayouts.settingsForm());
    private final JTextField name = new JTextField(24);
    private final JComboBox<PortForwardingKind> type = new JComboBox<>(PortForwardingKind.values());
    private final JCheckBox enabled = new JCheckBox("Start with new SSH sessions");
    private final JTextField listenHost = new JTextField(24);
    private final JTextField listenPort = new JTextField(8);
    private final JTextField destinationHost = new JTextField(24);
    private final JTextField destinationPort = new JTextField(8);
    private final JComboBox<StartupFailurePolicy> failurePolicy = new JComboBox<>(StartupFailurePolicy.values());
    private final JTextArea help = new JTextArea(3, 42);
    private final JLabel feedback = new JLabel(" ");
    private final PortForwardingRule initial;
    private PortForwardingKind previousType;
    private PortForwardingRule result;

    private ForwardingRuleDialog(PortForwardingRule initial) {
        this.initial = initial;
        previousType = initial == null ? PortForwardingKind.LOCAL : initial.kind();
        name.setText(initial == null ? "Forwarding rule" : initial.name());
        type.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                          boolean selected, boolean focused) {
                return super.getListCellRendererComponent(list, typeLabel((PortForwardingKind) value), index,
                        selected, focused);
            }
        });
        type.setSelectedItem(previousType);
        enabled.setSelected(initial == null || initial.enabled());
        listenHost.setText(initial == null ? LOOPBACK : initial.bindHost());
        listenHost.setToolTipText("Use 127.0.0.1 to request a listener on loopback.");
        listenPort.setText(initial == null ? defaultListenPort(previousType) : Integer.toString(initial.bindPort()));
        boolean hasDestination = initial != null && initial.kind() != PortForwardingKind.DYNAMIC;
        destinationHost.setText(hasDestination ? initial.targetHost() : LOOPBACK);
        destinationPort.setText(hasDestination ? Integer.toString(initial.targetPort()) : "80");
        failurePolicy.setSelectedItem(initial == null ? StartupFailurePolicy.CONTINUE_WITH_WARNING : initial.startupFailurePolicy());
        failurePolicy.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                          boolean selected, boolean focused) {
                String label = switch ((StartupFailurePolicy) value) {
                    case CONTINUE_WITH_WARNING -> "Continue with warning";
                    case CONTINUE_SILENTLY -> "Continue silently";
                    case REUSE_EXISTING -> "Reuse existing tunnel";
                    case ABORT_CONNECTION -> "Abort SSH connection";
                    case null -> "";
                };
                return super.getListCellRendererComponent(list, label, index, selected, focused);
            }
        });

        addField("Name", name);
        addField("Type", type);
        addField("Enabled", enabled);
        addField("Listen host", listenHost);
        addField("Listen port", listenPort);
        var hostLabel = addField("Destination host", destinationHost);
        var portLabel = addField("Destination port", destinationPort);
        addField("If rule cannot start", failurePolicy);
        updatePolicyHelp();
        failurePolicy.addActionListener(event -> updatePolicyHelp());
        help.setEditable(false);
        help.setOpaque(false);
        help.setLineWrap(true);
        help.setWrapStyleWord(true);
        form.add(help, "span, growx, wmin 0, wrap");
        form.add(feedback, "span, growx, wrap");
        updateType(previousType, hostLabel, portLabel);
        type.addItemListener(event -> {
            if (event.getStateChange() == ItemEvent.SELECTED) {
                updateType((PortForwardingKind) event.getItem(), hostLabel, portLabel);
            }
        });
    }

    static Optional<PortForwardingRule> edit(Component owner, PortForwardingRule initial) {
        return new ForwardingRuleDialog(initial).show(owner);
    }

    private Optional<PortForwardingRule> show(Component owner) {
        var apply = new JButton(initial == null ? "Add Rule" : "Apply Changes");
        var pane = new JOptionPane(HelpSurfaces.withHelp(form, "tunnels.rule"), JOptionPane.PLAIN_MESSAGE, JOptionPane.DEFAULT_OPTION,
                null, new Object[]{apply, "Cancel"});
        String title = initial == null ? "Add Forwarding Rule" : "Edit Forwarding Rule";
        var dialog = ResizableOptionPane.createDialog(pane, owner, title);
        dialog.getRootPane().setDefaultButton(apply);
        apply.addActionListener(event -> {
            try {
                result = readRule();
                dialog.dispose();
            } catch (IllegalArgumentException invalid) {
                feedback.setText(invalid.getMessage());
                log.warn("Edit forwarding rule failed reason=INVALID_FORWARDING_RULE. {}", invalid.getMessage());
            }
        });
        name.selectAll();
        try {
            dialog.setVisible(true);
            return Optional.ofNullable(result);
        } finally {
            dialog.dispose();
        }
    }

    private JLabel addField(String text, JComponent field) {
        var label = new JLabel(text);
        label.setLabelFor(field);
        form.add(label);
        form.add(field, "wrap");
        return label;
    }

    private void updateType(PortForwardingKind kind, JLabel hostLabel, JLabel portLabel) {
        if (initial == null && listenPort.getText().equals(defaultListenPort(previousType))) {
            listenPort.setText(defaultListenPort(kind));
        }
        previousType = kind;
        boolean fixedDestination = kind != PortForwardingKind.DYNAMIC;
        hostLabel.setVisible(fixedDestination);
        destinationHost.setVisible(fixedDestination);
        portLabel.setVisible(fixedDestination);
        destinationPort.setVisible(fixedDestination);
        help.setText(switch (kind) {
            case LOCAL -> "Your computer listens on the address above. The SSH server connects to the destination. "
                    + "Use the listen address in your local app.";
            case REMOTE -> "The SSH server listens on the address above. Audatty connects to the destination from your "
                    + "computer. The SSH server controls access to its listener.";
            case DYNAMIC -> "Your computer listens for SOCKS connections. Set your app's SOCKS proxy to the listen "
                    + "address. The app chooses each destination, and the SSH server connects to it.";
        });
    }

    private PortForwardingRule readRule() {
        var kind = (PortForwardingKind) type.getSelectedItem();
        boolean fixedDestination = kind != PortForwardingKind.DYNAMIC;
        return new PortForwardingRule(initial == null ? null : initial.id(), name.getText().strip(), kind,
                enabled.isSelected(), listenHost.getText().strip(), readPort(listenPort, "listen"),
                fixedDestination ? destinationHost.getText().strip() : "",
                fixedDestination ? readPort(destinationPort, "destination") : 0,
                (StartupFailurePolicy) failurePolicy.getSelectedItem());
    }

    private void updatePolicyHelp() {
        String description = switch ((StartupFailurePolicy) failurePolicy.getSelectedItem()) {
            case CONTINUE_WITH_WARNING -> "Open the SSH session and show a warning about the rule.";
            case CONTINUE_SILENTLY -> "Open the SSH session and record the failure in the application log.";
            case REUSE_EXISTING -> "Use a matching tunnel already owned by Audatty. If startup fails and none matches, show a warning.";
            case ABORT_CONNECTION -> "End the SSH connection if the forwarding listener cannot start.";
            case null -> "";
        };
        failurePolicy.setToolTipText(description);
        failurePolicy.getAccessibleContext().setAccessibleDescription(description);
    }

    private static int readPort(JTextField field, String label) {
        try {
            int port = Integer.parseInt(field.getText().strip());
            if (port >= 1 && port <= 65535) return port;
        } catch (NumberFormatException ignored) {
            // Use the same guidance for missing, malformed, and out-of-range values.
        }
        field.selectAll();
        field.requestFocusInWindow();
        throw new IllegalArgumentException("Enter a " + label + " port from 1 to 65535.");
    }

    private static String defaultListenPort(PortForwardingKind kind) {
        return kind == PortForwardingKind.DYNAMIC ? "1080" : "8080";
    }

    static String typeLabel(PortForwardingKind kind) {
        return switch (kind) {
            case LOCAL -> "Local";
            case REMOTE -> "Remote";
            case DYNAMIC -> "Dynamic SOCKS";
            case null -> "";
        };
    }
}
