package cz.auderis.audatty.app.gui.diagnostics;

import cz.auderis.audatty.ssh.SshForwardingRegistry.Snapshot;
import cz.auderis.audatty.ssh.SshPortForwardingKind;

import javax.swing.table.AbstractTableModel;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

@SuppressWarnings("serial")
final class TunnelOverviewTableModel extends AbstractTableModel {
    private static final List<String> COLUMNS = List.of("Name", "Mode", "Source", "Target", "Connected clients",
            "Source → target", "Target → source", "Enabled");
    private transient List<Snapshot> rows = List.of();

    void refresh(List<Snapshot> values) {
        var sorted = values.stream().sorted(Comparator.comparing((Snapshot row) -> row.rule().name())
                .thenComparing(Snapshot::id)).toList();
        if (rows.equals(sorted)) return;
        rows = sorted;
        fireTableDataChanged();
    }

    Snapshot row(int index) { return rows.get(index); }

    int indexOf(UUID id) {
        for (int index = 0; index < rows.size(); index++) {
            if (rows.get(index).id().equals(id)) return index;
        }
        return -1;
    }

    @Override public int getRowCount() { return rows.size(); }
    @Override public int getColumnCount() { return COLUMNS.size(); }
    @Override public String getColumnName(int column) { return COLUMNS.get(column); }

    @Override public Class<?> getColumnClass(int column) {
        return switch (column) {
            case 4 -> Integer.class;
            case 5, 6 -> Long.class;
            default -> String.class;
        };
    }

    @Override public Object getValueAt(int row, int column) {
        Snapshot entry = rows.get(row);
        var rule = entry.rule();
        boolean remote = rule.kind() == SshPortForwardingKind.REMOTE;
        return switch (column) {
            case 0 -> rule.name();
            case 1 -> rule.kind().name();
            case 2 -> endpoint(remote, entry.sourceHost(), entry.sourcePort());
            case 3 -> rule.kind() == SshPortForwardingKind.DYNAMIC ? "Per SOCKS request"
                    : endpoint(!remote, rule.targetHost(), rule.targetPort());
            case 4 -> entry.metrics().connectedClients();
            case 5 -> entry.metrics().sourceToTargetBytes();
            case 6 -> entry.metrics().targetToSourceBytes();
            case 7 -> switch (entry.state()) {
                case ENABLED -> "Enabled";
                case DISABLED -> "Disabled";
                case ENABLING -> "Enabling…";
                case DISABLING -> "Disabling…";
                case FAILED -> "Failed";
            };
            default -> throw new IllegalArgumentException("Invalid tunnel table column");
        };
    }

    private static String endpoint(boolean remote, String host, int port) {
        return (remote ? "Remote " : "Local ") + (host.contains(":") ? "[" + host + "]" : host) + ":" + port;
    }
}
