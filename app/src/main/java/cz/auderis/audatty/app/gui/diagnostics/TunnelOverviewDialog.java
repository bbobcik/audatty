package cz.auderis.audatty.app.gui.diagnostics;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.ssh.SshConnectionPurpose;
import cz.auderis.audatty.ssh.SshForwardingRegistry.Snapshot;
import cz.auderis.audatty.ssh.SshForwardingRegistry.State;
import cz.auderis.audatty.ssh.SshForwardingRegistry.ToggleResult;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.BorderLayout;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Window;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;
import java.util.function.Supplier;

public final class TunnelOverviewDialog {
    @FunctionalInterface
    public interface Toggle {
        CompletableFuture<ToggleResult> setEnabled(UUID id, long generation, boolean enabled, boolean disconnectClients);
    }

    public record Actions(Supplier<List<Snapshot>> snapshot, Toggle toggle, Predicate<Snapshot> sessionPresent,
                          Predicate<Snapshot> activate) {}

    private final JDialog dialog;
    private final Actions actions;
    private final TunnelOverviewTableModel model = new TunnelOverviewTableModel();
    private final JTable table = new JTable(model);
    private final JButton toggle = new JButton("Disable");
    private final JButton go = new JButton("Go to session");
    private final JLabel status = new JLabel(" ");
    private final JLabel tunnelTotal = new JLabel();
    private final JLabel clientTotal = new JLabel();
    private final JLabel sentTotal = new JLabel();
    private final JLabel receivedTotal = new JLabel();
    private boolean updating;

    private TunnelOverviewDialog(Window owner, Actions actions) {
        this.actions = actions;
        dialog = new JDialog(owner, "Tunnel Overview", Dialog.ModalityType.MODELESS);
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        table.setAutoCreateRowSorter(true);
        table.getAccessibleContext().setAccessibleName("Tunnels");
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setFillsViewportHeight(true);
        table.setDefaultRenderer(Long.class, new DefaultTableCellRenderer() {
            @Override protected void setValue(Object value) {
                setHorizontalAlignment(SwingConstants.RIGHT);
                super.setValue(value instanceof Long size ? volume(size) : value);
            }
        });
        table.getSelectionModel().addListSelectionListener(_ -> {
            if (!updating) updateActions();
        });
        toggle.addActionListener(_ -> toggleSelected());
        go.addActionListener(_ -> goToSelected());
        table.addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent event) { popup(event); }
            @Override public void mouseReleased(MouseEvent event) { popup(event); }
        });

        var footer = new JPanel(new BorderLayout());
        var controls = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        var close = new JButton("Close");
        close.addActionListener(_ -> dialog.dispose());
        controls.add(toggle);
        controls.add(go);
        controls.add(close);
        footer.add(controls, BorderLayout.EAST);
        footer.add(status, BorderLayout.CENTER);
        dialog.add(trafficSummary(), BorderLayout.NORTH);
        dialog.add(new JScrollPane(table), BorderLayout.CENTER);
        dialog.add(footer, BorderLayout.SOUTH);
        dialog.setPreferredSize(new Dimension(1010, 385));
        HelpSurfaces.attach(dialog, "tunnels.overview");
        dialog.pack();
        dialog.setLocationRelativeTo(owner);

        var timer = new Timer(500, _ -> refresh());
        dialog.addWindowListener(new WindowAdapter() {
            @Override public void windowClosed(WindowEvent event) { timer.stop(); }
        });
        refresh();
        timer.start();
    }

    public static JDialog show(Window owner, Actions actions) {
        var overview = new TunnelOverviewDialog(owner, actions);
        overview.dialog.setVisible(true);
        return overview.dialog;
    }

    private Snapshot selected() {
        int row = table.getSelectedRow();
        return row < 0 ? null : model.row(table.convertRowIndexToModel(row));
    }

    private void refresh() {
        Snapshot selected = selected();
        updating = true;
        try {
            var snapshots = actions.snapshot().get();
            model.refresh(snapshots);
            updateTotals(snapshots);
            if (selected != null) {
                int index = model.indexOf(selected.id());
                if (index < 0) table.clearSelection();
                else {
                    int row = table.convertRowIndexToView(index);
                    if (row >= 0) table.getSelectionModel().setSelectionInterval(row, row);
                }
            }
        } finally {
            updating = false;
        }
        updateActions();
    }

    private void updateActions() {
        Snapshot entry = selected();
        boolean enable = entry != null && entry.state() == State.DISABLED;
        toggle.setText(enable ? "Enable" : "Disable");
        toggle.setEnabled(entry != null && (enable || entry.state() == State.ENABLED));
        toggle.setToolTipText(entry == null ? "Select a tunnel" : null);
        boolean shell = entry != null && entry.ownerPurpose() == SshConnectionPurpose.SHELL;
        go.setEnabled(shell && actions.sessionPresent().test(entry));
        go.setToolTipText(entry == null || go.isEnabled() ? null
                : shell ? "The owning session is unavailable" : "Independent named tunnel");
        go.getAccessibleContext().setAccessibleDescription(go.getToolTipText());
    }

    private JPanel trafficSummary() {
        var summary = new JPanel(new GridLayout(1, 4, 18, 0));
        summary.setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));
        summary.add(summaryMetric("Tunnels", tunnelTotal));
        summary.add(summaryMetric("Connected clients", clientTotal));
        summary.add(summaryMetric("Source → target", sentTotal));
        summary.add(summaryMetric("Target → source", receivedTotal));
        return summary;
    }

    private static JPanel summaryMetric(String title, JLabel value) {
        var metric = new JPanel(new BorderLayout(0, 3));
        var caption = new JLabel(title);
        caption.setLabelFor(value);
        value.setFont(value.getFont().deriveFont(Font.BOLD, value.getFont().getSize2D() + 5));
        value.setName(title);
        metric.add(value, BorderLayout.CENTER);
        metric.add(caption, BorderLayout.SOUTH);
        return metric;
    }

    private void updateTotals(List<Snapshot> snapshots) {
        long clients = 0;
        long sent = 0;
        long received = 0;
        for (var entry : snapshots) {
            clients += entry.metrics().connectedClients();
            sent += entry.metrics().sourceToTargetBytes();
            received += entry.metrics().targetToSourceBytes();
        }
        tunnelTotal.setText(Integer.toString(snapshots.size()));
        clientTotal.setText(Long.toString(clients));
        sentTotal.setText(volume(sent));
        receivedTotal.setText(volume(received));
    }

    private void toggleSelected() {
        Snapshot entry = selected();
        if (entry == null || !toggle.isEnabled()) return;
        boolean enable = entry.state() == State.DISABLED;
        if (!enable && entry.metrics().connectedClients() > 0) confirmDisable(entry);
        else change(entry, enable, false);
    }

    private void confirmDisable(Snapshot entry) {
        if (ResizableOptionPane.confirm(dialog,
                "Disable " + entry.rule().name() + " and disconnect the clients using this tunnel?",
                "Disable tunnel", "Disable", JOptionPane.WARNING_MESSAGE)) {
            change(entry, false, true);
        }
    }

    private void change(Snapshot entry, boolean enable, boolean disconnectClients) {
        toggle.setEnabled(false);
        actions.toggle().setEnabled(entry.id(), entry.generation(), enable, disconnectClients).whenComplete((result, failure) ->
                SwingUtilities.invokeLater(() -> {
                    if (failure != null) {
                        report("TUNNEL_CONTROL_FAILED", "Refresh the overview and check the owning connection before retrying.");
                    } else {
                        switch (result) {
                            case CHANGED -> status.setText(enable ? "Tunnel enabled." : "Tunnel disabled for this connection.");
                            case CONFIRM_CLIENTS -> { if (dialog.isShowing()) confirmDisable(entry); }
                            case STALE -> report("TUNNEL_CHANGED", "The tunnel changed. Select its current row and try again.");
                            case START_FAILED -> report("TUNNEL_START_FAILED", "Check the listen port and SSH forwarding policy, then retry.");
                            case STOP_FAILED -> report("TUNNEL_STOP_FAILED", "Close the owning connection to release the tunnel.");
                        }
                    }
                    refresh();
                }));
    }

    private void goToSelected() {
        Snapshot entry = selected();
        if (entry == null || !go.isEnabled()) return;
        if (actions.activate().test(entry)) {
            dialog.dispose();
        } else {
            report("TUNNEL_SESSION_UNAVAILABLE", "The owning session closed or reconnected. Select a current tunnel.");
            refresh();
        }
    }

    private void popup(MouseEvent event) {
        if (!event.isPopupTrigger()) return;
        int viewRow = table.rowAtPoint(event.getPoint());
        if (viewRow < 0) return;
        table.setRowSelectionInterval(viewRow, viewRow);
        var menu = new JPopupMenu();
        var toggleItem = new JMenuItem(toggle.getText());
        toggleItem.setEnabled(toggle.isEnabled());
        toggleItem.addActionListener(_ -> toggleSelected());
        menu.add(toggleItem);
        var goItem = new JMenuItem(go.getText());
        goItem.setEnabled(go.isEnabled());
        goItem.setToolTipText(go.getToolTipText());
        goItem.addActionListener(_ -> goToSelected());
        menu.add(goItem);
        menu.show(table, event.getX(), event.getY());
    }

    private void report(String code, String recovery) {
        status.setText(OperationDiagnostics.report(LoggerFactory.getLogger(TunnelOverviewDialog.class),
                "Control tunnel", code, recovery));
    }

    private static String volume(long bytes) {
        if (bytes < 1024) return bytes + " B";
        double value = bytes;
        var units = new String[]{"KiB", "MiB", "GiB", "TiB", "PiB", "EiB"};
        int unit = 0;
        value /= 1024;
        while (value >= 1024 && unit < units.length - 1) {
            value /= 1024;
            unit++;
        }
        return String.format(Locale.ROOT, "%.1f %s", value, units[unit]);
    }
}
