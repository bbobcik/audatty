package cz.auderis.audatty.app.gui.diagnostics;

import cz.auderis.audatty.app.logging.InternalLogBufferSnapshot;
import cz.auderis.audatty.app.logging.InternalLogLevel;
import cz.auderis.audatty.app.logging.InternalLogRecord;
import cz.auderis.corusco.core.collection.ObservableArrayList;
import cz.auderis.corusco.core.table.ColumnKey;
import cz.auderis.corusco.core.value.StandardChangeOrigin;
import cz.auderis.corusco.swing.binding.BindingScope;
import cz.auderis.corusco.swing.binding.SwingEdt;
import cz.auderis.corusco.swing.table.ObservableTableModel;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.JTable;

/**
 * Provides diagnostics log table model behavior for desktop application code.
 */

final class DiagnosticsLogTableModel {

    private static final DateTimeFormatter TIMESTAMP_FORMATTER = DateTimeFormatter
            .ofPattern("yyyy-MM-dd HH:mm:ss.SSS")
            .withZone(ZoneId.systemDefault());
    private final ObservableArrayList<DiagnosticsLogRecordRow> rows;
    private final ObservableTableModel<DiagnosticsLogRecordRow> tableModel;

    DiagnosticsLogTableModel() {
        this(new JTable(), new BindingScope());
    }

    DiagnosticsLogTableModel(JTable table, BindingScope scope) {
        AtomicReference<ObservableArrayList<DiagnosticsLogRecordRow>> rowsRef = new AtomicReference<>();
        AtomicReference<ObservableTableModel<DiagnosticsLogRecordRow>> modelRef = new AtomicReference<>();
        SwingEdt.runAndWait(() -> {
            ObservableArrayList<DiagnosticsLogRecordRow> sourceRows = ObservableArrayList.empty();
            rowsRef.set(sourceRows);
            modelRef.set(DiagnosticsLogRecordRowTableBindings.installModel(table, sourceRows, scope));
        });
        this.rows = rowsRef.get();
        this.tableModel = modelRef.get();
    }

    /**
     * Coordinates the set snapshot helper behavior for the surrounding workflow.
     */
    void setSnapshot(InternalLogBufferSnapshot snapshot, InternalLogLevel threshold) {
        setSnapshot(snapshot, threshold, "", "All sessions");
    }

    void setSnapshot(InternalLogBufferSnapshot snapshot, InternalLogLevel threshold, String query, String health) {
        String text = query.strip().toLowerCase(java.util.Locale.ROOT);
        InternalLogLevel effectiveThreshold = threshold == null ? InternalLogLevel.TRACE : threshold;
        List<DiagnosticsLogRecordRow> filtered = new ArrayList<>();
        for (InternalLogRecord record : snapshot.chronologicalMessages()) {
            if (!"All sessions".equals(health)
                    && !health.equals(record.healthId() == null ? "Unscoped" : record.healthId().toString())) continue;
            if (!text.isEmpty() && !record.message().toLowerCase(java.util.Locale.ROOT).contains(text)
                    && !record.loggerName().toLowerCase(java.util.Locale.ROOT).contains(text)
                    && !record.throwableText().toLowerCase(java.util.Locale.ROOT).contains(text)) continue;
            if (record.level()
                      .atLeast(effectiveThreshold)) {
                filtered.add(row(record));
            }
        }
        SwingEdt.runAndWait(() -> rows.replaceContents(filtered, StandardChangeOrigin.MODEL));
    }

    ObservableTableModel<DiagnosticsLogRecordRow> tableModel() {
        return tableModel;
    }

    int columnIndex(ColumnKey<DiagnosticsLogRecordRow, ?> key) {
        for (int index = 0; index < tableModel.getColumnCount(); index++) {
            if (tableModel.descriptor()
                          .column(index)
                          .descriptor()
                          .key()
                          .equals(key)) {
                return index;
            }
        }
        throw new IllegalArgumentException("Unknown diagnostics table column: " + key);
    }

    InternalLogRecord recordAt(int rowIndex) {
        return rows.get(rowIndex)
                   .record();
    }

    boolean hasStackTrace(int rowIndex) {
        return rows.get(rowIndex)
                   .hasStackTrace();
    }

    public int getRowCount() {
        return tableModel.getRowCount();
    }

    public int getColumnCount() {
        return tableModel.getColumnCount();
    }

    public String getColumnName(int columnIndex) {
        return tableModel.getColumnName(columnIndex);
    }

    public Class<?> getColumnClass(int columnIndex) {
        return tableModel.getColumnClass(columnIndex);
    }

    public Object getValueAt(int rowIndex, int columnIndex) {
        return tableModel.getValueAt(rowIndex, columnIndex);
    }

    private static DiagnosticsLogRecordRow row(InternalLogRecord record) {
        return new DiagnosticsLogRecordRow(
                record,
                TIMESTAMP_FORMATTER.format(record.timestamp()),
                record.level(),
                record.message());
    }

}
