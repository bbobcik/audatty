package cz.auderis.audatty.app.gui.editor;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.gui.dialog.ResizableFileChooser;
import cz.auderis.audatty.app.session.*;
import cz.auderis.audatty.app.snippets.*;
import cz.auderis.audatty.terminal.core.SnippetInstallSignal;
import javax.swing.*;
import javax.swing.table.AbstractTableModel;
import java.awt.*;
import java.awt.event.*;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.function.*;

/** Modeless for the workspace; its capability blocks only the originating session. */
public final class SnippetInstallWizard {
    private final JDialog dialog;
    private final SnippetLibrary library;
    private final ServerSnippetDialog.ContextSource context;
    private final Consumer<SnippetFailure> report;
    private final SnippetInstallWorkflow workflow;
    private final JComboBox<SnippetShell> shell = new JComboBox<>(SnippetShell.values());
    private final Entries entries = new Entries();
    private final JTable selection = new JTable(entries);
    private final SnippetMigrationTable migrations = new SnippetMigrationTable();
    private final JTable migration = new JTable(migrations);
    private final JTextArea source = text("Prepared snippet source");
    private final JTextArea changes = text("Reviewed target changes");
    private final JTabbedPane details = new JTabbedPane();
    private final JLabel identity = label("Foreground account not detected.");
    private final JLabel status = label("Choose snippets, then prepare and inspect.");
    private final JCheckBox prompt = new JCheckBox("I checked that the foreground shell is at a ready prompt");
    private final JCheckBox account = new JCheckBox("I checked the reported foreground identity for custom inspection");
    private final JButton detect = new JButton("Detect"), prepare = new JButton("Prepare selection"), inspect = new JButton("Inspect"),
            apply = new JButton("Apply reviewed plan"), edit = new JButton("Edit selection"), save = new JButton("Save script file…"), key = new JButton("Choose .pub file…");
    private final javax.swing.Timer timer;
    private final SnippetLibrary.Key initial;
    private Path keyFile;
    private boolean busy, closed, migrationDirty, loadingMigrations;
    private long operation;
    private SnippetFailure lastIssue;
    private SnippetInstallPlan displayedPlan;

    public SnippetInstallWizard(JFrame owner, String target, SnippetLibrary.Key initial, SnippetLibrary library,
                               ServerSnippetDialog.ContextSource context,
                               Function<Consumer<SnippetInstallSignal>, Optional<SnippetInstallSession>> acquire,
                               Consumer<SnippetFailure> report) {
        this.library = library; this.context = context; this.report = report; this.initial = initial;
        dialog = new JDialog(owner, "Install server snippets", false);
        var session = acquire.apply(this::receive).orElseThrow(() -> new IllegalStateException("Snippet session unavailable"));
        workflow = new SnippetInstallWorkflow(session, Clock.systemUTC(), snapshot -> onEdt(() -> display(snapshot)));
        try {
            var root = new JPanel(new BorderLayout(8, 8)); root.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
            var top = new JPanel(); top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
            top.add(label("SSH connection · " + target)); top.add(identity);
            top.add(label("Input blocked by the snippet wizard · Other sessions remain available"));
            var choices = new JPanel(new FlowLayout(FlowLayout.LEADING));
            choices.add(new JLabel("Shell")); choices.add(shell); choices.add(detect); choices.add(key); top.add(choices);
            root.add(top, BorderLayout.NORTH);
            configure(selection, "Snippet selection", new int[]{55, 65, 230, 90, 350});
            configure(migration, "Legacy migration choices", new int[]{150, 270, 45, 230, 60, 180, 95, 250});
            details.addTab("Prepared contents", new JScrollPane(source)); details.addTab("Foreground review", new JScrollPane(changes));
            details.addTab("Legacy migration", new JScrollPane(migration));
            var split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, new JScrollPane(selection), details);
            split.setResizeWeight(.32); split.setDividerLocation(180); root.add(split);
            var bottom = new JPanel(); bottom.setLayout(new BoxLayout(bottom, BoxLayout.Y_AXIS));
            bottom.add(prompt); bottom.add(account); bottom.add(status);
            var buttons = new JPanel(new FlowLayout(FlowLayout.TRAILING)); var close = new JButton("Close");
            for (var button : List.of(edit, prepare, inspect, apply, save, close)) buttons.add(button);
            bottom.add(buttons); root.add(bottom, BorderLayout.SOUTH);
            dialog.setContentPane(root); dialog.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
            HelpSurfaces.attach(dialog, "snippets.install");
            dialog.addWindowListener(new WindowAdapter() {
                @Override public void windowClosing(WindowEvent e) { close(); }
                @Override public void windowClosed(WindowEvent e) { close(); }
            });
            if (initial != null) shell.setSelectedItem(initial.shell());
            shell.addActionListener(e -> refresh()); key.addActionListener(e -> chooseKey()); prepare.addActionListener(e -> prepare());
            detect.addActionListener(e -> { account.setSelected(false); dispatch(ack -> workflow.detect(ack)); }); inspect.addActionListener(e -> inspect());
            apply.addActionListener(e -> dispatch(ack -> workflow.apply(ack)));
            edit.addActionListener(e -> { operation++; workflow.edit(); displayedPlan = null; loadMigrations(null); changes.setText(""); source.setText(""); });
            save.addActionListener(e -> save()); close.addActionListener(e -> close());
            prompt.addActionListener(e -> controls(workflow.snapshot())); account.addActionListener(e -> controls(workflow.snapshot()));
            migrations.addTableModelListener(e -> {
                if (loadingMigrations) return;
                migrationDirty = true;
                var request = workflow.snapshot().request();
                if (request != null) workflow.prepare(new SnippetInstallRequest(request.items(), migrations.choices()));
            });
            timer = new javax.swing.Timer(500, e -> workflow.tick());
            dialog.setMinimumSize(new Dimension(850, 560)); dialog.setSize(1120, 780); dialog.setLocationRelativeTo(owner);
        } catch (RuntimeException failure) { workflow.close(); dialog.dispose(); throw failure; }
    }
    public JDialog dialog() { return dialog; }
    public void open() { dialog.setVisible(true); refresh(); timer.start(); }
    private void receive(SnippetInstallSignal signal) { onEdt(() -> { if (!closed) workflow.accept(signal); }); }
    private void chooseKey() {
        var chooser = new ResizableFileChooser();
        if (chooser.showOpenDialog(dialog) == JFileChooser.APPROVE_OPTION) keyFile = chooser.getSelectedFile().toPath();
    }
    private void refresh() {
        if (closed) return;
        var selected = (SnippetShell) shell.getSelectedItem();
        work(() -> { var list = new ArrayList<>(library.list(selected)); if (selected != SnippetShell.GENERIC) list.addAll(library.list(SnippetShell.GENERIC)); return list; },
                data -> { data.stream().map(SnippetLibrary.Entry::issue).filter(Objects::nonNull).forEach(report); entries.load(data, initial); });
    }
    private void prepare() {
        if (selection.isEditing() && !selection.getCellEditor().stopCellEditing()) return;
        var selected = entries.rows.stream().filter(r -> r.selected).map(r -> new SnippetInstallPreparation.Selection(r.entry,
                Optional.of(r.path).filter(p -> !p.isBlank()))).toList();
        if (selected.isEmpty()) { status.setText("Select at least one snippet."); return; }
        try {
            var captured = context.capture(); var pub = keyFile;
            work(() -> SnippetInstallPreparation.capture(library, selected, pub, captured), request -> {
                workflow.prepare(request); displayedPlan = null; loadMigrations(null); migrationDirty = false;
                var text = new StringBuilder();
                for (var item : request.items()) text.append(item.key().shell()).append(" / ").append(item.key().id()).append(" · ")
                        .append(item.provenance()).append('\n').append(item.destination().orElse("Installer inspection code")).append('\n').append(item.body()).append("\n\n");
                source.setText(text.toString()); source.setCaretPosition(0); details.setSelectedIndex(0);
            });
        } catch (SnippetFailure failure) { show(failure); }
    }
    private void inspect() {
        if (migration.isEditing() && !migration.getCellEditor().stopCellEditing()) return;
        var snapshot = workflow.snapshot(); if (snapshot.request() == null) return;
        boolean custom = snapshot.request().items().stream().anyMatch(RenderedInstallItem::requiresForegroundDiscovery);
        if (custom && (!account.isSelected() || snapshot.discovered() == null)) { status.setText("Detect and check the foreground identity before executing custom inspection code."); return; }
        if (migrationDirty) workflow.prepare(new SnippetInstallRequest(snapshot.request().items(), migrations.choices()));
        dispatch(ack -> workflow.inspect(ack));
    }
    private void display(SnippetInstallWorkflow.Snapshot snapshot) {
        if (closed) return;
        var review = snapshot.review();
        var reported = review == null || review.context() == null ? snapshot.discovered() : review.context();
        if (reported != null) identity.setText("Foreground · " + reported.account() + "@" + reported.host() + " · " + reported.shell()
                + " · Home " + reported.home() + " · Directory " + reported.cwd() + " · Startup root " + reported.startupRoot());
        if (review != null) {
            var text = new StringBuilder();
            for (var effect : review.effects()) text.append(effect.path()).append('\n').append("  ").append(effect.action()).append(" · ").append(effect.summary()).append('\n');
            if (review.plan() != null) {
                for (var record : review.plan().manifest().records()) if (record.kind() == SnippetInstallPlan.RecordKind.VALIDATION) text.append("Validation · ")
                        .append(record.fields().get("path")).append(" · ").append("NOT_CHECKED".equals(record.fields().get("status")) ? "Not checked" : record.fields().get("status"))
                        .append(" · ").append(record.fields().get("reason").replace('_', ' ')).append('\n');
                text.append("Review expires at ").append(review.plan().deadline()).append('\n');
                if (displayedPlan != review.plan()) { displayedPlan = review.plan(); loadMigrations(displayedPlan); migrationDirty = false; details.setSelectedIndex(1); }
            }
            review.outcomes().forEach(outcome -> text.append(outcome).append('\n')); changes.setText(text.toString());
        }
        status.setText(switch (snapshot.state()) {
            case EDITING -> "Choose snippets, then prepare the selection.";
            case PREPARED -> migrationDirty ? "Migration choices changed. Inspect again before Apply." : "Review the prepared contents, then Inspect. Commands can remain in shell history.";
            case DISCOVERING -> "Detecting the foreground account…"; case INSPECTING -> "Inspecting and staging the exact plan…";
            case REVIEWED -> migrationDirty ? "Migration choices changed. Inspect again before Apply." : "Review target changes and migrations, then Apply reviewed plan.";
            case APPLYING -> "Applying the reviewed plan…"; case FINISHED -> "Installation completed. Start the applicable shell or application to activate it.";
            case EXPIRED -> "The review expired. Inspect again."; case FAILED -> "Installation stopped. Check the target prompt and inspect again."; case CLOSED -> "Closed";
        });
        if (review != null && review.warning()) show(new SnippetFailure("SNIPPET_INSTALL_REPORT_TIMEOUT", null, 0,
                "No installer report for 60 seconds. Check the target prompt and tmux passthrough. Close and reopen after the process exits."));
        if (snapshot.issue() != null) show(snapshot.issue()); controls(snapshot);
    }
    private void controls(SnippetInstallWorkflow.Snapshot snapshot) {
        boolean editing = !busy && snapshot.state() == SnippetInstallWorkflow.State.EDITING;
        shell.setEnabled(editing); selection.setEnabled(editing); key.setEnabled(editing); prepare.setEnabled(editing);
        boolean running = switch (snapshot.state()) { case DISCOVERING, INSPECTING, APPLYING -> true; default -> false; };
        boolean promptReady = snapshot.prompt() == SnippetInstallSession.PromptReadiness.READY || snapshot.prompt() == SnippetInstallSession.PromptReadiness.UNKNOWN && prompt.isSelected();
        prompt.setVisible(snapshot.prompt() == SnippetInstallSession.PromptReadiness.UNKNOWN);
        detect.setEnabled(!busy && !running && promptReady && snapshot.state() != SnippetInstallWorkflow.State.CLOSED);
        inspect.setEnabled(!busy && snapshot.canInspect() && promptReady); apply.setEnabled(!busy && snapshot.canApply() && !migrationDirty && promptReady);
        edit.setEnabled(!busy && !running && snapshot.request() != null); save.setEnabled(!busy && !running && snapshot.request() != null);
        migration.setEnabled(!running && !busy && displayedPlan != null && (snapshot.state() == SnippetInstallWorkflow.State.REVIEWED || snapshot.state() == SnippetInstallWorkflow.State.PREPARED));
        account.setVisible(snapshot.request() != null && snapshot.request().items().stream().anyMatch(RenderedInstallItem::requiresForegroundDiscovery));
    }
    private void save() {
        var chooser = new ResizableFileChooser(); chooser.setDialogTitle("Save installation script"); chooser.setSelectedFile(new java.io.File("audatty-install.sh"));
        if (chooser.showSaveDialog(dialog) == JFileChooser.APPROVE_OPTION) action(() -> {
            workflow.saveScript(chooser.getSelectedFile().toPath());
            status.setText("Saved. Close the wizard to restore input, deliver the script, run it with sh, then remove it. Migration choices require wizard Apply.");
        });
    }
    private void close() {
        if (closed) return;
        var state = workflow.snapshot().state();
        if (state == SnippetInstallWorkflow.State.INSPECTING || state == SnippetInstallWorkflow.State.APPLYING)
            show(new SnippetFailure("SNIPPET_INSTALL_UNCONFIRMED", null, 0, "The wizard closed before trusted completion. Check the target prompt and inspect again."));
        closed = true; operation++; timer.stop(); workflow.close(); dialog.dispose();
    }
    private void loadMigrations(SnippetInstallPlan plan) { loadingMigrations = true; try { migrations.load(plan); } finally { loadingMigrations = false; } }
    private void action(Action action) { try { action.run(); } catch (SnippetFailure failure) { show(failure); } }
    private void dispatch(Dispatch action) {
        boolean acknowledged = prompt.isSelected(); prompt.setSelected(false);
        action(() -> action.run(acknowledged)); controls(workflow.snapshot());
    }
    private void show(SnippetFailure failure) { if (lastIssue == null || !lastIssue.reason().equals(failure.reason())) { report.accept(failure); lastIssue = failure; } status.setText(failure.getMessage()); }
    private <T> void work(Callable<T> operation, Consumer<T> done) {
        long generation = ++this.operation; busy = true; controls(workflow.snapshot());
        new SwingWorker<T, Void>() {
            protected T doInBackground() throws Exception { return operation.call(); }
            protected void done() {
                if (closed || generation != SnippetInstallWizard.this.operation) return;
                busy = false;
                try { done.accept(get()); }
                catch (java.util.concurrent.ExecutionException failure) { show(failure.getCause() instanceof SnippetFailure problem ? problem : new SnippetFailure("SNIPPET_INSTALL_UNAVAILABLE", null, 0, "Reopen the installer and try again.")); }
                catch (InterruptedException failure) { Thread.currentThread().interrupt(); }
                controls(workflow.snapshot());
            }
        }.execute();
    }
    private static void onEdt(Runnable action) { if (SwingUtilities.isEventDispatchThread()) action.run(); else SwingUtilities.invokeLater(action); }
    private static JLabel label(String text) { var label = new JLabel(text); label.putClientProperty("html.disable", true); return label; }
    private static JTextArea text(String name) { var area = new JTextArea(14, 72); area.setEditable(false); area.getAccessibleContext().setAccessibleName(name); area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12)); return area; }
    private static void configure(JTable table, String name, int[] widths) {
        table.getAccessibleContext().setAccessibleName(name); table.setFillsViewportHeight(true); table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        for (int i = 0; i < widths.length; i++) table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        table.setDefaultRenderer(String.class, new javax.swing.table.DefaultTableCellRenderer() {
            public Component getTableCellRendererComponent(JTable t, Object value, boolean selected, boolean focus, int row, int col) {
                putClientProperty("html.disable", true); return super.getTableCellRendererComponent(t, value, selected, focus, row, col);
            }
        });
    }
    @FunctionalInterface private interface Action { void run() throws SnippetFailure; }
    @FunctionalInterface private interface Dispatch { void run(boolean acknowledged) throws SnippetFailure; }
    private static final class Row {
        final SnippetLibrary.Entry entry; boolean selected; String path;
        Row(SnippetLibrary.Entry entry, SnippetLibrary.Key initial) { this.entry = entry; selected = entry.key().equals(initial); path = entry.installSpec().suggestedPath().orElse(""); }
    }
    private static final class Entries extends AbstractTableModel {
        final List<Row> rows = new ArrayList<>(); private static final String[] COLUMNS = {"Install", "Shell", "Snippet", "Source", "Destination"};
        void load(List<SnippetLibrary.Entry> entries, SnippetLibrary.Key initial) { rows.clear(); entries.stream().filter(e -> e.issue() == null && e.installSpec().kind() != SnippetInstallSpec.Kind.MANUAL_ONLY).forEach(e -> rows.add(new Row(e, initial))); fireTableDataChanged(); }
        public int getColumnCount() { return COLUMNS.length; } public int getRowCount() { return rows.size(); }
        public String getColumnName(int col) { return COLUMNS[col]; } public Class<?> getColumnClass(int col) { return col == 0 ? Boolean.class : String.class; }
        public Object getValueAt(int index, int col) { var r = rows.get(index); return switch (col) { case 0 -> r.selected; case 1 -> r.entry.key().shell().toString(); case 2 -> r.entry.name(); case 3 -> r.entry.source().toString(); default -> r.path; }; }
        public boolean isCellEditable(int index, int col) { return col == 0 || col == 4 && rows.get(index).entry.installSpec().kind() == SnippetInstallSpec.Kind.FILE; }
        public void setValueAt(Object value, int index, int col) { if (col == 0) rows.get(index).selected = Boolean.TRUE.equals(value); else rows.get(index).path = value.toString(); fireTableCellUpdated(index, col); }
    }
}
