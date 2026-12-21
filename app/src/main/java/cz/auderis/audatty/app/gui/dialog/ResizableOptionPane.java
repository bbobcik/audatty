package cz.auderis.audatty.app.gui.dialog;

import javax.swing.Icon;
import javax.swing.JColorChooser;
import javax.swing.JDialog;
import javax.swing.JOptionPane;
import java.awt.Component;
import java.awt.Color;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

/** Standard Swing prompts with user-resizable windows. */
public final class ResizableOptionPane {
    private ResizableOptionPane() {}

    public static JDialog createDialog(JOptionPane pane, Component owner, String title) {
        JDialog dialog = pane.createDialog(owner, title);
        dialog.setResizable(true);
        dialog.pack();
        dialog.setLocationRelativeTo(owner);
        return dialog;
    }

    public static void showMessageDialog(Component owner, Object message, String title, int messageType) {
        showOptionDialog(owner, message, title, JOptionPane.DEFAULT_OPTION, messageType, null, null, null);
    }

    public static int showConfirmDialog(Component owner, Object message, String title, int optionType, int messageType) {
        return showOptionDialog(owner, message, title, optionType, messageType, null, null, null);
    }

    public static int showConfirmDialog(Component owner, Object message, String title, int optionType) {
        return showConfirmDialog(owner, message, title, optionType, JOptionPane.QUESTION_MESSAGE);
    }

    /** Asks about a consequential action. The action names itself, and Cancel is the default. */
    public static boolean confirm(Component owner, Object message, String title, String action, int messageType) {
        Object[] options = {action, "Cancel"};
        return showOptionDialog(owner, message, title, JOptionPane.DEFAULT_OPTION, messageType, null, options, options[1]) == 0;
    }

    public static Color chooseColor(Component owner, String title, Color initial) {
        var chooser = new JColorChooser(initial == null ? Color.WHITE : initial);
        var accepted = new AtomicBoolean();
        JDialog dialog = JColorChooser.createDialog(owner, title, true, chooser, event -> accepted.set(true), null);
        try {
            dialog.setResizable(true);
            dialog.pack();
            dialog.setLocationRelativeTo(owner);
            dialog.setVisible(true);
            return accepted.get() ? chooser.getColor() : null;
        } finally {
            dialog.dispose();
        }
    }

    public static int showOptionDialog(Component owner, Object message, String title, int optionType, int messageType,
                                       Icon icon, Object[] options, Object initialValue) {
        return showOptionDialog(owner, message, title, optionType, messageType, icon, options, initialValue, null);
    }

    public static int showOptionDialog(Component owner, Object message, String title, int optionType, int messageType,
                                       Icon icon, Object[] options, Object initialValue, Component initialFocus) {
        var pane = new JOptionPane(message, messageType, optionType, icon, options, initialValue);
        show(pane, owner, title, initialFocus);
        Object value = pane.getValue();
        if (options == null && value instanceof Integer choice) {
            return choice;
        }
        if (options != null && value != null && value != JOptionPane.UNINITIALIZED_VALUE) {
            for (int index = 0; index < options.length; index++) {
                if (Objects.equals(options[index], value)) {
                    return index;
                }
            }
        }
        return JOptionPane.CLOSED_OPTION;
    }

    public static String showInputDialog(Component owner, Object message, String title, int messageType) {
        return (String) showInputDialog(owner, message, title, messageType, null, null, null);
    }

    public static Object showInputDialog(Component owner, Object message, String title, int messageType,
                                         Icon icon, Object[] selectionValues, Object initialValue) {
        var pane = new JOptionPane(message, messageType, JOptionPane.OK_CANCEL_OPTION, icon);
        pane.setWantsInput(true);
        pane.setSelectionValues(selectionValues);
        pane.setInitialSelectionValue(initialValue);
        show(pane, owner, title, null);
        Object input = pane.getInputValue();
        return input == JOptionPane.UNINITIALIZED_VALUE ? null : input;
    }

    private static void show(JOptionPane pane, Component owner, String title, Component initialFocus) {
        if (owner != null) {
            pane.setComponentOrientation(owner.getComponentOrientation());
        }
        JDialog dialog = createDialog(pane, owner, title);
        if (initialFocus != null) {
            dialog.addWindowFocusListener(new WindowAdapter() {
                @Override public void windowGainedFocus(WindowEvent event) {
                    dialog.removeWindowFocusListener(this);
                    javax.swing.SwingUtilities.invokeLater(initialFocus::requestFocusInWindow);
                }
            });
        }
        try {
            pane.selectInitialValue();
            dialog.setVisible(true);
        } finally {
            dialog.dispose();
        }
    }
}
