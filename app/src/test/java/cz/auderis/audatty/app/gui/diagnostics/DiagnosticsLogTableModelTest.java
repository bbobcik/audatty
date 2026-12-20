package cz.auderis.audatty.app.gui.diagnostics;

import cz.auderis.audatty.app.logging.InternalLogBufferSnapshot;
import cz.auderis.audatty.app.logging.InternalLogLevel;
import cz.auderis.audatty.app.logging.InternalLogRecord;
import cz.auderis.corusco.swing.binding.BindingScope;
import cz.auderis.corusco.swing.binding.SwingEdt;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import javax.swing.JTable;
import javax.swing.event.TableModelEvent;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides diagnostics log table model test behavior for desktop application code.
 */

class DiagnosticsLogTableModelTest {

    @ParameterizedTest
    @CsvSource({"All sessions, FAILURE, 2", "Unscoped, FAILURE, 1", "00000000-0000-0000-0000-000000000001, failure, 1",
            "00000000-0000-0000-0000-000000000002, failure, 0", "All sessions, missing, 0"})
    void filtersOnlyOnExplicitHealthMetadata(String scope, String text, int count) {
        var id = new java.util.UUID(0, 1);
        var scoped = new InternalLogRecord(Instant.EPOCH, "", "", InternalLogLevel.ERROR,
                "failure", "", false, 0, id);
        var unscoped = record("failure SSH health session=" + id, InternalLogLevel.INFO, "");
        var model = new DiagnosticsLogTableModel();
        model.setSnapshot(snapshot(scoped, unscoped), InternalLogLevel.TRACE, text, scope);
        assertThat(model.getRowCount()).isEqualTo(count);
    }

    @Test
    void shouldPublishChangedSnapshotsOnceUnderAnActiveSorter() {
        SwingEdt.runAndWait(() -> {
            try (BindingScope scope = new BindingScope()) {
                JTable table = new JTable();
                DiagnosticsLogTableModel model = new DiagnosticsLogTableModel(table, scope);
                int messageColumn = model.columnIndex(DiagnosticsLogRecordRowColumns.MESSAGE_KEY);
                table.setAutoCreateRowSorter(true);
                table.getRowSorter().toggleSortOrder(messageColumn);
                List<TableModelEvent> events = new ArrayList<>();
                model.tableModel().addTableModelListener(events::add);

                model.setSnapshot(snapshot(
                        record("zebra", InternalLogLevel.WARN, ""),
                        record("alpha", InternalLogLevel.INFO, "")), InternalLogLevel.TRACE);
                assertThat(sortedMessages(table, model)).containsExactly("alpha", "zebra");
                assertThat(events).hasSize(1);

                InternalLogBufferSnapshot replacement = snapshot(
                        record("ignored", InternalLogLevel.INFO, ""),
                        record("zulu", InternalLogLevel.WARN, ""),
                        record("delta", InternalLogLevel.ERROR, "trace"));
                model.setSnapshot(replacement, InternalLogLevel.WARN);
                assertThat(sortedMessages(table, model)).containsExactly("delta", "zulu");
                assertThat(model.hasStackTrace(table.convertRowIndexToModel(0))).isTrue();
                assertThat(events).hasSize(2);

                model.setSnapshot(replacement, InternalLogLevel.WARN);
                assertThat(sortedMessages(table, model)).containsExactly("delta", "zulu");
                assertThat(events).hasSize(2);

                model.setSnapshot(snapshot(), InternalLogLevel.WARN);
                assertThat(sortedMessages(table, model)).isEmpty();
                assertThat(events).hasSize(3);
            }
        });
    }

    /**
     * Coordinates the should filter records by level threshold helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource(textBlock = """
            TRACE, trace-message|debug-message|info-message|warn-message|error-message
            INFO, info-message|warn-message|error-message
            WARN, warn-message|error-message
            ERROR, error-message
            """)
    void shouldFilterRecordsByLevelThreshold(InternalLogLevel threshold, String expectedMessages) {
        // Given
        DiagnosticsLogTableModel model = new DiagnosticsLogTableModel();
        InternalLogBufferSnapshot snapshot = snapshot(
                record("trace-message", InternalLogLevel.TRACE, ""),
                record("debug-message", InternalLogLevel.DEBUG, ""),
                record("info-message", InternalLogLevel.INFO, ""),
                record("warn-message", InternalLogLevel.WARN, ""),
                record("error-message", InternalLogLevel.ERROR, "java.lang.IllegalStateException"));

        // When
        model.setSnapshot(snapshot, threshold);

        // Then
        assertThat(messages(model)).containsExactly(expectedMessages.split("\\|"));
    }

    private static InternalLogBufferSnapshot snapshot(InternalLogRecord... records) {
        return new InternalLogBufferSnapshot(List.of(records), List.of(), 0, 0, 1_000, 1_000);
    }

    /**
     * Records the record observation for diagnostics and semantic state.
     */
    private static InternalLogRecord record(String message, InternalLogLevel level, String throwableText) {
        return new InternalLogRecord(
                Instant.parse("2026-05-29T10:00:00Z")
                       .plusSeconds(level.severity()),
                "test-thread",
                "test.logger",
                level,
                message,
                throwableText,
                false,
                120);
    }

    private static List<String> messages(DiagnosticsLogTableModel model) {
        return IntStream.range(0, model.getRowCount())
                        .mapToObj(row -> (String) model.getValueAt(row, 2))
                        .toList();
    }

    private static List<String> sortedMessages(JTable table, DiagnosticsLogTableModel model) {
        return IntStream.range(0, table.getRowCount())
                        .map(table::convertRowIndexToModel)
                        .mapToObj(model::recordAt)
                        .map(InternalLogRecord::message)
                        .toList();
    }

    /**
     * Coordinates the should expose stack trace presence helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource(textBlock = """
            plain-message, '', false
            failed-message, java.lang.IllegalStateException, true
            """)
    void shouldExposeStackTracePresence(String message, String throwableText, boolean expectedStackTrace) {
        // Given
        DiagnosticsLogTableModel model = new DiagnosticsLogTableModel();
        model.setSnapshot(snapshot(record(message, InternalLogLevel.ERROR, throwableText)), InternalLogLevel.TRACE);

        // When / Then
        assertThat(model.hasStackTrace(0)).isEqualTo(expectedStackTrace);
    }

}
