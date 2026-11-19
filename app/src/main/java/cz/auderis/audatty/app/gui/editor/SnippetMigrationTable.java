package cz.auderis.audatty.app.gui.editor;

import cz.auderis.audatty.app.snippets.*;
import javax.swing.table.AbstractTableModel;
import java.util.*;

/** Editable choices become inputs to a new inspection revision. */
final class SnippetMigrationTable extends AbstractTableModel {
    private final List<Row> rows = new ArrayList<>();
    private static final String[] COLUMNS = {"Recognized snippet", "Original path", "Move", "Directory", "Rename", "New name", "Comment out", "Load behavior"};
    private record Row(String id, Map<String, String> fields, boolean[] flags, String[] paths) {}
    void load(SnippetInstallPlan plan) {
        rows.clear();
        if (plan != null) for (var record : plan.manifest().records()) if (record.kind() == SnippetInstallPlan.RecordKind.MIGRATION) {
            var f = record.fields(); var original = f.getOrDefault("path", "");
            var destination = f.getOrDefault("destination", "");
            rows.add(new Row(record.id(), f, new boolean[]{Boolean.parseBoolean(f.get("move")), Boolean.parseBoolean(f.get("rename")), Boolean.parseBoolean(f.get("comment"))},
                    new String[]{destination.contains("/") ? destination.substring(0, destination.lastIndexOf('/')) : plan.context().home() + "/.audatty-disabled",
                            destination.isBlank() ? original.substring(original.lastIndexOf('/') + 1) + ".disabled" : destination.substring(destination.lastIndexOf('/') + 1)}));
        }
        fireTableDataChanged();
    }
    List<SnippetMigrationChoice> choices() {
        return rows.stream().filter(r -> r.flags[0] || r.flags[1] || r.flags[2]).map(r ->
                new SnippetMigrationChoice(r.id, r.flags[0], r.flags[1], r.flags[2], Optional.of(r.paths[0]), Optional.of(r.paths[1]))).toList();
    }
    public int getRowCount() { return rows.size(); }
    public int getColumnCount() { return COLUMNS.length; }
    public String getColumnName(int col) { return COLUMNS[col]; }
    public Class<?> getColumnClass(int col) { return col == 2 || col == 4 || col == 6 ? Boolean.class : String.class; }
    public boolean isCellEditable(int row, int col) { return col >= 2 && col <= 6; }
    public Object getValueAt(int index, int col) {
        var r = rows.get(index);
        return switch (col) {
            case 0 -> r.fields.get("snippet"); case 1 -> r.fields.get("path"); case 2 -> r.flags[0]; case 3 -> r.paths[0];
            case 4 -> r.flags[1]; case 5 -> r.paths[1]; case 6 -> r.flags[2];
            default -> r.flags[2] ? "Recognized code disabled" : r.flags[0] ? "Check destination include patterns" : r.flags[1]
                    ? "May still load under wildcard includes" : "Unchanged";
        };
    }
    public void setValueAt(Object value, int index, int col) {
        var r = rows.get(index);
        switch (col) { case 2 -> r.flags[0] = Boolean.TRUE.equals(value); case 4 -> r.flags[1] = Boolean.TRUE.equals(value);
            case 6 -> r.flags[2] = Boolean.TRUE.equals(value); case 3 -> r.paths[0] = value.toString(); case 5 -> r.paths[1] = value.toString(); default -> {} }
        fireTableRowsUpdated(index, index);
    }
}
