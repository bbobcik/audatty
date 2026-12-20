package cz.auderis.audatty.app.logging;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/** Serial access from the appender. Only manage files written with the locking protocol. */
final class RunLogFiles implements AutoCloseable {
    private static final Pattern MANAGED = Pattern.compile("audatty-[0-9]{8}-[0-9]{6}-[0-9a-f]{32}-[0-9]+\\.log");
    // Lock beyond the data so a log viewer can still read the entire file on Windows.
    private static final long LOCK_OFFSET = Long.MAX_VALUE - 1;
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", java.util.Locale.ROOT);
    private final Path directory;
    private final LogRetention limits;
    private final Clock clock;
    private final Consumer<String> warning;
    private final String prefix;
    private int index;
    private FileChannel output;
    private Instant rotateAt;
    private long size;

    RunLogFiles(Path directory, LogRetention limits, Clock clock, Consumer<String> warning) {
        this.directory = directory;
        this.limits = limits;
        this.clock = clock;
        this.warning = warning;
        prefix = "audatty-" + STAMP.withZone(clock.getZone()).format(clock.instant()) + "-"
                + UUID.randomUUID().toString().replace("-", "") + "-";
    }

    void write(byte[] record) throws IOException {
        Instant now = clock.instant();
        if (output == null || (size > 0 && size + record.length > limits.fileBytes()) || !now.isBefore(rotateAt)) {
            rotate(now);
        }
        var bytes = ByteBuffer.wrap(record);
        while (bytes.hasRemaining()) output.write(bytes);
        size += record.length;
    }

    private void rotate(Instant now) throws IOException {
        close();
        Files.createDirectories(directory);
        Path path = directory.resolve(prefix + ++index + ".log");
        var channel = FileChannel.open(path, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        try {
            if (channel.tryLock(LOCK_OFFSET, 1, false) == null) throw new IOException("Log in use");
        } catch (IOException | RuntimeException failure) {
            channel.close();
            throw failure;
        }
        output = channel;
        size = 0;
        rotateAt = now.plus(1, ChronoUnit.DAYS);
        try {
            prune(path, now.minus(limits.age()));
        } catch (IOException | DirectoryIteratorException | SecurityException unavailable) {
            warning.accept("Rotate logs reason=LOG_RETENTION_FAILED. Check log directory permissions and available space.");
        }
    }

    private record Segment(Path path, Instant modified, long bytes) {}

    private void prune(Path current, Instant cutoff) throws IOException {
        var segments = new ArrayList<Segment>();
        long total = limits.fileBytes(); // reserve space for the new segment
        try (var files = Files.newDirectoryStream(directory, "audatty-*.log")) {
            for (var file : files) {
                if (current.equals(file) || !MANAGED.matcher(file.getFileName().toString()).matches()) continue;
                try {
                    var attrs = Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                    if (!attrs.isRegularFile() || attrs.isSymbolicLink()) continue;
                    segments.add(new Segment(file, attrs.lastModifiedTime().toInstant(), attrs.size()));
                    total += attrs.size();
                } catch (NoSuchFileException removedConcurrently) {
                    // Another process already pruned this segment.
                }
            }
        }
        segments.sort(Comparator.comparing(Segment::modified).thenComparing(Segment::path));
        boolean failed = false;
        for (var segment : segments) {
            if (total <= limits.totalBytes() && segment.modified().isAfter(cutoff)) break;
            try (var file = FileChannel.open(segment.path(), StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
                 var lock = file.tryLock(LOCK_OFFSET, 1, false)) {
                if (lock != null) {
                    Files.delete(segment.path());
                    total -= segment.bytes();
                }
            } catch (OverlappingFileLockException active) {
                // Another appender in this JVM owns the file.
            } catch (NoSuchFileException removedConcurrently) {
                total -= segment.bytes();
            } catch (IOException unavailable) {
                failed = true;
            }
        }
        if (failed) throw new IOException("Log retention incomplete");
    }

    @Override public void close() throws IOException {
        var channel = output;
        output = null;
        if (channel != null) channel.close();
    }
}
