package cz.auderis.audatty.app;

import net.miginfocom.swing.MigLayout;

import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import java.awt.Component;
import java.util.Optional;

final class SensitiveTextDialog {

    private SensitiveTextDialog() {
    }

    static Optional<char[]> promptPassword(Component owner, String title, String prompt) {
        return promptSensitiveText(owner, title, prompt, "Password");
    }

    static Optional<char[]> promptSensitiveText(Component owner, String title, String prompt, String fieldLabel) {
        JPasswordField field = new JPasswordField(24);
        char echoChar = field.getEchoChar();
        JCheckBox show = new JCheckBox("Show");
        show.addActionListener(event -> field.setEchoChar(show.isSelected() ? (char) 0 : echoChar));

        JPanel panel = new JPanel(new MigLayout("fillx, insets 0", "[][grow]", ""));
        panel.add(new JLabel(prompt), "span 2, wrap");
        panel.add(new JLabel(fieldLabel == null || fieldLabel.isBlank() ? "Sensitive text" : fieldLabel));
        panel.add(field, "split 2, growx");
        panel.add(show, "wrap");

        int result = JOptionPane.showConfirmDialog(owner, panel, title, JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (result != JOptionPane.OK_OPTION) {
            return Optional.empty();
        }
        return Optional.of(field.getPassword());
    }

}
