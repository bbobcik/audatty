package cz.auderis.audatty.app.logging;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides internal log buffer test behavior for application logging code.
 */

class InternalLogBufferTest {

    @Test
    void appenderKeepsTypedHealthIdAndRedactsMessage() {
        var buffer = new InternalLogBuffer(2_000, Duration.ofSeconds(2));
        var appender = new InternalLogAppender(buffer);
        var event = new ch.qos.logback.classic.spi.LoggingEvent();
        var id = new java.util.UUID(0, 7);
        event.setLoggerName("test");
        event.setLevel(ch.qos.logback.classic.Level.INFO);
        event.setMessage("password=private-value");
        event.addKeyValuePair(new org.slf4j.event.KeyValuePair("sshHealthId", id));
        appender.append(event);
        assertThat(buffer.snapshot().chronologicalMessages()).singleElement().satisfies(record -> {
            assertThat(record.healthId()).isEqualTo(id);
            assertThat(record.retainedCopy().healthId()).isEqualTo(id);
            assertThat(record.message()).doesNotContain("private-value");
        });
    }

    /**
     * Coordinates the should discard old debug groups when all message capacity is exceeded helper behavior for the surrounding workflow.
     */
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

    private static void appendGroup(InternalLogBuffer buffer, Instant timestamp, InternalLogLevel... levels) {
        for (InternalLogLevel level : levels) {
            buffer.append(record(timestamp, level));
        }
    }

    /**
     * Records the record observation for diagnostics and semantic state.
     */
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

    /**
     * Coordinates the should retain info groups without trace and debug details helper behavior for the surrounding workflow.
     */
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

    /**
     * Coordinates the should retain warning groups without trace records helper behavior for the surrounding workflow.
     */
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
        assertThat(buffer.snapshot()
                         .retainedMessages())
                .extracting(InternalLogRecord::level)
                .containsExactly(InternalLogLevel.DEBUG, InternalLogLevel.WARN, InternalLogLevel.ERROR, InternalLogLevel.INFO);
    }

    /**
     * Coordinates the should drop oldest retained groups when retained capacity is exceeded helper behavior for the surrounding workflow.
     */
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
        assertThat(buffer.snapshot()
                         .retainedMessages())
                .extracting(InternalLogRecord::message)
                .containsExactly("INFO-10", "WARN-10", "INFO-10");
    }
}
