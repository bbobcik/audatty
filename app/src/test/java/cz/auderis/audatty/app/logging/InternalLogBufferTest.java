package cz.auderis.audatty.app.logging;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class InternalLogBufferTest {

    @Test
    void shouldDiscardOldDebugGroupsWhenAllMessageCapacityIsExceeded() {
        // Given
        InternalLogBuffer buffer = new InternalLogBuffer(2_000, Duration.ofSeconds(2));
        Instant now = Instant.parse("2026-05-29T10:00:00Z");

        // When
        appendGroup(buffer, now, InternalLogLevel.DEBUG, InternalLogLevel.TRACE, InternalLogLevel.DEBUG, InternalLogLevel.DEBUG, InternalLogLevel.TRACE);
        appendGroup(buffer, now.plusSeconds(10), InternalLogLevel.INFO, InternalLogLevel.INFO, InternalLogLevel.INFO, InternalLogLevel.INFO, InternalLogLevel.INFO);

        // Then
        InternalLogBufferSnapshot snapshot = buffer.snapshot();
        assertThat(snapshot.retainedMessages()).isEmpty();
        assertThat(snapshot.allMessages())
                .extracting(InternalLogRecord::level)
                .containsExactly(
                        InternalLogLevel.INFO,
                        InternalLogLevel.INFO,
                        InternalLogLevel.INFO,
                        InternalLogLevel.INFO,
                        InternalLogLevel.INFO);
    }

    @Test
    void shouldRetainInfoGroupsWithoutTraceAndDebugDetails() {
        // Given
        InternalLogBuffer buffer = new InternalLogBuffer(2_000, Duration.ofSeconds(2));
        Instant now = Instant.parse("2026-05-29T10:00:00Z");

        // When
        appendGroup(buffer, now, InternalLogLevel.TRACE, InternalLogLevel.DEBUG, InternalLogLevel.INFO, InternalLogLevel.INFO, InternalLogLevel.DEBUG);
        appendGroup(buffer, now.plusSeconds(10), InternalLogLevel.DEBUG, InternalLogLevel.DEBUG, InternalLogLevel.DEBUG, InternalLogLevel.DEBUG, InternalLogLevel.DEBUG);

        // Then
        InternalLogBufferSnapshot snapshot = buffer.snapshot();
        assertThat(snapshot.retainedMessages())
                .extracting(InternalLogRecord::level)
                .containsExactly(InternalLogLevel.INFO, InternalLogLevel.INFO);
        assertThat(snapshot.retainedMessages())
                .allSatisfy(record -> assertThat(record.retained()).isTrue());
    }

    @Test
    void shouldRetainWarningGroupsWithoutTraceRecords() {
        // Given
        InternalLogBuffer buffer = new InternalLogBuffer(3_200, Duration.ofSeconds(2));
        Instant now = Instant.parse("2026-05-29T10:00:00Z");

        // When
        appendGroup(buffer, now, InternalLogLevel.TRACE, InternalLogLevel.DEBUG, InternalLogLevel.WARN, InternalLogLevel.ERROR, InternalLogLevel.INFO);
        appendGroup(
                buffer,
                now.plusSeconds(10),
                InternalLogLevel.DEBUG,
                InternalLogLevel.DEBUG,
                InternalLogLevel.DEBUG,
                InternalLogLevel.DEBUG,
                InternalLogLevel.DEBUG,
                InternalLogLevel.DEBUG,
                InternalLogLevel.DEBUG,
                InternalLogLevel.DEBUG);

        // Then
        assertThat(buffer.snapshot().retainedMessages())
                .extracting(InternalLogRecord::level)
                .containsExactly(InternalLogLevel.DEBUG, InternalLogLevel.WARN, InternalLogLevel.ERROR, InternalLogLevel.INFO);
    }

    @Test
    void shouldDropOldestRetainedGroupsWhenRetainedCapacityIsExceeded() {
        // Given
        InternalLogBuffer buffer = new InternalLogBuffer(2_800, Duration.ofSeconds(2));
        Instant now = Instant.parse("2026-05-29T10:00:00Z");

        // When
        appendGroup(buffer, now, InternalLogLevel.INFO, InternalLogLevel.WARN, InternalLogLevel.INFO);
        appendGroup(buffer, now.plusSeconds(10), InternalLogLevel.INFO, InternalLogLevel.WARN, InternalLogLevel.INFO);
        appendGroup(
                buffer,
                now.plusSeconds(20),
                InternalLogLevel.DEBUG,
                InternalLogLevel.DEBUG,
                InternalLogLevel.DEBUG,
                InternalLogLevel.DEBUG,
                InternalLogLevel.DEBUG);
        appendGroup(buffer, now.plusSeconds(30), InternalLogLevel.DEBUG, InternalLogLevel.DEBUG, InternalLogLevel.DEBUG);

        // Then
        assertThat(buffer.snapshot().retainedMessages())
                .extracting(InternalLogRecord::message)
                .containsExactly("INFO-10", "WARN-10", "INFO-10");
    }

    private static void appendGroup(InternalLogBuffer buffer, Instant timestamp, InternalLogLevel... levels) {
        for (InternalLogLevel level : levels) {
            buffer.append(record(timestamp, level));
        }
    }

    private static InternalLogRecord record(Instant timestamp, InternalLogLevel level) {
        return new InternalLogRecord(
                timestamp,
                "test-thread",
                "test.logger",
                level,
                level + "-" + timestamp.getEpochSecond() % 100,
                "",
                false,
                200);
    }
}
