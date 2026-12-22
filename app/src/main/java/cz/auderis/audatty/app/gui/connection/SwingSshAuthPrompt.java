package cz.auderis.audatty.app.gui.connection;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.ssh.SshAuthPrompt;
import net.miginfocom.swing.MigLayout;

import javax.swing.JDialog;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Dimension;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** Shows transient SSH login prompts on the EDT and dismisses them on cancellation. */
public final class SwingSshAuthPrompt {
    private SwingSshAuthPrompt() {}

    static SshAuthPrompt.Passphrase passphrase(Component owner) {
        return passphrase(owner, () -> true);
    }

    public static SshAuthPrompt.Passphrase passphrase(Component owner, BooleanSupplier permitted) {
        return (destination, keyFile, attempt) -> {
            List<char[]> answer = show(owner, permitted, "SSH private-key passphrase", () -> new Prompt(
                    List.of("SSH destination " + address(destination), "Purpose " + destination.purpose(),
                            "Private key " + keyFile.getFileName(),
                            attempt == 1 ? "This passphrase decrypts the key locally." : "The key could not be decrypted. Try again."),
                    List.of(new SshAuthPrompt.Question("Passphrase", false))));
            return answer == null ? null : answer.getFirst();
        };
    }

    static SshAuthPrompt.Challenge challenge(Component owner) {
        return challenge(owner, () -> true);
    }

    public static SshAuthPrompt.Challenge challenge(Component owner, BooleanSupplier permitted) {
        return (destination, round) -> show(owner, permitted, "SSH keyboard-interactive login", () -> new Prompt(
                List.of("SSH destination " + address(destination), "Purpose " + destination.purpose(), "Round " + round.number(),
                        "The server supplied the questions below.", round.name(), round.instructions()), round.questions()));
    }

    private static List<char[]> show(Component owner, BooleanSupplier permitted, String title, Supplier<Prompt> content) throws IOException {
        if (SwingUtilities.isEventDispatchThread()) {
            return display(owner, permitted, title, content.get(), new AtomicBoolean(), new AtomicReference<>());
        }
        AtomicBoolean cancelled = new AtomicBoolean();
        var open = new AtomicReference<JDialog>();
        var result = new AtomicReference<List<char[]>>();
        var task = new FutureTask<>(() -> {
            result.set(display(owner, permitted, title, content.get(), cancelled, open));
            if (cancelled.get()) {
                clear(result.getAndSet(null));
            }
            return null;
        });
        SwingUtilities.invokeLater(task);
        try {
            task.get();
            return result.getAndSet(null);
        } catch (InterruptedException failure) {
            cancelled.set(true);
            clear(result.getAndSet(null));
            SwingUtilities.invokeLater(() -> {
                var dialog = open.get();
                if (dialog != null) {
                    dialog.dispose();
                }
            });
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("SSH authentication prompt was interrupted");
        } catch (ExecutionException failure) {
            throw new IOException("Could not display SSH authentication prompt");
        }
    }

    private static List<char[]> display(Component owner, BooleanSupplier permitted, String title, Prompt content, AtomicBoolean cancelled,
                                         AtomicReference<JDialog> open) {
        if (cancelled.get() || !permitted.getAsBoolean() || (owner != null && !owner.isShowing())) {
            return null;
        }
        var panel = new JPanel(new MigLayout("insets 0, fillx, wrap 1", "[grow]", ""));
        content.context().stream().filter(text -> !text.isBlank()).forEach(text -> panel.add(plain(text), "growx"));
        var fields = new ArrayList<JPasswordField>();
        for (var question : content.questions()) {
            var field = new JPasswordField(24);
            if (question.echo()) {
                field.setEchoChar((char) 0);
            }
            var label = plain(question.text());
            if (label instanceof JLabel shortLabel) {
                shortLabel.setLabelFor(field);
            }
            field.getAccessibleContext().setAccessibleName(question.text());
            panel.add(label, "growx");
            panel.add(field, "growx");
            fields.add(field);
        }
        var scroll = new JScrollPane(panel);
        scroll.setBorder(null);
        scroll.setPreferredSize(new Dimension(380, Math.min(450, panel.getPreferredSize().height + 15)));
        var pane = new JOptionPane(HelpSurfaces.withHelp(scroll, "ssh.auth"), JOptionPane.PLAIN_MESSAGE, JOptionPane.OK_CANCEL_OPTION);
        var dialog = ResizableOptionPane.createDialog(pane, owner, title);
        open.set(dialog);
        try {
            if (!cancelled.get()) {
                dialog.setVisible(true);
            }
            return !cancelled.get() && permitted.getAsBoolean() && Integer.valueOf(JOptionPane.OK_OPTION).equals(pane.getValue())
                    ? fields.stream().map(JPasswordField::getPassword).toList() : null;
        } finally {
            fields.forEach(field -> field.setText(""));
            open.set(null);
            dialog.dispose();
        }
    }

    private static JComponent plain(String text) {
        if (text.length() > 48) {
            var area = new JTextArea(text, Math.min(4, (text.length() + 49) / 50), 42);
            area.setLineWrap(true);
            area.setWrapStyleWord(true);
            area.setEditable(false);
            area.setOpaque(false);
            area.setFocusable(false);
            area.setFont(new JLabel().getFont());
            return area;
        }
        var label = new JLabel();
        label.putClientProperty("html.disable", true);
        label.setText(text);
        return label;
    }

    private static void clear(List<char[]> answers) {
        if (answers != null) {
            answers.forEach(value -> Arrays.fill(value, '\0'));
        }
    }

    private static String address(SshAuthPrompt.Destination destination) {
        String host = destination.host();
        if (host.indexOf(':') >= 0 && !host.startsWith("[")) {
            host = "[" + host + "]";
        }
        return destination.account() + "@" + host + ":" + destination.port();
    }

    private record Prompt(List<String> context, List<SshAuthPrompt.Question> questions) {}
}
