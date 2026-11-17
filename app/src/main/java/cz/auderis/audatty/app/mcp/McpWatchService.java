package cz.auderis.audatty.app.mcp;

import cz.auderis.audatty.mcp.api.McpClientIdentity;
import cz.auderis.audatty.mcp.api.McpWatch.Event;
import cz.auderis.audatty.mcp.api.McpWatch.Kind;
import cz.auderis.audatty.mcp.api.McpWatch.Page;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

final class McpWatchService {
    private static final Duration TTL = Duration.ofMinutes(10);
    private final Clock clock;
    private final LinkedHashMap<Key, Journal> journals = new LinkedHashMap<>();
    private final LinkedHashMap<String, Watch> watches = new LinkedHashMap<>();

    McpWatchService(Clock clock) { this.clock = clock; }

    public synchronized void register(String sessionId, String operationId, Predicate<McpClientIdentity> canObserve) {
        journal(new Key(sessionId, operationId)).canObserve = canObserve;
    }

    public synchronized List<String> list(String sessionId, McpClientIdentity client) {
        expire();
        if (!client.allowsControl()) return List.of();
        return journals.entrySet().stream().filter(entry -> entry.getKey().sessionId().equals(sessionId)
                && entry.getValue().canObserve.test(client))
                .map(entry -> entry.getKey().operationId()).toList();
    }

    public synchronized String start(String sessionId, String operationId, McpClientIdentity client) {
        expire();
        var key = new Key(sessionId, operationId);
        var journal = journals.get(key);
        if (journal == null || !client.allowsControl() || !journal.canObserve.test(client)) return "";
        for (var entry : watches.entrySet()) {
            if (entry.getValue().journal() == journal && entry.getValue().client() == client) return entry.getKey();
        }
        if (watches.size() >= 32) return "";
        String id = UUID.randomUUID().toString();
        watches.put(id, new Watch(client, journal, clock.instant().plus(TTL)));
        return id;
    }

    public synchronized void publish(String sessionId, Event event) {
        var journal = journal(new Key(sessionId, event.operationId()));
        if (journal.terminal != null) return;
        var item = new Event(++journal.cursor, event.operationId(), event.kind(), event.observedAt(),
                event.source(), event.confidence(), event.evidence(), event.evidenceStatus());
        journal.events.addLast(item);
        if (journal.events.size() > 64) journal.events.removeFirst();
        if (item.kind() != Kind.OPERATOR_ATTENTION) journal.terminal = item;
        notifyAll();
    }

    public synchronized Page read(String id, long afterCursor, McpClientIdentity client) {
        expire();
        var watch = watches.get(id);
        if (watch == null || watch.client() != client || !client.allowsControl()
                || !watch.journal().canObserve.test(client)) {
            return new Page("", List.of(), 0, false, null, "WATCH_UNAVAILABLE");
        }
        var journal = watch.journal();
        long cursor = Math.clamp(afterCursor, 0, journal.cursor);
        boolean gap = !journal.events.isEmpty() && cursor < journal.events.getFirst().cursor() - 1;
        var events = journal.events.stream().filter(event -> event.cursor() > cursor).limit(32).toList();
        return new Page(id, events, events.isEmpty() ? cursor : events.getLast().cursor(), gap, journal.terminal, "OK");
    }

    synchronized Page waitFor(String id, long cursor, Duration timeout, McpClientIdentity client) {
        long deadline = System.nanoTime() + Math.clamp(timeout.toMillis(), 0, 5000) * 1_000_000L;
        Page page = read(id, cursor, client);
        while ("OK".equals(page.reasonCode()) && page.events().isEmpty() && page.terminalEvent() == null) {
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0) break;
            try {
                TimeUnit.NANOSECONDS.timedWait(this, remaining);
            } catch (InterruptedException failure) {
                Thread.currentThread().interrupt();
                break;
            }
            page = read(id, cursor, client);
        }
        return read(id, cursor, client);
    }

    private Journal journal(Key key) {
        expire();
        var journal = journals.computeIfAbsent(key, ignored -> new Journal(clock.instant().plus(TTL)));
        if (journals.size() > 64) {
            var candidates = journals.values().iterator();
            while (candidates.hasNext()) {
                var candidate = candidates.next();
                if (!inUse(candidate)) {
                    candidates.remove();
                    break;
                }
            }
        }
        return journal;
    }

    private void expire() {
        var now = clock.instant();
        watches.values().removeIf(watch -> !now.isBefore(watch.expiresAt()));
        journals.values().removeIf(journal -> !now.isBefore(journal.expiresAt) && !inUse(journal));
    }

    private boolean inUse(Journal journal) {
        return watches.values().stream().anyMatch(watch -> watch.journal() == journal);
    }

    private record Key(String sessionId, String operationId) {}
    private record Watch(McpClientIdentity client, Journal journal, Instant expiresAt) {}

    private static final class Journal {
        final Instant expiresAt;
        final ArrayDeque<Event> events = new ArrayDeque<>();
        Predicate<McpClientIdentity> canObserve = ignored -> false;
        long cursor;
        Event terminal;

        Journal(Instant expiresAt) { this.expiresAt = expiresAt; }
    }
}
