package cz.auderis.audatty.app.gui.dialog;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.ssh.SshConnectionBinding;

import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.ScrollPaneConstants;
import javax.swing.BorderFactory;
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
                HelpSurfaces.withHelp(new Object[]{destination, new JScrollPane(code)}, "sudo.activate"),
                "Review Desktop Sudo Activation", JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE,
                null, new String[]{"Activate", "Cancel"}, "Cancel") == 0;
    }

    public static int choose(Component owner, String session, SshConnectionBinding binding, boolean vaultAvailable) {
        String[] choices = vaultAvailable
                ? new String[]{"Enter Password", "Use Vault Entry", "Decline"}
                : new String[]{"Enter Password", "Decline"};
        return ResizableOptionPane.showOptionDialog(owner, HelpSurfaces.withHelp(approvalMessage(session,
                        binding.account() + "@" + binding.host() + ":" + binding.port()), "sudo.approve"),
                "Approve Desktop Sudo", JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE,
                null, choices, choices[choices.length - 1]);
    }

    static JScrollPane approvalMessage(String session, String endpoint) {
        var message = new JTextArea("Session: " + session + "\nSSH account: " + endpoint
                + "\n\nContinue only if you expect a sudo request in this session.", 6, 46);
        message.setFont(new JLabel().getFont());
        message.setEditable(false);
        message.setLineWrap(true);
        message.setWrapStyleWord(true);
        message.setOpaque(false);
        message.setCaretPosition(0);
        var scroll = new JScrollPane(message, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        return scroll;
    }
}
