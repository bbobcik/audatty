package cz.auderis.audatty.app.gui.editor;

import cz.auderis.audatty.app.gui.dialog.ResizableFileChooser;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.settings.ShellTimeoutSettings;
import cz.auderis.audatty.ssh.SshEnrollmentKey;
import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.Component;
import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;

/** Selects a template and its shell before handing it to the session-bound command editor. */
public final class ServerSnippetDialog {
    private ServerSnippetDialog() {}

    public static String choose(Component owner, String target, ServerSnippets.Task initial, ShellTimeoutSettings timeout) throws IOException {
        var task = new JComboBox<>(ServerSnippets.Task.values());
        task.setSelectedItem(initial);
        var shell = new JComboBox<>(ServerSnippets.Shell.values());
        var keyFile = new AtomicReference<Path>();
        var keyDisplay = new JTextField(28);
        keyDisplay.setEditable(false);
        var browse = new JButton("Choose .pub File…");
        browse.addActionListener(event -> {
            var chooser = new ResizableFileChooser();
            chooser.setFileFilter(new FileNameExtensionFilter("OpenSSH public keys (*.pub)", "pub"));
            chooser.setAcceptAllFileFilterUsed(false);
            if (chooser.showOpenDialog(owner) == JFileChooser.APPROVE_OPTION) {
                Path path = chooser.getSelectedFile().toPath();
                keyFile.set(path);
                keyDisplay.setText(path.toString());
            }
        });
        var form = new JPanel(new MigLayout("insets 0, fillx, hidemode 3", "[][grow,fill][]", ""));
        var destination = new JLabel(target);
        destination.putClientProperty("html.disable", true);
        form.add(destination, "span, wmin 0, wrap");
        form.add(label("Snippet", task));
        form.add(task, "span 2, wrap");
        form.add(label("Remote shell", shell));
        form.add(shell, "span 2, wrap");
        var keyLabel = label("Public key", keyDisplay);
        form.add(keyLabel);
        form.add(keyDisplay);
        form.add(browse, "wrap");
        var hint = new JLabel();
        form.add(hint, "span, wrap");
        Runnable update = () -> {
            var selected = (ServerSnippets.Task) task.getSelectedItem();
            shell.setEnabled(selected != ServerSnippets.Task.SHELL_TIMEOUT && selected != ServerSnippets.Task.TMUX_TIMEOUT);
            boolean needsKey = selected == ServerSnippets.Task.PUBLIC_KEY;
            keyLabel.setVisible(needsKey);
            keyDisplay.setVisible(needsKey);
            browse.setVisible(needsKey);
            hint.setText(switch (selected) {
                case SHELL_INTEGRATION -> """
                        <html>Feeds command history, exit codes and the current directory to AudaTTY.<br>
                        Keeps your prompt and applies to this shell only. Bash requires 5.1+.</html>
                        """;
                case PUBLIC_KEY -> "Adds this key to the connected account's authorized_keys.";
                case SHELL_TIMEOUT -> "<html>Copy to your interactive Bash setup (.bashrc) after your prompt hooks.<br>"
                        + "Hold function " + timeout.action() + " · " + timeout.holdSeconds() + " seconds.</html>";
                case TMUX_TIMEOUT -> """
                        <html>Installs the optional Python 3 companion in your account’s .local/bin.<br>
                        Install the Shell Timeout snippet, restart Bash and attach with audatty_tmux SESSION.</html>
                        """;
                case ANSI_PROMPT -> "Replaces the current prompt with a truecolor preset.";
                case SUDO_ASKPASS -> "Enables askpass for sudo in the current interactive shell.";
            });
            form.revalidate();
        };
        task.addActionListener(event -> update.run());
        update.run();
        Object[] choices = {"Review Snippet", "Cancel"};
        if (ResizableOptionPane.showOptionDialog(owner, form, "Target Server Snippets", JOptionPane.DEFAULT_OPTION,
                JOptionPane.PLAIN_MESSAGE, null, choices, choices[0]) != 0) return null;
        var selected = (ServerSnippets.Task) task.getSelectedItem();
        String key = null;
        if (selected == ServerSnippets.Task.PUBLIC_KEY) {
            Path path = keyFile.get();
            if (path == null) throw new IOException("Choose a public-key file before reviewing.");
            key = SshEnrollmentKey.readPublicLine(path);
        }
        var selectedShell = selected == ServerSnippets.Task.SHELL_TIMEOUT || selected == ServerSnippets.Task.TMUX_TIMEOUT
                ? ServerSnippets.Shell.BASH : (ServerSnippets.Shell) shell.getSelectedItem();
        return ServerSnippets.render(selected, selectedShell, key, timeout);
    }

    private static JLabel label(String text, Component field) {
        var label = new JLabel(text);
        label.setLabelFor(field);
        return label;
    }
}
