package cz.auderis.audatty.app.logging;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Provides internal log buffer behavior for application logging code.
 */

public final class InternalLogBuffer {

    public static final int DEFAULT_CAPACITY_BYTES = 4 * 1024 * 1024;
    private static final Duration DEFAULT_GROUP_GAP = Duration.ofSeconds(2);

    private final long maxAllMessageBytes;
    private final long maxRetainedMessageBytes;
    private final Duration groupGap;
    private final Deque<InternalLogRecord> allMessages;
    private final Deque<List<InternalLogRecord>> retainedGroups;
    private long allMessageBytes;
    private long retainedMessageBytes;

    public InternalLogBuffer() {
        this(DEFAULT_CAPACITY_BYTES);
    }

    public InternalLogBuffer(long capacityBytes) {
        this(capacityBytes, DEFAULT_GROUP_GAP);
    }

    InternalLogBuffer(long capacityBytes, Duration groupGap) {
        if (capacityBytes < 1024) {
            throw new IllegalArgumentException("Internal log buffer capacity must be at least 1024 bytes");
        }
        this.maxAllMessageBytes = capacityBytes * 3 / 4;
        this.maxRetainedMessageBytes = capacityBytes - maxAllMessageBytes;
        this.groupGap = groupGap == null ? DEFAULT_GROUP_GAP : groupGap;
        this.allMessages = new ArrayDeque<>();
        this.retainedGroups = new ArrayDeque<>();
    }

    /**
     * Handles the append operation.
     */
    public synchronized void append(InternalLogRecord record) {
        if (record == null) {
            return;
        }
        allMessages.add(record);
        allMessageBytes += record.estimatedBytes();
        compactIfNeeded();
    }

    /**
     * Coordinates the compact if needed helper behavior for the surrounding workflow.
     */
    private void compactIfNeeded() {
        while (allMessageBytes > maxAllMessageBytes && !allMessages.isEmpty()) {
            compactOldestAllMessageGroup();
        }
        trimRetainedMessages();
    }

    /**
     * Coordinates the compact oldest all message group helper behavior for the surrounding workflow.
     */
    private void compactOldestAllMessageGroup() {
        List<InternalLogRecord> group = removeOldestAllMessageGroup();
        InternalLogLevel representativeLevel = representativeLevel(group);
        if (representativeLevel.severity() <= InternalLogLevel.DEBUG.severity()) {
            return;
        }
        InternalLogLevel minimumRetainedLevel = representativeLevel == InternalLogLevel.INFO
                ? InternalLogLevel.INFO
                : InternalLogLevel.DEBUG;
        List<InternalLogRecord> retainedGroup = group.stream()
                                                     .filter(record -> record.level()
                                                                             .atLeast(minimumRetainedLevel))
                                                     .map(InternalLogRecord::retainedCopy)
                                                     .toList();
        if (!retainedGroup.isEmpty()) {
            retainedGroups.add(retainedGroup);
            retainedMessageBytes += bytes(retainedGroup);
        }
    }

    /**
     * Coordinates the trim retained messages helper behavior for the surrounding workflow.
     */
    private void trimRetainedMessages() {
        while (retainedMessageBytes > maxRetainedMessageBytes && !retainedGroups.isEmpty()) {
            List<InternalLogRecord> dropped = retainedGroups.removeFirst();
            retainedMessageBytes -= bytes(dropped);
        }
    }

    /**
     * Coordinates the remove oldest all message group helper behavior for the surrounding workflow.
     */
    private List<InternalLogRecord> removeOldestAllMessageGroup() {
        List<InternalLogRecord> group = new ArrayList<>();
        InternalLogRecord previous = null;
        while (!allMessages.isEmpty()) {
            InternalLogRecord current = allMessages.getFirst();
            if (previous != null && !timeAdjacent(previous.timestamp(), current.timestamp())) {
                break;
            }
            group.add(allMessages.removeFirst());
            allMessageBytes -= current.estimatedBytes();
            previous = current;
        }
        return group;
    }

    /**
     * Coordinates the representative level helper behavior for the surrounding workflow.
     */
    private InternalLogLevel representativeLevel(List<InternalLogRecord> group) {
        return group.stream()
                    .map(InternalLogRecord::level)
                    .max(java.util.Comparator.comparingInt(InternalLogLevel::severity))
                    .orElse(InternalLogLevel.INFO);
    }

    private long bytes(List<InternalLogRecord> records) {
        return records.stream()
                      .mapToLong(InternalLogRecord::estimatedBytes)
                      .sum();
    }

    private boolean timeAdjacent(Instant previous, Instant current) {
        return Duration.between(previous, current)
                       .abs()
                       .compareTo(groupGap) <= 0;
    }

    /**
     * Handles the snapshot operation.
     */
    public synchronized InternalLogBufferSnapshot snapshot() {
        List<InternalLogRecord> retained = retainedGroups.stream()
                                                         .flatMap(List::stream)
                                                         .toList();
        return new InternalLogBufferSnapshot(
                List.copyOf(allMessages),
                retained,
                allMessageBytes,
                retainedMessageBytes,
                maxAllMessageBytes,
                maxRetainedMessageBytes);
    }
}
