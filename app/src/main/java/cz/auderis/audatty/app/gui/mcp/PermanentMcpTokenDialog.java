package cz.auderis.audatty.app.gui.mcp;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPasswordField;
import java.awt.Component;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;

public final class PermanentMcpTokenDialog {
    private PermanentMcpTokenDialog() {}

    public static void show(Component owner, char[] token, String header, String listenerStatus) {
        var value = new JPasswordField(48);
        value.setEchoChar((char) 0);
        value.setEditable(false);
        value.setText(new String(token));
        value.getAccessibleContext().setAccessibleName("Permanent MCP token");
        var feedback = new JLabel(" ");
        var copy = new JButton("Copy token");
        copy.addActionListener(event -> {
            try {
                Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(new String(token)), null);
                feedback.setText("Copied.");
            } catch (IllegalStateException unavailable) {
                feedback.setText("Clipboard is busy. Select the token and copy it again.");
            }
        });
        try {
            ResizableOptionPane.showMessageDialog(owner, new Object[]{
                    "Copy this token now. To get a new value later, rotate the token.",
                    "HTTP header: " + header, value, copy, feedback, listenerStatus, HelpSurfaces.row("ai.token")
            }, "Permanent MCP Token", JOptionPane.INFORMATION_MESSAGE);
        } finally {
            value.setText("");
        }
    }
}
