package cz.auderis.audatty.app.gui.guard;

import cz.auderis.audatty.app.guard.SafetyNet;
import cz.auderis.audatty.app.guard.SafetyNetCommand;
import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import java.awt.Component;
import java.awt.Font;
import java.awt.Window;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import net.miginfocom.swing.MigLayout;

/**
 * The windows of the lockout safety net. Texts that can name servers or accounts are shown as plain text.
 * The window that follows a countdown stays open beside the terminal and does not block it.
 */
public final class SafetyNetDialog {
    private static final String TITLE = "Lockout Safety Net";
    private static final String SURFACE = "session.safety-net";

    /**
     * What the operator chose.
     *
     * @param portAfter the SSH port that applies after the change, when it differs
     * @param findRunning true to look for a countdown that already runs on the server
     */
    public record Setup(SafetyNetCommand.Kind kind, Duration countdown, OptionalInt portAfter,
                        SafetyNetCommand.Elevation elevation, boolean findRunning) {}

    private record Minutes(int value) {
        @Override public String toString() {
            return value + " minutes";
        }
    }

    private SafetyNetDialog() {}

    /**
     * Asks what to protect and for how long.
     *
     * @return the choice, or empty when cancelled
     */
    public static Optional<Setup> setup(Component owner, String target, List<SafetyNetCommand.Kind> kinds, boolean root) {
        var kind = new JComboBox<>(kinds.toArray(SafetyNetCommand.Kind[]::new));
        var countdown = new JComboBox<>(new Minutes[]{new Minutes(5), new Minutes(10), new Minutes(15), new Minutes(30)});
        countdown.setSelectedIndex(1);
        var port = new JTextField(6);
        kind.addActionListener(event -> port.setEnabled(kind.getSelectedItem() == SafetyNetCommand.Kind.SSH_SERVER));
        var elevation = new JComboBox<>(SafetyNetCommand.Elevation.values());
        elevation.setSelectedItem(root ? SafetyNetCommand.Elevation.ROOT : SafetyNetCommand.Elevation.SUDO);
        var panel = new JPanel(new MigLayout("insets 0, fillx, wrap 2", "[][grow]"));
        panel.add(plain("The server restores its saved state unless a new login confirms your change in time."), "span");
        panel.add(plain("Server: " + target), "span");
        add(panel, "Protect:", kind);
        add(panel, "Restore after:", countdown);
        add(panel, "SSH port after the change:", port);
        panel.add(plain("For the SSH server only. Leave it empty when the port does not change."), "skip");
        add(panel, "Run as root with:", elevation);
        while (true) {
            Object[] actions = {"Review…", "Find Running…", "Cancel"};
            int answer = ResizableOptionPane.showOptionDialog(owner, HelpSurfaces.withHelp(panel, SURFACE), TITLE,
                    JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, actions, actions[0]);
            if (answer != 0 && answer != 1) return Optional.empty();
            var entered = port.isEnabled() ? port.getText().strip() : "";
            var after = OptionalInt.empty();
            if (!entered.isEmpty()) {
                if (!entered.matches("\\d{1,5}") || Integer.parseInt(entered) < 1 || Integer.parseInt(entered) > 65_535) {
                    ResizableOptionPane.showMessageDialog(owner, "Enter a port from 1 to 65535, or leave it empty.", TITLE,
                            JOptionPane.ERROR_MESSAGE);
                    continue;
                }
                after = OptionalInt.of(Integer.parseInt(entered));
            }
            return Optional.of(new Setup((SafetyNetCommand.Kind) kind.getSelectedItem(),
                    Duration.ofMinutes(((Minutes) countdown.getSelectedItem()).value()), after,
                    (SafetyNetCommand.Elevation) elevation.getSelectedItem(), answer == 1));
        }
    }

    /**
     * Shows what the safety net does and the complete command.
     *
     * @return true when the operator wants the command sent to the terminal
     */
    public static boolean review(Component owner, List<String> lines, String command) {
        var panel = new JPanel(new MigLayout("insets 0, fill, wrap", "[grow]", "[][grow]"));
        var text = new JPanel(new MigLayout("insets 0, wrap"));
        lines.forEach(line -> text.add(plain(line)));
        panel.add(text);
        var area = new JTextArea(command, 14, 80);
        area.setEditable(false);
        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, area.getFont().getSize()));
        area.setCaretPosition(0);
        area.getAccessibleContext().setAccessibleName("Command that will be sent");
        panel.add(new JScrollPane(area), "grow");
        Object[] actions = {"Send to Terminal", "Cancel"};
        return ResizableOptionPane.showOptionDialog(owner, HelpSurfaces.withHelp(panel, SURFACE), TITLE,
                JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, actions, actions[1]) == 0;
    }

    /**
     * Runs one login off the event thread behind a window with a Cancel button.
     * Neither callback runs after the operator cancelled.
     */
    public static <T> void await(Component owner, Callable<T> login, Consumer<T> answered, Consumer<Exception> failed) {
        var cancel = new JButton("Cancel");
        var pane = new JOptionPane(plain("Signing in to the server…"), JOptionPane.INFORMATION_MESSAGE,
                JOptionPane.DEFAULT_OPTION, null, new Object[]{cancel}, cancel);
        var dialog = ResizableOptionPane.createDialog(pane, owner, TITLE);
        HelpSurfaces.attach(dialog, SURFACE);
        var worker = new SwingWorker<T, Void>() {
            @Override protected T doInBackground() throws Exception {
                return login.call();
            }

            @Override protected void done() {
                if (isCancelled()) return;
                dialog.dispose();
                try {
                    answered.accept(get());
                } catch (ExecutionException failure) {
                    failed.accept(failure.getCause() instanceof Exception cause ? cause : failure);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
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
        dialog.setModal(false);
        worker.execute();
        dialog.setVisible(true);
    }

    /** What the operator can ask for while a countdown runs. */
    public interface Actions {
        void test();
        void keep();
        void restore();
        void cancelLogin();
    }

    /**
     * What the window shows.
     *
     * @param detail the last failure with its recovery, or an empty string
     * @param busy true while a login runs
     */
    public record View(SafetyNet.Shown shown, String timeLeft, String detail, boolean busy, boolean canTest,
                       boolean canDecide) {}

    /** The window that follows one countdown. */
    public static final class Monitor {
        private final JDialog dialog;
        private final JLabel state = plain("");
        private final JLabel time = plain("");
        private final JTextArea detail = new JTextArea(4, 60);
        private final JButton test = new JButton("Test Login");
        private final JButton keep = new JButton("Keep Change");
        private final JButton restore = new JButton("Restore Now");
        private final JButton cancel = new JButton("Cancel Login");

        public Monitor(Window owner, String target, String restoreByHand, Actions actions, Runnable closed) {
            dialog = new JDialog(owner, TITLE);
            var panel = new JPanel(new MigLayout("insets 12, fillx, wrap", "[grow]"));
            panel.add(plain("Server: " + target));
            state.setFont(state.getFont().deriveFont(Font.BOLD, state.getFont().getSize2D() * 1.3f));
            panel.add(state, "split 2");
            panel.add(time, "gapleft 12");
            detail.setEditable(false);
            detail.setLineWrap(true);
            detail.setWrapStyleWord(true);
            detail.setOpaque(false);
            detail.getAccessibleContext().setAccessibleName("Safety net message");
            panel.add(detail, "growx");
            panel.add(plain("To restore by hand, also on the console:"));
            var command = new JTextField(restoreByHand);
            command.setEditable(false);
            command.getAccessibleContext().setAccessibleName("Command that restores by hand");
            panel.add(command, "growx");
            panel.add(plain("A test covers this computer, this route and this account only."));
            panel.add(plain("The countdown runs on the server and continues when this window is closed."));
            test.addActionListener(event -> actions.test());
            keep.addActionListener(event -> actions.keep());
            restore.addActionListener(event -> actions.restore());
            cancel.addActionListener(event -> actions.cancelLogin());
            var close = new JButton("Close");
            close.addActionListener(event -> dialog.dispose());
            panel.add(test, "split 5, align right");
            panel.add(keep);
            panel.add(restore);
            panel.add(cancel);
            panel.add(close);
            dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
            dialog.addWindowListener(new WindowAdapter() {
                @Override public void windowClosed(WindowEvent event) {
                    closed.run();
                }
            });
            dialog.add(panel);
            HelpSurfaces.attach(dialog, SURFACE);
            dialog.pack();
            dialog.setLocationRelativeTo(owner);
        }

        public void show() {
            dialog.setVisible(true);
            dialog.toFront();
        }

        public void close() {
            dialog.dispose();
        }

        public void update(View view) {
            state.setText(view.shown().label());
            time.setText(view.timeLeft());
            var text = view.busy() ? "Signing in to the server…"
                    : view.detail().isEmpty() ? view.shown().advice() : view.detail();
            if (!text.equals(detail.getText())) detail.setText(text);
            test.setEnabled(!view.busy() && view.canTest());
            keep.setEnabled(!view.busy() && view.canDecide());
            restore.setEnabled(!view.busy() && view.canDecide());
            cancel.setEnabled(view.busy());
        }
    }

    private static void add(JPanel panel, String caption, javax.swing.JComponent field) {
        var label = plain(caption);
        label.setLabelFor(field);
        panel.add(label);
        panel.add(field, "growx");
    }

    private static JLabel plain(String text) {
        var label = new JLabel();
        label.putClientProperty("html.disable", true);
        label.setText(text);
        return label;
    }
}
