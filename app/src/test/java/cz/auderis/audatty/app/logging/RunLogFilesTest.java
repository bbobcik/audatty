package cz.auderis.audatty.app.logging;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

class RunLogFilesTest {
    @TempDir Path directory;
    private static final Instant NOW = Instant.parse("2026-12-20T01:02:03Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private final List<String> warnings = new ArrayList<>();

    private static final class MutableClock extends Clock {
        Instant now = NOW;
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return Clock.fixed(now, zone); }
        @Override public Instant instant() { return now; }
    }

    @Test
    void rechecksRetentionAfterADayEvenWithLittleTraffic() throws Exception {
        var clock = new MutableClock();
        try (var logs = new RunLogFiles(directory, LogRetention.DEFAULT, clock, warnings::add)) {
            logs.write(new byte[1]);
            Files.setLastModifiedTime(segments().getFirst(), FileTime.from(NOW));
            clock.now = NOW.plus(Duration.ofHours(23));
            logs.write(new byte[1]);
            assertThat(segments()).hasSize(1);
            clock.now = NOW.plus(Duration.ofDays(1));
            logs.write(new byte[1]);
            assertThat(segments()).hasSize(2);
        }
    }

    @Test
    void reportsFailureAndResumesWithoutReplayingDroppedMessages() throws Exception {
        Path blocked = Files.writeString(directory.resolve("logs"), "not a directory");
        var clock = new MutableClock();
        var logger = (ch.qos.logback.classic.Logger) org.slf4j.LoggerFactory.getLogger(RunLogFilesTest.class);
        var encoder = new ch.qos.logback.classic.encoder.PatternLayoutEncoder();
        encoder.setContext(logger.getLoggerContext());
        encoder.setPattern("%msg%n");
        encoder.start();
        var files = new RunLogFiles(blocked, LogRetention.DEFAULT, clock, logger::warn);
        var disk = new RunLogAppender(files, encoder, clock, logger::warn);
        disk.setContext(logger.getLoggerContext());
        var buffer = new InternalLogBuffer();
        var viewer = new InternalLogAppender(buffer);
        viewer.start();
        disk.start();
        logger.addAppender(viewer);
        logger.addAppender(disk);
        try {
            logger.info("first");
            logger.info("second");
            clock.now = NOW.plusSeconds(60);
            logger.info("third");
            clock.now = NOW.plusSeconds(300);
            logger.info("fourth");
            Files.delete(blocked);
            clock.now = NOW.plusSeconds(360);
            logger.info("fifth");
            assertThat(buffer.snapshot().chronologicalMessages()).extracting(InternalLogRecord::message)
                    .filteredOn(message -> message.startsWith("Write logs"))
                    .satisfiesExactly(first -> assertThat(first).contains("LOG_FILE_UNAVAILABLE", "Check directory"),
                            next -> assertThat(next).contains("LOG_FILE_UNAVAILABLE", "missedRecords=4"),
                            last -> assertThat(last).contains("LOG_FILE_RECOVERED", "missedRecords=4"));
            try (var records = Files.list(blocked)) {
                assertThat(Files.readString(records.findFirst().orElseThrow()).strip()).isEqualTo("fifth");
            }
        } finally {
            logger.detachAppender(disk);
            logger.detachAppender(viewer);
            disk.stop();
            viewer.stop();
        }
    }

    private RunLogFiles logs(int bytes, int total) {
        return new RunLogFiles(directory, new LogRetention(bytes, total, Duration.ofDays(30)), CLOCK, warnings::add);
    }

    private List<Path> segments() throws IOException {
        try (var files = Files.list(directory)) {
            return files.sorted().toList();
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {4, 5, 12})
    void rotatesBetweenWholeRecordsAndNeverTruncates(int length) throws Exception {
        try (var logs = logs(5, 100)) {
            logs.write(new byte[length]);
            logs.write(new byte[2]);
            assertThat(segments()).hasSize(2);
            assertThat(Files.size(segments().getFirst())).isEqualTo(length);
            assertThat(Files.size(segments().getLast())).isEqualTo(2);
        }
        assertThat(warnings).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void prunesClosedSegmentsOnlyAndPreservesLegacyLogs(boolean age) throws Exception {
        Path oldest;
        try (var logs = logs(5, 100)) {
            logs.write(new byte[5]);
            oldest = segments().getFirst();
        }
        Files.setLastModifiedTime(oldest, FileTime.from(NOW.minus(Duration.ofDays(age ? 31 : 1))));
        var legacy = Files.writeString(directory.resolve("audatty-20261210-084531.log"), "previous");
        var unrelated = Files.writeString(directory.resolve("audatty-not-a-run.log"), "other");
        var matchingDirectory = Files.createDirectory(directory.resolve("audatty-20261210-084531-" + "0".repeat(32) + "-1.log"));
        try (var active = logs(5, 100)) {
            active.write(new byte[3]);
            Path owned = segments().stream().filter(path -> path.getFileName().toString().endsWith("-1.log"))
                    .filter(path -> !path.equals(oldest) && Files.isRegularFile(path)).findFirst().orElseThrow();
            try (var next = logs(5, age ? 100 : 5)) {
                next.write(new byte[3]);
                active.write(new byte[1]);
                assertThat(Files.size(owned)).isEqualTo(4);
                assertThat(oldest).doesNotExist();
                assertThat(Files.readString(legacy)).isEqualTo("previous");
                assertThat(Files.readString(unrelated)).isEqualTo("other");
                assertThat(matchingDirectory).isDirectory();
            }
        }
        assertThat(warnings).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"1,2,7", "20,200,90"})
    void appliesStartupLimits(int file, int total, int days) {
        var properties = new Properties();
        properties.setProperty("audatty.log.maxFileMiB", Integer.toString(file));
        properties.setProperty("audatty.log.maxTotalMiB", Integer.toString(total));
        properties.setProperty("audatty.log.maxAgeDays", Integer.toString(days));
        assertThat(LogRetention.load(properties, warnings::add))
                .isEqualTo(new LogRetention(file * 1_048_576L, total * 1_048_576L, Duration.ofDays(days)));
        assertThat(warnings).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"0,2,7", "3,2,7", "1,3,-2", "1,3,invalid", "1,99999999999,10"})
    void invalidConfigurationUsesSafeDefaults(String file, String total, String days) {
        var settings = new Properties();
        settings.setProperty("audatty.log.maxFileMiB", file);
        settings.setProperty("audatty.log.maxTotalMiB", total);
        settings.setProperty("audatty.log.maxAgeDays", days);
        assertThat(LogRetention.load(settings, warnings::add)).isEqualTo(LogRetention.DEFAULT);
        assertThat(warnings).singleElement().asString().contains("INVALID_LOG_LIMITS", "Using defaults");
    }

    @Test
    void enforcesOldestFirstAcrossRuns() throws Exception {
        try (var logs = logs(4, 100)) {
            logs.write(new byte[4]);
            logs.write(new byte[4]);
        }
        var previous = segments();
        Files.setLastModifiedTime(previous.getFirst(), FileTime.from(NOW.minusSeconds(1)));
        Files.setLastModifiedTime(previous.getLast(), FileTime.from(NOW.minusSeconds(2)));
        try (var next = logs(4, 8)) {
            next.write(new byte[4]);
            assertThat(previous.getFirst()).exists();
            assertThat(previous.getLast()).doesNotExist();
            assertThat(segments()).hasSize(2);
        }
        assertThat(warnings).isEmpty();
    }
}
