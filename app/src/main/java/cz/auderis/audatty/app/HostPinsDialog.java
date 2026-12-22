package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;

import cz.auderis.audatty.ssh.hostkey.KnownHostsStore;
import lombok.extern.slf4j.Slf4j;

import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.SwingWorker;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.util.List;
import java.util.concurrent.ExecutionException;

/** Lists verified pins in the active profile. */
@Slf4j
final class HostPinsDialog {
    private HostPinsDialog() {}

    static void show(JFrame owner, KnownHostsStore store) {
        var dialog = new JDialog(owner, "SSH Host Pins", false);
        var model = new DefaultTableModel(new String[]{"SSH endpoint", "Key type", "Fingerprint"}, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        var table = new JTable(model);
        table.setAutoCreateRowSorter(true);
        table.getColumnModel().getColumn(0).setPreferredWidth(195);
        table.getColumnModel().getColumn(1).setPreferredWidth(105);
        table.getColumnModel().getColumn(2).setPreferredWidth(330);
        var status = new JLabel();
        var refresh = new JButton("Refresh");
        var footer = new JPanel(new BorderLayout(8, 0));
        footer.add(status, BorderLayout.CENTER);
        footer.add(refresh, BorderLayout.EAST);
        dialog.add(new JScrollPane(table), BorderLayout.CENTER);
        dialog.add(footer, BorderLayout.SOUTH);
        refresh.addActionListener(event -> {
            refresh.setEnabled(false);
            model.setRowCount(0);
            status.setText("Reading pins from the active profile…");
            new SwingWorker<List<String[]>, Void>() {
                @Override
                protected List<String[]> doInBackground() throws Exception {
                    return store.list().stream().map(pin -> {
                        var details = pin.keyDetails();
                        return new String[]{pin.hostAndPort(), details.keyType(), details.fingerprint()};
                    }).toList();
                }

                @Override
                protected void done() {
                    if (!dialog.isDisplayable()) {
                        return;
                    }
                    refresh.setEnabled(true);
                    try {
                        var rows = get();
                        rows.forEach(model::addRow);
                        status.setText(rows.isEmpty() ? "The active profile has no saved host pins." : "Pins from the active profile.");
                    } catch (InterruptedException failure) {
                        Thread.currentThread().interrupt();
                        status.setText(OperationDiagnostics.report(log, "Read SSH host pins", "INTERRUPTED",
                                "Reading host pins was interrupted. Select Refresh to retry."));
                    } catch (ExecutionException failure) {
                        status.setText(OperationDiagnostics.forFailure(log, "Read SSH host pins", failure,
                                "The active profile's known-hosts file could not be read or validated. Check its format and permissions, then select Refresh."));
                    }
                }
            }.execute();
        });
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        dialog.getContentPane().setPreferredSize(new java.awt.Dimension(700, 340));
        HelpSurfaces.attach(dialog, "trust.host-pins");
        dialog.pack();
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
        refresh.doClick(0);
    }
}
