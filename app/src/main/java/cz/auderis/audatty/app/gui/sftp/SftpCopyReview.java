package cz.auderis.audatty.app.gui.sftp;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;

import cz.auderis.audatty.ssh.SftpCopyJob;
import cz.auderis.audatty.ssh.SftpCopyPlan;
import cz.auderis.audatty.ssh.SftpTransferService;
import lombok.extern.slf4j.Slf4j;
import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.Window;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Executor;

import static cz.auderis.audatty.ssh.SftpCopyJob.Decision;
import static cz.auderis.audatty.ssh.SftpCopyPlan.Disposition;

@Slf4j
final class SftpCopyReview {
    private static final int ALIGNMENT_LOOKAHEAD = 24;
    private final SftpTransferService service;
    private final Executor worker;

    SftpCopyReview(SftpTransferService service, Executor worker) {
        this.service = service;
        this.worker = worker;
    }

    Optional<Map<Integer, SftpCopyJob.Approval>> show(Window owner, SftpCopyPlan plan,
                                                      String source, String destination) {
        var dialog = new JDialog(owner, "Review SFTP Copy", Dialog.ModalityType.DOCUMENT_MODAL);
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        var choices = new Choices(plan);
        var content = new JPanel(new MigLayout("insets 12, fill", "[grow,fill]", "[][][][grow,fill][][]"));
        content.add(plain("From  " + source + "  ·  " + plan.sourceDirectory().path()), "wmin 0, wrap");
        content.add(plain("To       " + destination + "  ·  " + plan.destinationDirectory().path()), "wmin 0, wrap");
        long files = plan.items().stream()
                .filter(item -> item.kind() == cz.auderis.audatty.ssh.SftpFileEntry.Kind.REGULAR).count();
        long bytes = plan.items().stream().mapToLong(item -> Math.max(0, item.size())).sum();
        String access = switch (plan.destinationAccess()) {
            case POSIX -> "Preserves destination POSIX access attributes and any available ACL on replacement.";
            case ACL -> "Preserves destination owner and access ACL on replacement.";
            case VOLUME -> "New files use the destination volume's access policy.";
        };
        content.add(plain(plan.items().size() + " items · " + files + " files · " + bytes + " known bytes"), "wrap");
        var table = new JTable(choices);
        table.getAccessibleContext().setAccessibleName("Files to copy");
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setFillsViewportHeight(true);
        table.getColumnModel().getColumn(0).setPreferredWidth(320);
        table.getColumnModel().getColumn(1).setPreferredWidth(160);
        table.getColumnModel().getColumn(1).setCellEditor(new DefaultCellEditor(new JComboBox<>(Decision.values())));
        table.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
            @Override protected void setValue(Object value) {
                putClientProperty("html.disable", true);
                super.setValue(value instanceof Decision choice ? choiceLabel(choice) : value);
            }
        });
        content.add(new JScrollPane(table), "wmin 0, hmin 90, wrap");
        var compare = new JButton("Compare with destination");
        var status = plain(access);
        compare.setEnabled(false);
        table.getSelectionModel().addListSelectionListener(ignored -> {
            int row = table.getSelectedRow();
            compare.setEnabled(row >= 0 && choices.isCellEditable(row, 1));
        });
        compare.addActionListener(ignored -> {
            int row = table.getSelectedRow();
            if (row < 0 || !choices.isCellEditable(row, 1)) return;
            var item = plan.items().get(row);
            compare.setEnabled(false);
            status.setText("Reading files to compare…");
            worker.execute(() -> {
                SftpCopyPlan.Comparison result;
                try {
                    result = service.compareCopyItem(plan, item.id());
                } catch (IOException failure) {
                    result = SftpCopyPlan.Comparison.unavailable(SftpCopyPlan.Reason.UNAVAILABLE);
                }
                var comparison = result;
                SwingUtilities.invokeLater(() -> {
                    if (!dialog.isDisplayable()) return;
                    compare.setEnabled(table.getSelectedRow() == row);
                    if (comparison.reason() != null) {
                        status.setText(OperationDiagnostics.report(log, "Compare SFTP files",
                                comparison.reason().name(), SftpCopyMessages.advice(comparison.reason())));
                    } else {
                        status.setText(access);
                        choices.proofs.put(item.id(), comparison.proof());
                        showDiff(dialog, item.relativePath(), comparison);
                    }
                });
            });
        });
        var accept = new JButton("Queue Copy");
        var cancel = new JButton("Cancel");
        boolean[] accepted = {false};
        accept.addActionListener(ignored -> {
            if (table.isEditing()) table.getCellEditor().stopCellEditing();
            accepted[0] = true;
            dialog.dispose();
        });
        cancel.addActionListener(ignored -> dialog.dispose());
        content.add(status, "wmin 0, wrap");
        content.add(compare, "split 3");
        content.add(accept, "gap push");
        content.add(cancel);
        dialog.getRootPane().setDefaultButton(accept);
        dialog.setContentPane(content);
        HelpSurfaces.attach(dialog, "files.copy-review");
        content.setPreferredSize(new Dimension(760, 410));
        dialog.pack();
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
        return accepted[0] ? Optional.of(choices.approvals()) : Optional.empty();
    }

    private static JLabel plain(String text) {
        var label = new JLabel(text);
        label.putClientProperty("html.disable", true);
        label.setToolTipText(text);
        return label;
    }

    private static String choiceLabel(Decision decision) {
        return switch (decision) {
            case SKIP -> "Skip";
            case REPLACE -> "Replace";
            case KEEP_BOTH -> "Keep both";
        };
    }

    private static void showDiff(Window owner, String name, SftpCopyPlan.Comparison comparison) {
        var dialog = new JDialog(owner, "SFTP File Comparison", Dialog.ModalityType.DOCUMENT_MODAL);
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        var text = new JTextArea("− Destination   + Source   ·   " + name + "\n\n"
                + diff(comparison.destinationText(), comparison.sourceText()));
        text.setEditable(false);
        text.setFont(new java.awt.Font(java.awt.Font.MONOSPACED, java.awt.Font.PLAIN, 13));
        text.setCaretPosition(0);
        var scroll = new JScrollPane(text);
        scroll.setPreferredSize(new Dimension(800, 500));
        dialog.setContentPane(scroll);
        HelpSurfaces.attach(dialog, "files.copy-review");
        dialog.pack();
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
    }

    static String diff(String oldText, String newText) {
        String[] oldLines = oldText.split("\\R", -1);
        String[] newLines = newText.split("\\R", -1);
        StringBuilder diff = new StringBuilder();
        int old = 0;
        int next = 0;
        while (old < oldLines.length && next < newLines.length) {
            if (Objects.equals(oldLines[old], newLines[next])) {
                diff.append("  ").append(oldLines[old++]).append('\n');
                next++;
            } else {
                int insertion = offset(newLines, next, oldLines[old]);
                int deletion = offset(oldLines, old, newLines[next]);
                if (insertion > 0 && (deletion < 0 || insertion <= deletion)) {
                    for (int count = 0; count < insertion; count++) diff.append("+ ").append(newLines[next++]).append('\n');
                } else if (deletion > 0) {
                    for (int count = 0; count < deletion; count++) diff.append("− ").append(oldLines[old++]).append('\n');
                } else {
                    diff.append("− ").append(oldLines[old++]).append('\n');
                    diff.append("+ ").append(newLines[next++]).append('\n');
                }
            }
        }
        while (old < oldLines.length) diff.append("− ").append(oldLines[old++]).append('\n');
        while (next < newLines.length) diff.append("+ ").append(newLines[next++]).append('\n');
        return diff.toString();
    }

    private static int offset(String[] lines, int start, String expected) {
        for (int step = 1; step <= ALIGNMENT_LOOKAHEAD && start + step < lines.length; step++) {
            if (lines[start + step].equals(expected)) return step;
        }
        return -1;
    }

    @SuppressWarnings("serial")
    static final class Choices extends AbstractTableModel {
        private final SftpCopyPlan plan;
        private final Map<Integer, Decision> decisions = new HashMap<>();
        private final Map<Integer, SftpCopyPlan.Proof> proofs = new HashMap<>();

        Choices(SftpCopyPlan plan) { this.plan = plan; }

        @Override public int getRowCount() { return plan.items().size(); }
        @Override public int getColumnCount() { return 2; }
        @Override public String getColumnName(int column) { return column == 0 ? "Item" : "Action"; }
        @Override public boolean isCellEditable(int row, int column) {
            return column == 1 && plan.items().get(row).disposition() == Disposition.CONFLICT;
        }

        @Override public Object getValueAt(int row, int column) {
            var item = plan.items().get(row);
            if (column == 0) return item.relativePath();
            return switch (item.disposition()) {
                case CONFLICT -> decisions.getOrDefault(item.id(), Decision.SKIP);
                case MERGE_DIRECTORY -> "Merge directory";
                case CREATE -> item.kind() == cz.auderis.audatty.ssh.SftpFileEntry.Kind.DIRECTORY ? "Create directory" : "Copy";
                case SKIP -> SftpCopyMessages.advice(item.reason());
            };
        }

        @Override public void setValueAt(Object value, int row, int column) {
            if (isCellEditable(row, column) && value instanceof Decision decision) {
                decisions.put(plan.items().get(row).id(), decision);
                fireTableCellUpdated(row, column);
            }
        }

        Map<Integer, SftpCopyJob.Approval> approvals() {
            var result = new HashMap<Integer, SftpCopyJob.Approval>();
            decisions.forEach((id, choice) -> result.put(id, new SftpCopyJob.Approval(choice, proofs.get(id))));
            return Map.copyOf(result);
        }
    }
}
