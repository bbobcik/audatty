package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;

import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import net.miginfocom.swing.MigLayout;

import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import java.awt.Component;
import java.io.IOException;
import java.util.Arrays;

/** Entry point shared by saving, recalling, and forgetting sensitive text. */
final class VaultAccessDialog {
    private VaultAccessDialog() {}

    static boolean unlock(Component owner, SensitiveTextVault vault) {
        if (vault.isUnlocked()) return true;
        boolean create = !vault.exists();
        var pin = new JPasswordField(24);
        var confirm = new JPasswordField(24);
        var panel = new JPanel(new MigLayout("insets 0, fillx", "[][grow,fill]", ""));
        if (create) panel.add(new JLabel("Choose a PIN of " + SensitiveTextVault.PIN_LENGTH_DESCRIPTION + "."), "span, wrap");
        addField(panel, "PIN", pin);
        if (create) addField(panel, "Confirm PIN", confirm);
        String title = create ? "Create Sensitive Text Vault" : "Unlock Sensitive Text Vault";
        Object[] options = {create ? "Create Vault" : "Unlock Vault", "Cancel"};
        try {
            if (ResizableOptionPane.showOptionDialog(owner, HelpSurfaces.withHelp(panel, "vault.access"), title, JOptionPane.DEFAULT_OPTION,
                    JOptionPane.PLAIN_MESSAGE, null, options, options[0], pin) != 0) return false;
            char[] entered = pin.getPassword();
            char[] confirmed = confirm.getPassword();
            try {
                if (create && !Arrays.equals(entered, confirmed)) {
                    showProblem(owner, title, "The PINs differ. Enter the same PIN in both fields.");
                    return false;
                }
                vault.open(entered, create);
                return true;
            } catch (IOException failure) {
                showProblem(owner, title, displayFailure(failure));
                return false;
            } finally {
                Arrays.fill(entered, '\0');
                Arrays.fill(confirmed, '\0');
            }
        } finally {
            pin.setText("");
            confirm.setText("");
        }
    }

    static void showProblem(Component owner, String title, String problem) {
        String message = OperationDiagnostics.report(org.slf4j.LoggerFactory.getLogger(VaultAccessDialog.class),
                title, "VAULT_OPERATION_FAILED", problem);
        ResizableOptionPane.showMessageDialog(owner, message, title, JOptionPane.WARNING_MESSAGE);
    }

    static String displayFailure(IOException failure) {
        return failure.getClass() == IOException.class ? failure.getMessage()
                : "The vault file could not be accessed. Check the Audatty profile folder and try again.";
    }

    private static void addField(JPanel panel, String name, JPasswordField field) {
        var label = new JLabel(name);
        label.setLabelFor(field);
        panel.add(label);
        panel.add(field, "wrap");
    }
}
