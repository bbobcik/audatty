package cz.auderis.audatty.app.gui.dialog;

import javax.swing.JDialog;
import javax.swing.JFileChooser;
import java.awt.Component;

/** Keeps the standard file chooser controls in a resizable dialog. */
public final class ResizableFileChooser extends JFileChooser {
    private static final long serialVersionUID = 1L;

    @Override
    protected JDialog createDialog(Component parent) {
        JDialog dialog = super.createDialog(parent);
        dialog.setResizable(true);
        dialog.pack();
        dialog.setLocationRelativeTo(parent);
        return dialog;
    }
}
