package cz.auderis.audatty.app.gui.dialog;

import cz.auderis.audatty.ssh.SshConnectionBinding;

import javax.swing.JOptionPane;
import java.awt.Component;

/** Reviews the local, verified identity before asking for a transient password. */
public final class SudoApprovalDialog {
    private SudoApprovalDialog() {}

    public static int choose(Component owner, String session, SshConnectionBinding binding, boolean vaultAvailable) {
        String[] choices = vaultAvailable
                ? new String[]{"Enter Password", "Use Vault Entry", "Decline"}
                : new String[]{"Enter Password", "Decline"};
        var label = new javax.swing.JLabel("Sudo request from " + session + " · "
                + binding.account() + "@" + binding.host() + ":" + binding.port());
        label.putClientProperty("html.disable", true);
        return ResizableOptionPane.showOptionDialog(owner, new Object[]{label,
                        "Continue only if you expect a sudo request in that terminal."},
                "Approve Desktop Sudo", JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE,
                null, choices, choices[choices.length - 1]);
    }
}
