package cz.auderis.audatty.app.gui.editor;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.gui.dialog.ResizableFileChooser;
import cz.auderis.audatty.app.snippets.SnippetFailure;
import cz.auderis.audatty.app.snippets.SnippetLibrary;
import cz.auderis.audatty.app.snippets.SnippetShell;
import cz.auderis.audatty.settings.PlatformChoice;
import cz.auderis.audatty.ssh.SshEnrollmentKey;
import net.miginfocom.swing.MigLayout;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingWorker;
import javax.swing.WindowConstants;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

/** Picker for the profile-local server snippet library. */
public final class ServerSnippetDialog {
    private static final Logger log = LoggerFactory.getLogger(ServerSnippetDialog.class);

    @FunctionalInterface
    public interface ContextSource {
        ServerSnippets.Context capture() throws SnippetFailure;
    }

    private final JDialog dialog;
    private final SnippetLibrary library;
    private final ContextSource context;
    private final Consumer<SnippetFailure> report;
    private final Consumer<SnippetLibrary.Key> installAction;
    private final JComboBox<SnippetLibrary.Entry> snippets = new JComboBox<>();
    private final JComboBox<SnippetShell> shells = new JComboBox<>(SnippetShell.values());
    private final JTextArea description = textArea(3);
    private final JLabel source = plainLabel("");
    private final JTextArea platform = textArea(1);
    private final JTextArea status = textArea(4);
    private final JScrollPane statusPane = new JScrollPane(status, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
            JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
    private final JTextArea preview = new JTextArea(12, 60);
    private final JButton review = new JButton("Review Snippet");
    private final JButton install = new JButton("Install…");
    private final JButton export = new JButton("Copy Built-in to Local");
    private final JButton refresh = new JButton("Refresh");
    private final JButton chooseKey = new JButton("Choose .pub File…");
    private final JLabel keyLabel = plainLabel("");
    private Path keyFile;
    private String selectedId;
    private String result;
    private boolean busy;
    private long previewGeneration;

    private ServerSnippetDialog(JFrame owner, String target, ServerSnippets.Task initial, SnippetLibrary library,
                                ContextSource context, Consumer<SnippetFailure> report, Consumer<SnippetLibrary.Key> installAction) {
        this.library = library;
        this.context = context;
        this.report = report;
        this.installAction = installAction;
        this.selectedId = initial.id();
        this.dialog = new JDialog(owner, "Target Server Snippets", true);
        var renderer = new javax.swing.DefaultListCellRenderer();
        renderer.putClientProperty("html.disable", true);
        snippets.setRenderer(renderer);
        var form = new JPanel(new MigLayout("insets 14, fill, hidemode 3", "[][grow,fill][]", ""));
        form.add(plainLabel(target), "span, wrap");
        form.add(label("Snippet category", shells));
        form.add(shells, "span, wrap");
        form.add(label("Snippet", snippets));
        form.add(snippets, "span, wrap");
        form.add(source, "span, wmin 0, wrap");
        form.add(platform, "span, growx, wmin 0, wrap");
        form.add(description, "span, growx, wmin 0, wrap");
        form.add(keyLabel, "span 2, wmin 0");
        form.add(chooseKey, "wrap");
        preview.setEditable(false);
        preview.setFont(new java.awt.Font(java.awt.Font.MONOSPACED, java.awt.Font.PLAIN, preview.getFont().getSize()));
        preview.getAccessibleContext().setAccessibleName("Snippet template");
        form.add(label("Template preview (before substitutions)", preview), "span, wrap");
        form.add(new JScrollPane(preview), "span, grow, push, wmin 0, hmin 0, wrap");
        statusPane.setVisible(false);
        form.add(statusPane, "span, growx, wmin 0, wrap");
        var actions = new JPanel(new MigLayout("insets 0", "[][]push[][][]", ""));
        var cancel = new JButton("Cancel");
        actions.add(refresh);
        actions.add(export);
        actions.add(install);
        actions.add(review);
        actions.add(cancel);
        form.add(actions, "span, growx");
        dialog.setContentPane(form);
        HelpSurfaces.attach(dialog, "shell.snippets");
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        dialog.setResizable(true);
        dialog.getRootPane().setDefaultButton(review);
        dialog.getRootPane().registerKeyboardAction(event -> dialog.dispose(),
                javax.swing.KeyStroke.getKeyStroke("ESCAPE"), javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW);
        cancel.addActionListener(event -> dialog.dispose());
        shells.addActionListener(event -> refresh());
        snippets.addActionListener(event -> { update(); updatePreview(); });
        refresh.addActionListener(event -> refresh());
        export.addActionListener(event -> export());
        review.addActionListener(event -> review());
        install.addActionListener(event -> {
            var entry = selected();
            dialog.dispose();
            javax.swing.SwingUtilities.invokeLater(() -> this.installAction.accept(entry == null ? null : entry.key()));
        });
        chooseKey.addActionListener(event -> chooseKey());
        update();
        showPlatform();
        dialog.pack();
        dialog.setLocationRelativeTo(owner);
    }

    public static String choose(JFrame owner, String target, ServerSnippets.Task initial, SnippetLibrary library,
                                ContextSource context, Consumer<SnippetFailure> report, Consumer<SnippetLibrary.Key> installAction) {
        var picker = new ServerSnippetDialog(owner, target, initial, library, context, report, installAction);
        try {
            picker.refresh();
            picker.dialog.setVisible(true);
            return picker.result;
        } finally {
            picker.dialog.dispose();
        }
    }

    /** Names the platform of the target session, so that the operator knows which values apply. */
    private void showPlatform() {
        platform.setVisible(false);
        try {
            var captured = context.capture();
            if (captured == null || captured.platform().status() == PlatformChoice.Status.NONE) return;
            platform.setText(captured.platform().text());
            platform.setVisible(true);
            captured.platform().report(log);
        } catch (SnippetFailure unavailable) {
            // Reviewing the snippet captures the session again and reports why it cannot be used.
        }
    }

    private void refresh() {
        var shell = (SnippetShell) shells.getSelectedItem();
        String previous = selectedId;
        snippets.removeAllItems();
        work("Reading snippets…", () -> library.list(shell), entries -> {
            showEntries(entries, previous);
            setStatus(entries.isEmpty() ? "No snippets are available in this category." : "");
        });
    }

    private void showEntries(List<SnippetLibrary.Entry> entries, String preferredId) {
        snippets.removeAllItems();
        SnippetLibrary.Entry preferred = null;
        for (var entry : entries) {
            snippets.addItem(entry);
            if (entry.issue() != null) report.accept(entry.issue());
            if (entry.key() != null && entry.key().id().equals(preferredId)) preferred = entry;
        }
        if (preferred != null) snippets.setSelectedItem(preferred);
    }

    private void update() {
        var entry = selected();
        boolean valid = entry != null && entry.issue() == null;
        if (entry != null && entry.key() != null) selectedId = entry.key().id();
        boolean requiresKey = valid && "public-key".equals(entry.type());
        chooseKey.setVisible(requiresKey);
        keyLabel.setVisible(requiresKey);
        keyLabel.setText(keyFile == null ? "Public key" : keyFile.getFileName().toString());
        source.setText(entry == null ? "" : entry.source() == SnippetLibrary.Source.BUILT_IN
                ? "Built-in" : "Local · " + entry.localFile());
        description.setText(entry == null ? "" : valid ? entry.description() : entry.issue().getMessage());
        description.setCaretPosition(0);
        shells.setEnabled(!busy);
        snippets.setEnabled(!busy);
        refresh.setEnabled(!busy);
        export.setEnabled(!busy);
        chooseKey.setEnabled(!busy);
        boolean ready = !busy && valid && (!requiresKey || keyFile != null);
        review.setEnabled(ready);
        install.setEnabled(!busy);
    }

    private void chooseKey() {
        var chooser = new ResizableFileChooser();
        chooser.setFileFilter(new FileNameExtensionFilter("OpenSSH public keys (*.pub)", "pub"));
        chooser.setAcceptAllFileFilterUsed(false);
        if (chooser.showOpenDialog(dialog) == JFileChooser.APPROVE_OPTION) {
            keyFile = chooser.getSelectedFile().toPath();
            update();
        }
    }

    private void export() {
        String keep = "Keep Existing";
        String replace = "Replace Existing";
        int choice = JOptionPane.showOptionDialog(dialog,
                "Copy all built-in templates and helpers to your local snippet library?\n"
                        + "Replace Existing overwrites local edits at those bundled file paths.",
                "Copy Built-in Snippets", JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE,
                null, new String[]{keep, replace, "Cancel"}, keep);
        if (choice != 0 && choice != 1) return;
        var existingFiles = choice == 0 ? SnippetLibrary.ExistingFiles.KEEP : SnippetLibrary.ExistingFiles.REPLACE;
        var shell = (SnippetShell) shells.getSelectedItem();
        String previous = selectedId;
        work("Copying built-in files…", () -> {
            var result = library.exportBuiltIns(existingFiles);
            try {
                return new CopyResult(result, library.list(shell), null);
            } catch (SnippetFailure failure) {
                return new CopyResult(result, List.of(), failure);
            }
        }, saved -> {
            showEntries(saved.entries(), previous);
            var result = saved.result();
            var message = new StringBuilder("Local snippets: ").append(result.directory())
                    .append("\nCopied ").append(result.copied().size());
            if (existingFiles == SnippetLibrary.ExistingFiles.REPLACE) {
                message.append(" · Replaced ").append(result.replaced().size());
            }
            message.append(" · Skipped ").append(result.skipped().size()).append(" existing files");
            if (!result.failures().isEmpty()) {
                result.failures().forEach(report);
                message.append("\nCopy problems (").append(result.failures().size()).append(") · ")
                        .append(result.failures().getFirst().getMessage());
            }
            if (saved.refreshFailure() != null) {
                report.accept(saved.refreshFailure());
                message.append("\n").append(saved.refreshFailure().getMessage());
            }
            setStatus(message.toString());
            status.setCaretPosition(0);
        });
    }

    private record CopyResult(SnippetLibrary.ExportResult result, List<SnippetLibrary.Entry> entries, SnippetFailure refreshFailure) {}

    private void review() {
        var entry = selected();
        if (entry == null || entry.issue() != null) return;
        final ServerSnippets.Context captured;
        try {
            captured = context.capture();
        } catch (SnippetFailure failure) {
            showFailure(failure);
            return;
        }
        Path publicKey = keyFile;
        work("Preparing snippet for review…", () -> {
            var template = library.load(entry.key());
            if (!template.type().equals(entry.type()) || !template.installSpec().equals(entry.installSpec())
                    || !Objects.equals(template.localFile(), entry.localFile())
                    || !template.name().equals(entry.name()) || !template.description().equals(entry.description())) {
                throw new SnippetFailure("SNIPPET_CHANGED", template.localFile(), 0, "Refresh to review the latest snippet metadata.");
            }
            String key = null;
            if ("public-key".equals(template.type())) {
                if (publicKey == null) throw new SnippetFailure("SNIPPET_KEY_REQUIRED", null, 0, "Choose an OpenSSH public-key file.");
                try {
                    key = SshEnrollmentKey.readPublicLine(publicKey);
                } catch (IOException failure) {
                    throw new SnippetFailure("SNIPPET_KEY_UNAVAILABLE", publicKey, 0, "Choose a readable OpenSSH public-key file.");
                }
            }
            return ServerSnippets.render(library, template, key, captured);
        }, rendered -> {
            result = rendered;
            dialog.dispose();
        });
    }

    private <T> void work(String message, Callable<T> operation, Consumer<T> completed) {
        if (busy) return;
        busy = true;
        setStatus(message);
        update();
        new SwingWorker<T, Void>() {
            @Override protected T doInBackground() throws Exception { return operation.call(); }

            @Override protected void done() {
                busy = false;
                if (!dialog.isDisplayable()) return;
                try {
                    completed.accept(get());
                } catch (ExecutionException failure) {
                    showFailure(failure.getCause() instanceof SnippetFailure snippet ? snippet
                            : new SnippetFailure("SNIPPET_UNAVAILABLE", null, 0, "Refresh the library and try again."));
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    showFailure(new SnippetFailure("SNIPPET_INTERRUPTED", null, 0, "Refresh the library and try again."));
                }
                update();
            }
        }.execute();
    }

    private void showFailure(SnippetFailure failure) {
        setStatus(failure.getMessage());
        report.accept(failure);
    }

    private void setStatus(String message) {
        status.setText(message);
        statusPane.setVisible(!message.isEmpty());
        dialog.getContentPane().revalidate();
    }

    private void updatePreview() {
        long generation = ++previewGeneration;
        var entry = selected();
        preview.setText("");
        if (entry == null || entry.key() == null || entry.issue() != null) return;
        new SwingWorker<SnippetLibrary.Template, Void>() {
            @Override protected SnippetLibrary.Template doInBackground() throws SnippetFailure {
                return library.load(entry.key());
            }

            @Override protected void done() {
                if (generation != previewGeneration || !dialog.isDisplayable()) return;
                try {
                    preview.setText(get().body());
                    preview.setCaretPosition(0);
                } catch (ExecutionException failure) {
                    showFailure(failure.getCause() instanceof SnippetFailure snippet ? snippet
                            : new SnippetFailure("SNIPPET_UNAVAILABLE", null, 0, "Refresh the library and try again."));
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    showFailure(new SnippetFailure("SNIPPET_INTERRUPTED", null, 0, "Refresh the library and try again."));
                }
            }
        }.execute();
    }

    private SnippetLibrary.Entry selected() { return (SnippetLibrary.Entry) snippets.getSelectedItem(); }

    private static JTextArea textArea(int rows) {
        var value = new JTextArea(rows, 45);
        value.setLineWrap(true);
        value.setWrapStyleWord(true);
        value.setOpaque(false);
        value.setEditable(false);
        value.setFocusable(false);
        return value;
    }

    private static JLabel label(String text, java.awt.Component field) {
        var label = plainLabel(text);
        label.setLabelFor(field);
        return label;
    }

    private static JLabel plainLabel(String text) {
        var label = new JLabel(text);
        label.putClientProperty("html.disable", true);
        return label;
    }
}
