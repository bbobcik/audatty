package cz.auderis.audatty.app.gui.dialog;

import cz.auderis.audatty.ssh.SshConnectionBinding;

import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import java.awt.Component;

/** Reviews the local, verified identity before asking for a transient password. */
public final class SudoApprovalDialog {
    private SudoApprovalDialog() {}

    public static boolean reviewActivation(Component owner, String session, SshConnectionBinding binding, String script) {
        var code = new JTextArea(script, 16, 68);
        code.setEditable(false);
        code.setCaretPosition(0);
        var destination = new JLabel("Activate in " + session + " · " + binding.account() + "@" + binding.host()
                + ":" + binding.port());
        destination.putClientProperty("html.disable", true);
        return ResizableOptionPane.showOptionDialog(owner,
                new Object[]{destination, new JScrollPane(code)},
                "Review Desktop Sudo Activation", JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE,
                null, new String[]{"Activate", "Cancel"}, "Cancel") == 0;
    }

    public static int choose(Component owner, String session, SshConnectionBinding binding, boolean vaultAvailable) {
        String[] choices = vaultAvailable
                ? new String[]{"Enter Password", "Use Vault Entry", "Decline"}
                : new String[]{"Enter Password", "Decline"};
        var label = new JLabel("Sudo request from " + session + " · "
                + binding.account() + "@" + binding.host() + ":" + binding.port());
        label.putClientProperty("html.disable", true);
        return ResizableOptionPane.showOptionDialog(owner, new Object[]{label,
                        "Continue only if you expect a sudo request in that terminal."},
                "Approve Desktop Sudo", JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE,
                null, choices, choices[choices.length - 1]);
    }
}
