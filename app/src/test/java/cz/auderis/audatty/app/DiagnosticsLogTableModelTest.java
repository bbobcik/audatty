package cz.auderis.audatty.app;

import cz.auderis.audatty.app.logging.InternalLogBufferSnapshot;
import cz.auderis.audatty.app.logging.InternalLogLevel;
import cz.auderis.audatty.app.logging.InternalLogRecord;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides diagnostics log table model test behavior for desktop application code.
 */

class DiagnosticsLogTableModelTest {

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
        return java.util.stream.IntStream.range(0, model.getRowCount())
                                         .mapToObj(row -> (String) model.getValueAt(row, 2))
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
