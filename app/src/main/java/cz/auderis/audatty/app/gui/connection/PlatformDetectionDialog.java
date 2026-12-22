package cz.auderis.audatty.app.gui.connection;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingWorker;
import java.awt.Component;
import java.awt.Window;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

/** The windows of platform detection. Every text is shown as plain text, because it can name tags and servers. */
public final class PlatformDetectionDialog {
    private static final String TITLE = "Detect Platform";
    private static final String SURFACE = "tags.detect-platform";

    private PlatformDetectionDialog() {}

    /**
     * Runs the detection off the event thread while a window offers to cancel it.
     * A cancelled detection calls nothing.
     */
    public static <T> void run(Window owner, String target, Callable<T> detection, Consumer<T> done) {
        var dialog = new JDialog(owner, TITLE);
        var panel = new JPanel(new MigLayout("insets 12, wrap"));
        panel.add(plain("Reading /etc/os-release on " + target + "…"));
        var cancel = new JButton("Cancel");
        panel.add(cancel, "align right");
        var worker = new SwingWorker<T, Void>() {
            @Override protected T doInBackground() throws Exception {
                return detection.call();
            }

            @Override protected void done() {
                if (isCancelled()) return;
                dialog.dispose();
                try {
                    done.accept(get());
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                } catch (CancellationException cancelled) {
                    // Cancelled between the check above and here.
                } catch (ExecutionException failure) {
                    throw new IllegalStateException("Platform detection failed unexpectedly", failure);
                }
            }
        };
        cancel.addActionListener(event -> dialog.dispose());
        dialog.addWindowListener(new WindowAdapter() {
            @Override public void windowClosed(WindowEvent event) {
                if (!worker.isDone()) worker.cancel(true);
            }
        });
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        dialog.add(panel);
        HelpSurfaces.attach(dialog, SURFACE);
        dialog.pack();
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
        worker.execute();
    }

    /**
     * Shows the detected platform and the change that it suggests.
     *
     * @param choices tags to choose from; shown only when there is more than one
     * @param apply the label of the button that approves the change, or null when nothing can change
     * @return the index of the chosen tag, 0 without a choice, or -1 when the change was not approved
     */
    public static int review(Component owner, List<String> lines, List<String> choices, String apply) {
        var panel = panel(lines);
        var selection = new JComboBox<>(choices.toArray(String[]::new));
        if (choices.size() > 1) {
            selection.getAccessibleContext().setAccessibleName("Tag to assign");
            panel.add(plain("Tag to assign:"), "split 2");
            panel.add(selection, "growx");
        }
        Object[] actions = apply == null ? new Object[]{"Close"} : new Object[]{apply, "Cancel"};
        int answer = ResizableOptionPane.showOptionDialog(owner, HelpSurfaces.withHelp(panel, SURFACE), TITLE,
                JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, actions, actions[actions.length - 1]);
        if (apply == null || answer != 0) return -1;
        return Math.max(0, selection.getSelectedIndex());
    }

    /** Explains why nothing can be offered, and returns whether the operator wants to manage tags by hand. */
    public static boolean manual(Component owner, List<String> lines, String reason) {
        Object[] actions = {"Manage Tags…", "Close"};
        return ResizableOptionPane.showOptionDialog(owner, HelpSurfaces.problem(owner, panel(lines), reason), TITLE,
                JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, actions, actions[1]) == 0;
    }

    private static JPanel panel(List<String> lines) {
        var panel = new JPanel(new MigLayout("insets 0, wrap, fillx"));
        lines.forEach(line -> panel.add(plain(line)));
        return panel;
    }

    private static JLabel plain(String text) {
        var label = new JLabel();
        label.putClientProperty("html.disable", true);
        label.setText(text);
        return label;
    }
}
