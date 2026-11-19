package cz.auderis.audatty.app.gui.editor;

import cz.auderis.audatty.app.gui.dialog.ResizableFileChooser;
import cz.auderis.audatty.app.snippets.*;
import cz.auderis.audatty.ssh.SshEnrollmentKey;
import cz.auderis.audatty.terminal.core.SnippetInstallSignal;
import javax.swing.*;
import javax.swing.table.AbstractTableModel;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.nio.file.*;
import java.util.List;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.function.*;

/** Modeless so the operator can start, inspect and confirm from the chosen foreground shell. */
public final class SnippetInstallWizard {
    private final JDialog dialog;
    private final SnippetLibrary library;
    private final ServerSnippetDialog.ContextSource context;
    private final BooleanSupplier current;
    private final BiFunction<Consumer<SnippetInstallSignal>, Consumer<Boolean>, Runnable> observe;
    private final Consumer<SnippetFailure> report;
    private final JComboBox<SnippetShell> shell = new JComboBox<>(new SnippetShell[]{SnippetShell.BASH, SnippetShell.ZSH, SnippetShell.FISH});
    private final Entries model = new Entries();
    private final JTable table = new JTable(model);
    private final JTextArea preview = new JTextArea(14, 72);
    private final JTextArea progress = new JTextArea(14, 72);
    private final JTextArea launchText = new JTextArea(8, 72);
    private final JTextArea scriptText = new JTextArea(14, 72);
    private final JTabbedPane details = new JTabbedPane();
    private final JButton detect = new JButton("Detect foreground shell…");
    private final JButton prepare = new JButton("Prepare selection");
    private final JButton copy = new JButton("Copy launch command");
    private final JButton save = new JButton("Save script file…");
    private final JButton back = new JButton("Back");
    private final JButton key = new JButton("Choose .pub file…");
    private final JButton close = new JButton("Close");
    private final JLabel status = new JLabel(" ");
    private final javax.swing.Timer connectionTimer;
    private Path keyFile;
    private final SnippetLibrary.Key initial;
    private SnippetInstallBundle bundle;
    private String launchCommand;
    private SnippetInstallReview review;
    private Runnable release;
    private boolean busy;
    private boolean arming;
    private long lastReport;
    private boolean waitReported;

    public SnippetInstallWizard(JFrame owner, String target, SnippetLibrary.Key initial, SnippetLibrary library,
                                ServerSnippetDialog.ContextSource context, BooleanSupplier current,
                                BiFunction<Consumer<SnippetInstallSignal>, Consumer<Boolean>, Runnable> observe, Consumer<SnippetFailure> report) {
        this.library = library;
        this.context = context;
        this.current = current;
        this.observe = observe;
        this.report = report;
        this.initial = initial;
        dialog = new JDialog(owner, "Install server snippets", false);
        var root = new JPanel(new BorderLayout(8, 8));
        root.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        var top = new JPanel(new FlowLayout(FlowLayout.LEADING));
        var origin = new JLabel("SSH connection · " + target);
        origin.putClientProperty("html.disable", true);
        top.add(origin);
        top.add(new JLabel("Shell"));
        top.add(shell);
        top.add(detect);
        top.add(key);
        root.add(top, BorderLayout.NORTH);
        preview.setEditable(false);
        progress.setEditable(false);
        launchText.setEditable(false);
        scriptText.setEditable(false);
        details.addTab("Prepared contents", new JScrollPane(preview));
        details.addTab("Foreground review", new JScrollPane(progress));
        details.addTab("Launch command", new JScrollPane(launchText));
        details.addTab("Script file", new JScrollPane(scriptText));
        table.setPreferredScrollableViewportSize(new Dimension(760, 170));
        table.setFillsViewportHeight(true);
        table.setDefaultRenderer(String.class, new javax.swing.table.DefaultTableCellRenderer() {
            @Override public Component getTableCellRendererComponent(JTable t, Object value, boolean selected,
                    boolean focus, int row, int column) {
                putClientProperty("html.disable", true);
                return super.getTableCellRendererComponent(t, value, selected, focus, row, column);
            }
        });
        var split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, new JScrollPane(table), details);
        split.setResizeWeight(0.45);
        root.add(split, BorderLayout.CENTER);
        var bottom = new JPanel(new BorderLayout());
        status.putClientProperty("html.disable", true);
        bottom.add(status, BorderLayout.NORTH);
        var buttons = new JPanel(new FlowLayout(FlowLayout.TRAILING));
        for (var button : List.of(back, prepare, copy, save, close)) buttons.add(button);
        bottom.add(buttons, BorderLayout.SOUTH);
        root.add(bottom, BorderLayout.SOUTH);
        dialog.setContentPane(root);
        dialog.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        dialog.addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) { close(); }
            @Override public void windowClosed(WindowEvent e) { stopObserving(); }
        });
        if (initial != null && initial.shell() != SnippetShell.GENERIC) shell.setSelectedItem(initial.shell());
        shell.addActionListener(e -> refresh());
        detect.addActionListener(e -> detect());
        key.addActionListener(e -> {
            var chooser = new ResizableFileChooser();
            if (chooser.showOpenDialog(dialog) == JFileChooser.APPROVE_OPTION) keyFile = chooser.getSelectedFile().toPath();
        });
        prepare.addActionListener(e -> prepare());
        copy.addActionListener(e -> arm(() -> {
            try {
                Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(launchCommand), null);
                status.setText("Paste the command at the intended prompt, then start it. Shell history can retain the complete selection.");
            } catch (IllegalStateException unavailable) { problem("SNIPPET_CLIPBOARD_UNAVAILABLE", "Open the clipboard and try again, or save the script file."); }
        }));
        save.addActionListener(e -> save());
        back.addActionListener(e -> {
            if (!mayLeave()) return;
            stopObserving();
            bundle = null; review = null; launchCommand = null;
            preview.setText(""); progress.setText(""); launchText.setText(""); scriptText.setText("");
            details.setSelectedIndex(0);
            status.setText("Edit the selection and prepare a fresh run.");
            controls();
        });
        close.addActionListener(e -> close());
        connectionTimer = new javax.swing.Timer(500, e -> {
            if (current.getAsBoolean()) {
                if (release != null && !arming && !waitReported && (review == null || !review.finished() && !review.awaitingOperator())
                        && System.nanoTime() - lastReport >= java.util.concurrent.TimeUnit.SECONDS.toNanos(60)) {
                    waitReported = true;
                    problem("SNIPPET_INSTALL_REPORT_TIMEOUT",
                            "No installer report for 60 seconds. Check the foreground prompt and tmux passthrough. After the process exits, use Back or Close.");
                }
                return;
            }
            if (review != null && !review.finished()) { review.disconnected(); displayReport(); }
            stopObserving(); controls();
        });
        dialog.pack();
        dialog.setLocationRelativeTo(owner);
    }

    public JDialog dialog() { return dialog; }
    public void open() { dialog.setVisible(true); refresh(); connectionTimer.start(); }
    private void controls() {
        boolean live = current.getAsBoolean();
        boolean editing = bundle == null && !busy && !arming && live;
        shell.setEnabled(editing); key.setEnabled(editing); table.setEnabled(editing); detect.setEnabled(editing);
        prepare.setEnabled(editing);
        boolean canLaunch = bundle != null && !busy && !arming && live && !review.started();
        copy.setEnabled(canLaunch && launchCommand != null);
        save.setEnabled(canLaunch);
        back.setEnabled(bundle != null && !busy && live);
    }
    private void refresh() {
        var selected = (SnippetShell) shell.getSelectedItem();
        work(() -> {
            var entries = new ArrayList<>(library.list(selected));
            entries.addAll(library.list(SnippetShell.GENERIC));
            return entries;
        }, entries -> {
            entries.stream().map(SnippetLibrary.Entry::issue).filter(Objects::nonNull).forEach(report);
            model.load(entries, initial);
            launchCommand = null; launchText.setText(""); scriptText.setText("");
            preview.setText("Choose snippets and edit file destinations. The foreground terminal will show the effective account and changes before confirmation.");
            status.setText("Select a shell and any Generic snippets.");
        });
    }
    private void detect() {
        stopObserving();
        var token = UUID.randomUUID().toString().replace("-", "");
        try {
            String command = SnippetInstallBundle.discoveryCommand(token);
            startObserving(signal -> {
                if (!token.equals(signal.run()) || signal.sequence() != 1 || !(signal.detail() instanceof SnippetInstallSignal.Ready ready)) return;
                stopObserving();
                for (var candidate : SnippetShell.values()) {
                    if (candidate != SnippetShell.GENERIC && candidate.directory().equals(ready.shell())) shell.setSelectedItem(candidate);
                }
                progress.setText("Foreground account: " + ready.account() + "@" + ready.host() + "\nHome: " + ready.home()
                        + "\nDetected shell: " + ready.shell() + ("unknown".equals(ready.shell()) ? "\nSelect the shell for this installation." : ""));
                details.setSelectedIndex(1); controls();
            }, () -> {
                try {
                    Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(command), null);
                    status.setText("Read-only detection command copied. Start it at the intended prompt, or choose the shell manually.");
                } catch (IllegalStateException unavailable) { stopObserving(); problem("SNIPPET_CLIPBOARD_UNAVAILABLE", "Choose the shell manually or retry the clipboard."); }
            });
        } catch (SnippetFailure failure) { show(failure); }
    }
    private void prepare() {
        stopObserving();
        if (table.isEditing() && !table.getCellEditor().stopCellEditing()) return;
        var selected = model.rows.stream().filter(row -> row.selected).toList();
        if (selected.isEmpty()) { status.setText("Select at least one file or installer."); return; }
        final ServerSnippets.Context captured;
        try { captured = context.capture(); } catch (SnippetFailure failure) { show(failure); return; }
        var pub = keyFile;
        work(() -> {
            var items = new ArrayList<RenderedInstallItem>();
            for (var row : selected) {
                var template = library.load(row.entry.key());
                if (!template.installSpec().equals(row.entry.installSpec()) || !Objects.equals(template.localFile(), row.entry.localFile())
                        || !template.type().equals(row.entry.type()) || !template.name().equals(row.entry.name())
                        || !template.description().equals(row.entry.description())) {
                    throw new SnippetFailure("SNIPPET_CHANGED", template.sourcePath(), 0, "Reopen the wizard and review the updated snippet.");
                }
                String publicKey = null;
                if ("public-key".equals(template.type())) {
                    if (pub == null) throw new SnippetFailure("SNIPPET_KEY_REQUIRED", null, 0, "Choose an OpenSSH public-key file.");
                    try { publicKey = SshEnrollmentKey.readPublicLine(pub); }
                    catch (IOException invalid) { throw new SnippetFailure("SNIPPET_KEY_UNAVAILABLE", pub, 0, "Choose a readable OpenSSH public-key file."); }
                }
                items.add(ServerSnippets.renderForInstall(library, template, publicKey, captured,
                        Optional.of(row.path).filter(path -> !path.isEmpty())));
            }
            var prepared = SnippetInstallBundle.prepare(UUID.randomUUID(), items);
            int limit = cz.auderis.audatty.app.session.TerminalSessionCoordinator.maximumInputBytes();
            String command = prepared.script().length() > limit ? null : prepared.command();
            if (command != null && command.length() + 12 > limit) command = null;
            return new Prepared(prepared, items, command);
        }, prepared -> {
            bundle = prepared.bundle();
            launchCommand = prepared.command();
            launchText.setText(launchCommand == null ? "This command exceeds the terminal input limit. Use Save script file." : launchCommand);
            launchText.setCaretPosition(0);
            scriptText.setText(bundle.script()); scriptText.setCaretPosition(0);
            review = new SnippetInstallReview(bundle.run(), prepared.items().size());
            var text = new StringBuilder();
            int index = 0;
            for (var item : prepared.items()) text.append("Item ").append(++index).append(" · ").append(item.key().shell())
                    .append(" / ").append(item.key().id()).append(" · ").append(item.source()).append("\n")
                    .append(item.destination().map(path -> path + "\n").orElse("Installer to execute for inspection\n"))
                    .append(item.body()).append("\n\n");
            preview.setText(text.toString()); preview.setCaretPosition(0);
            progress.setText(""); details.setSelectedIndex(0);
            status.setText(launchCommand == null ? "The selection exceeds the terminal input limit. Review and save the script file."
                    : "Review the contents. A launch command can retain expanded values in shell history. A script file requires manual delivery.");
        });
    }
    private void arm(Runnable action) {
        if (!current.getAsBoolean() || bundle == null || arming) return;
        if (release != null) { action.run(); return; }
        startObserving(signal -> { if (review.accept(signal)) displayReport(); }, action);
    }
    private void startObserving(Consumer<SnippetInstallSignal> listener, Runnable action) {
        arming = true;
        lastReport = System.nanoTime(); waitReported = false;
        release = observe.apply(listener, ok -> {
            arming = false;
            if (ok && dialog.isDisplayable()) action.run();
            else {
                stopObserving();
                problem("SNIPPET_INSTALL_TARGET_UNAVAILABLE", "Verify the originating connection and detached tmux holds before trying again.");
            }
            controls();
        });
        if (release == null) {
            arming = false;
            problem("SNIPPET_INSTALL_BUSY", "Wait for pending input or another installation to finish, then try again.");
        }
        controls();
    }
    private void displayReport() {
        lastReport = System.nanoTime(); waitReported = false;
        progress.setText(review.text()); progress.setCaretPosition(0); details.setSelectedIndex(1);
        if (review.issue() != null) show(review.issue());
        if (review.confirmedEnd()) stopObserving();
        controls();
    }
    private void save() {
        var chooser = new ResizableFileChooser();
        chooser.setDialogTitle("Save installation script");
        chooser.setSelectedFile(new java.io.File("audatty-install-" + bundle.run().substring(0, 8) + ".sh"));
        if (chooser.showSaveDialog(dialog) != JFileChooser.APPROVE_OPTION) return;
        var path = chooser.getSelectedFile().toPath();
        var script = bundle.script();
        arm(() -> work(() -> {
            try {
                var attrs = path.getFileSystem().supportedFileAttributeViews().contains("posix")
                        ? new java.nio.file.attribute.FileAttribute<?>[]{java.nio.file.attribute.PosixFilePermissions.asFileAttribute(
                                java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"))}
                        : new java.nio.file.attribute.FileAttribute<?>[0];
                try (var channel = Files.newByteChannel(path, Set.of(StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE), attrs);
                     var out = java.nio.channels.Channels.newOutputStream(channel)) {
                    out.write(script.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                }
            } catch (IOException ex) { throw new SnippetFailure("SNIPPET_INSTALL_SAVE_FAILED", path, 0, "Choose a new writable file and save the complete script again."); }
            return path.getFileName();
        }, name -> status.setText("Saved " + name + ". Deliver it to the target, run it with sh in the intended profile, then remove your copy.")));
    }
    private boolean mayLeave() {
        return release == null || cz.auderis.audatty.app.gui.dialog.ResizableOptionPane.showConfirmDialog(dialog,
                "Has the installer exited or been cancelled in the terminal? Closing observation restores other terminal writers.",
                "Finish observing installation", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION;
    }
    private void close() { if (mayLeave()) { stopObserving(); dialog.dispose(); } }
    private void stopObserving() {
        arming = false;
        if (release != null) { release.run(); release = null; }
        if (!dialog.isDisplayable() || !current.getAsBoolean()) connectionTimer.stop();
    }
    private <T> void work(Callable<T> operation, Consumer<T> done) {
        busy = true; controls();
        new SwingWorker<T, Void>() {
            @Override protected T doInBackground() throws Exception { return operation.call(); }
            @Override protected void done() {
                busy = false;
                if (!dialog.isDisplayable()) return;
                try { if (current.getAsBoolean()) done.accept(get()); }
                catch (java.util.concurrent.ExecutionException ex) {
                    if (ex.getCause() instanceof SnippetFailure failure) show(failure);
                    else problem("SNIPPET_INSTALL_UNAVAILABLE", "Reopen the installer and try again.");
                } catch (InterruptedException ex) { Thread.currentThread().interrupt(); problem("SNIPPET_INSTALL_INTERRUPTED", "Reopen the installer and try again."); }
                controls();
            }
        }.execute();
    }
    private void problem(String reason, String recovery) { show(new SnippetFailure(reason, null, 0, recovery)); }
    private void show(SnippetFailure failure) { report.accept(failure); status.setText(failure.getMessage()); }
    private record Prepared(SnippetInstallBundle bundle, List<RenderedInstallItem> items, String command) {
        @Override public String toString() { return "Prepared " + items.size() + " snippets"; }
    }
    private static final class Row {
        final SnippetLibrary.Entry entry;
        boolean selected;
        String path;
        Row(SnippetLibrary.Entry entry, SnippetLibrary.Key initial) {
            this.entry = entry; this.selected = entry.key().equals(initial); this.path = entry.installSpec().suggestedPath().orElse("");
        }
    }
    private static final class Entries extends AbstractTableModel {
        final List<Row> rows = new ArrayList<>();
        private final String[] titles = {"Install", "Shell", "Snippet", "Source", "Destination"};
        void load(List<SnippetLibrary.Entry> data, SnippetLibrary.Key initial) {
            rows.clear();
            data.stream().filter(e -> e.issue() == null && e.installSpec().kind() != SnippetInstallSpec.Kind.MANUAL_ONLY)
                    .forEach(e -> rows.add(new Row(e, initial)));
            fireTableDataChanged();
        }
        public int getColumnCount() { return titles.length; }
        public String getColumnName(int col) { return titles[col]; }
        public Class<?> getColumnClass(int col) { return col == 0 ? Boolean.class : String.class; }
        public int getRowCount() { return rows.size(); }
        public Object getValueAt(int i, int col) {
            var r = rows.get(i);
            return switch (col) { case 0 -> r.selected; case 1 -> r.entry.key().shell().toString(); case 2 -> r.entry.name();
                case 3 -> r.entry.source().toString(); default -> r.path; };
        }
        public boolean isCellEditable(int i, int col) { return col == 0 || col == 4 && rows.get(i).entry.installSpec().kind() == SnippetInstallSpec.Kind.FILE; }
        public void setValueAt(Object v, int i, int col) {
            if (col == 0) rows.get(i).selected = Boolean.TRUE.equals(v); else if (col == 4) rows.get(i).path = v.toString();
            fireTableCellUpdated(i, col);
        }
    }
}
