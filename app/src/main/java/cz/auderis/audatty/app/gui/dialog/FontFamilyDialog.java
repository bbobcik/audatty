package cz.auderis.audatty.app.gui.dialog;

import net.miginfocom.swing.MigLayout;

import javax.swing.DefaultListModel;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Font;
import java.awt.GraphicsEnvironment;

/** Chooses one installed font family and previews it before applying the selection. */
public final class FontFamilyDialog {
    private FontFamilyDialog() {}

    public static String choose(Component owner, String current) {
        String initial = current == null || current.isBlank() ? Font.MONOSPACED : current;
        var families = new DefaultListModel<String>();
        for (String family : GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()) {
            families.addElement(family);
        }
        if (!families.contains(initial)) families.add(0, initial);

        var fonts = new JList<>(families);
        fonts.getAccessibleContext().setAccessibleName("Font family");
        fonts.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        fonts.setVisibleRowCount(12);
        fonts.setSelectedValue(initial, false);
        var sample = new JLabel("Aa Bb 0123456789  { }  $ _");
        Runnable update = () -> sample.setFont(new Font(fonts.getSelectedValue(), Font.PLAIN, 16));
        fonts.addListSelectionListener(event -> update.run());
        update.run();

        var body = new JPanel(new MigLayout("insets 0, fill", "[grow,fill]", "[grow,fill][]"));
        body.add(new JScrollPane(fonts), "wmin 360, wrap");
        body.add(sample, "wmin 0");
        Object[] buttons = {"Choose Font", "Cancel"};
        SwingUtilities.invokeLater(() -> {
            fonts.ensureIndexIsVisible(fonts.getSelectedIndex());
            fonts.requestFocusInWindow();
        });
        int result = ResizableOptionPane.showOptionDialog(owner, body, "Choose Font", JOptionPane.DEFAULT_OPTION,
                JOptionPane.PLAIN_MESSAGE, null, buttons, buttons[0]);
        return result == 0 ? fonts.getSelectedValue() : null;
    }
}
