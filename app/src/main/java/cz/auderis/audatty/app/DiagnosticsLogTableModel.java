package cz.auderis.audatty.app;

import cz.auderis.audatty.app.logging.InternalLogBufferSnapshot;
import cz.auderis.audatty.app.logging.InternalLogLevel;
import cz.auderis.audatty.app.logging.InternalLogRecord;

import javax.swing.table.AbstractTableModel;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Provides diagnostics log table model behavior for desktop application code.
 */

final class DiagnosticsLogTableModel extends AbstractTableModel {

    private static final long serialVersionUID = 1L;
    private static final DateTimeFormatter TIMESTAMP_FORMATTER = DateTimeFormatter
            .ofPattern("yyyy-MM-dd HH:mm:ss.SSS")
            .withZone(ZoneId.systemDefault());
    private transient List<InternalLogRecord> records = List.of();

    /**
     * Coordinates the set snapshot helper behavior for the surrounding workflow.
     */
    void setSnapshot(InternalLogBufferSnapshot snapshot, InternalLogLevel threshold) {
        InternalLogLevel effectiveThreshold = threshold == null ? InternalLogLevel.TRACE : threshold;
        List<InternalLogRecord> filtered = new ArrayList<>();
        for (InternalLogRecord record : snapshot.chronologicalMessages()) {
            if (record.level()
                      .atLeast(effectiveThreshold)) {
                filtered.add(record);
            }
        }
        records = List.copyOf(filtered);
        fireTableDataChanged();
    }

    InternalLogRecord recordAt(int rowIndex) {
        return records.get(rowIndex);
    }

    boolean hasStackTrace(int rowIndex) {
        return !records.get(rowIndex)
                       .throwableText()
                       .isBlank();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public int getRowCount() {
        return records.size();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public int getColumnCount() {
        return Column.values().length;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String getColumnName(int columnIndex) {
        return column(columnIndex).title;
    }

    private static Column column(int columnIndex) {
        return Column.values()[columnIndex];
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Class<?> getColumnClass(int columnIndex) {
        return column(columnIndex).valueClass;
    }

    @Override
    public Object getValueAt(int rowIndex, int columnIndex) {
        InternalLogRecord record = records.get(rowIndex);
        return switch (column(columnIndex)) {
            case TIMESTAMP -> TIMESTAMP_FORMATTER.format(record.timestamp());
            case LEVEL -> record.level();
            case MESSAGE -> record.message();
        };
    }

    /**
     * Enumerates column values used by desktop application behavior.
     */
    private enum Column {
        TIMESTAMP("Time", String.class),
        LEVEL("Level", InternalLogLevel.class),
        MESSAGE("Message", String.class);

        private final String title;
        private final Class<?> valueClass;

        Column(String title, Class<?> valueClass) {
            this.title = title;
            this.valueClass = valueClass;
        }
    }

}
