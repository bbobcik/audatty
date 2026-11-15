package cz.auderis.audatty.app;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** User-consented values for one live attempt; never serialized or exposed through MCP. */
final class SessionCredentialCache {
    static final Duration LIFETIME = Duration.ofMinutes(15);
    private static final int MAX_CHARACTERS = 1024;
    private static final int MAX_ENTRIES = 16;

    private record Entry(char[] value, Instant expires) {}

    private final Map<String, Entry> entries = new HashMap<>();
    private final Clock clock;
    private boolean retired;

    SessionCredentialCache() {
        this(Clock.systemUTC());
    }

    SessionCredentialCache(Clock clock) {
        this.clock = clock;
    }

    synchronized boolean remember(String labelId, char[] value) {
        if (retired || value.length == 0 || value.length > MAX_CHARACTERS) {
            return false;
        }
        expire();
        if (entries.size() == MAX_ENTRIES && !entries.containsKey(labelId)) return false;
        forget(labelId);
        entries.put(labelId, new Entry(value.clone(), clock.instant().plus(LIFETIME)));
        return true;
    }

    synchronized Optional<char[]> remembered(String labelId) {
        expire();
        return Optional.ofNullable(entries.get(labelId)).map(entry -> entry.value().clone());
    }

    synchronized boolean hasRemembered(String labelId) {
        expire();
        return entries.containsKey(labelId);
    }

    synchronized void forget(String labelId) {
        Entry removed = entries.remove(labelId);
        if (removed != null) {
            wipe(removed);
        }
    }

    synchronized void lock() {
        entries.values().forEach(SessionCredentialCache::wipe);
        entries.clear();
    }

    synchronized void retire() {
        retired = true;
        lock();
    }

    synchronized void expire() {
        Instant now = clock.instant();
        entries.values().removeIf(entry -> {
            if (now.isBefore(entry.expires())) {
                return false;
            }
            wipe(entry);
            return true;
        });
    }

    private static void wipe(Entry entry) {
        Arrays.fill(entry.value(), '\0');
    }
}
