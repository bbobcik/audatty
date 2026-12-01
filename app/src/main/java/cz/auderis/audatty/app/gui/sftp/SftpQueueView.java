package cz.auderis.audatty.app.gui.sftp;

import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import java.awt.Component;
import java.awt.Window;
import java.util.HashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;

final class SftpQueueView {
    final JPanel panel = new JPanel(new MigLayout("insets 0, fillx", "[grow,fill][][][]", "[]"));
    private final DefaultListModel<SftpCopyQueue.Entry> model = new DefaultListModel<>();
    private final JList<SftpCopyQueue.Entry> jobs = new JList<>(model);
    private final JButton cancel = new JButton("Cancel job");
    private final JButton retry = new JButton("Retry items");
    private final JButton details = new JButton("Details");
    private final SftpCopyQueue queue;

    SftpQueueView(Supplier<Window> owner, SftpCopyQueue queue, Consumer<SftpCopyQueue.Entry> retryJob) {
        this.queue = queue;
        jobs.getAccessibleContext().setAccessibleName("SFTP transfer queue");
        jobs.setVisibleRowCount(3);
        jobs.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        jobs.setCellRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                                    boolean selected, boolean focused) {
                var label = (JLabel) super.getListCellRendererComponent(list, value, index, selected, focused);
                label.putClientProperty("html.disable", true);
                if (value instanceof SftpCopyQueue.Entry entry) label.setText(summary(entry));
                return label;
            }
        });
        jobs.addListSelectionListener(event -> refreshButtons());
        cancel.addActionListener(event -> {
            var entry = jobs.getSelectedValue();
            if (entry != null) queue.cancel(entry.id);
        });
        retry.addActionListener(event -> {
            var entry = jobs.getSelectedValue();
            if (entry != null) retryJob.accept(entry);
        });
        details.addActionListener(event -> {
            var entry = jobs.getSelectedValue();
            if (entry != null) details(owner.get(), entry);
        });
        panel.add(new JScrollPane(jobs), "growx, wmin 0");
        panel.add(cancel);
        panel.add(retry);
        panel.add(details);
        panel.setVisible(false);
        refreshButtons();
    }

    void refresh() {
        var entries = queue.entries();
        panel.setVisible(!entries.isEmpty());
        int previous = model.size();
        for (int index = previous; index < entries.size(); index++) model.addElement(entries.get(index));
        if (jobs.isSelectionEmpty() && !entries.isEmpty()) jobs.setSelectedIndex(0);
        jobs.repaint();
        refreshButtons();
    }

    private void refreshButtons() {
        var entry = jobs.getSelectedValue();
        cancel.setEnabled(entry != null && entry.result == null);
        retry.setEnabled(entry != null && !entry.incomplete().isEmpty() && entry.target.current().getAsBoolean());
        details.setEnabled(entry != null && entry.result != null);
    }

    private static String summary(SftpCopyQueue.Entry entry) {
        return "#" + entry.id + "  " + entry.target.source() + " → " + entry.target.destination() + "   " + status(entry);
    }

    private static String status(SftpCopyQueue.Entry entry) {
        if (entry.result != null) {
            var items = entry.result.items();
            long copied = items.stream().filter(item -> item.status() == cz.auderis.audatty.ssh.SftpCopyJob.Status.COPIED).count();
            int remaining = entry.incomplete().size();
            return copied + " copied · " + (items.size() - copied - remaining) + " skipped · " + remaining + " incomplete";
        }
        var progress = entry.progress;
        if (progress == null) return entry.job == null ? "Queued" : "Starting";
        String current = entry.plan.items().stream().filter(item -> item.id() == progress.currentItemId())
                .findFirst().map(item -> " · " + item.relativePath()).orElse("");
        String bytes = progress.transferredBytes() + (progress.totalBytes() >= 0 ? "/" + progress.totalBytes() : "") + " bytes";
        return progress.completedItems() + "/" + entry.plan.items().size() + " items · " + bytes + current;
    }

    private static void details(Window owner, SftpCopyQueue.Entry entry) {
        StringBuilder result = new StringBuilder()
                .append("From ").append(entry.target.source()).append(" · ").append(entry.plan.sourceDirectory().path()).append('\n')
                .append("To     ").append(entry.target.destination()).append(" · ").append(entry.plan.destinationDirectory().path())
                .append("\n\n");
        var names = new HashMap<Integer, String>();
        for (var item : entry.plan.items()) names.put(item.id(), item.relativePath());
        if (entry.result.warning() != null) result.append(SftpCopyMessages.advice(entry.result.warning())).append("\n\n");
        for (var outcome : entry.result.items()) {
            result.append(outcome.status()).append("  ").append(names.get(outcome.itemId()));
            if (outcome.reason() != null) result.append("  ·  ").append(SftpCopyMessages.advice(outcome.reason()));
            result.append('\n');
        }
        var field = new JTextArea(result.toString(), 14, 75);
        field.setEditable(false);
        field.setCaretPosition(0);
        JOptionPane.showMessageDialog(owner, new JScrollPane(field), "SFTP copy result", JOptionPane.PLAIN_MESSAGE);
    }
}
