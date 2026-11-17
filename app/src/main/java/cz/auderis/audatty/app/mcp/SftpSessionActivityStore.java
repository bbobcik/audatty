package cz.auderis.audatty.app.mcp;

import cz.auderis.audatty.app.sftp.SftpTransferActivity;

import cz.auderis.audatty.mcp.api.McpSftpActivity;

import java.time.Clock;
import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

final class SftpSessionActivityStore {
    private static final int SESSION_LIMIT = 32;
    private static final int APP_LIMIT = 256;
    private final Clock clock;
    private final LinkedHashMap<String, Journal> sessions = new LinkedHashMap<>();
    private int count;
    private long sequence;

    private record Entry(long sequence, McpSftpActivity.Event event) {}
    private record Journal(Object attempt, BooleanSupplier current, ArrayDeque<Entry> events) {}

    SftpSessionActivityStore(Clock clock) { this.clock = clock; }

    synchronized Consumer<SftpTransferActivity> capture(String session, Object attempt, BooleanSupplier current) {
        if (attempt == null || !current.getAsBoolean()) return ignored -> {};
        var journal = sessions.get(session);
        if (journal == null || journal.attempt() != attempt || !journal.current().getAsBoolean()) {
            invalidate(session);
            journal = new Journal(attempt, current, new ArrayDeque<>());
            sessions.put(session, journal);
            if (sessions.size() > APP_LIMIT) invalidate(sessions.firstEntry().getKey());
        }
        var admitted = journal;
        return activity -> publish(session, admitted, activity);
    }

    synchronized List<McpSftpActivity.Event> list(String session, Object attempt) {
        var journal = sessions.get(session);
        if (journal == null || journal.attempt() != attempt) return List.of();
        if (!journal.current().getAsBoolean()) {
            invalidate(session);
            return List.of();
        }
        return journal.events().stream().map(Entry::event).toList();
    }

    synchronized void invalidate(String session) {
        var journal = sessions.remove(session);
        if (journal != null) count -= journal.events().size();
    }

    private synchronized void publish(String session, Journal journal, SftpTransferActivity activity) {
        if (sessions.get(session) != journal || !journal.current().getAsBoolean()) return;
        if (!"UPLOAD".equals(activity.direction()) && !"DOWNLOAD".equals(activity.direction())) return;
        switch (activity.status()) {
            case "STARTED", "COMPLETED", "FAILED", "CANCELLED" -> { }
            default -> { return; }
        }
        journal.events().addFirst(new Entry(++sequence, new McpSftpActivity.Event(clock.instant(),
                activity.direction(), activity.status(), activity.transferredBytes(),
                activity.totalBytes() < 0 ? null : activity.totalBytes())));
        count++;
        if (journal.events().size() > SESSION_LIMIT) {
            journal.events().removeLast();
            count--;
        }
        if (count > APP_LIMIT) {
            var oldest = sessions.entrySet().stream().filter(entry -> !entry.getValue().events().isEmpty())
                    .min(java.util.Comparator.comparingLong(entry -> entry.getValue().events().getLast().sequence()))
                    .orElseThrow();
            var events = oldest.getValue().events();
            events.removeLast();
            count--;
            if (events.isEmpty()) invalidate(oldest.getKey());
        }
    }
}
