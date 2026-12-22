package cz.auderis.audatty.app.gui.dialog;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import net.miginfocom.swing.MigLayout;

import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import java.awt.Component;
import java.util.Optional;

/** Prompts for a transient credential or one-off sensitive value. */
public final class SensitiveTextDialog {
    private SensitiveTextDialog() {}

    public static Optional<char[]> promptPassword(Component owner, String title, String prompt) {
        return promptSensitiveText(owner, title, prompt, "Password");
    }

    public static Optional<char[]> promptSensitiveText(Component owner, String title, String prompt, String fieldLabel) {
        var field = new JPasswordField(24);
        var panel = new JPanel(new MigLayout("fillx, insets 0", "[][grow][]", ""));
        var instructions = new JLabel(prompt);
        instructions.putClientProperty("html.disable", true);
        panel.add(instructions, "span, wrap");
        var label = new JLabel(fieldLabel == null || fieldLabel.isBlank() ? "Sensitive text" : fieldLabel);
        label.putClientProperty("html.disable", true);
        label.setLabelFor(field);
        panel.add(label);
        panel.add(field, "growx");
        char echo = field.getEchoChar();
        var show = new JCheckBox("Show");
        show.addActionListener(event -> field.setEchoChar(show.isSelected() ? (char) 0 : echo));
        panel.add(show, "wrap");
        try {
            int result = ResizableOptionPane.showConfirmDialog(owner, HelpSurfaces.withHelp(panel, "sensitive.text"), title,
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            return result == JOptionPane.OK_OPTION ? Optional.of(field.getPassword()) : Optional.empty();
        } finally {
            field.setText("");
        }
    }
}
