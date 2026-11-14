package cz.auderis.audatty.app;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Optional;

/** User-consented values for one live attempt; never serialized or exposed through MCP. */
final class SessionCredentialCache {
    static final Duration LIFETIME = Duration.ofMinutes(15);
    private static final int MAX_CHARACTERS = 1024;

    enum Purpose {
        SUDO("sudo"), SU("su"), ENABLE("Appliance enable");

        private final String label;

        Purpose(String label) {
            this.label = label;
        }

        @Override public String toString() {
            return label;
        }
    }

    private record Entry(char[] value, Instant expires) {}

    private final EnumMap<Purpose, Entry> entries = new EnumMap<>(Purpose.class);
    private final Clock clock;
    private boolean retired;

    SessionCredentialCache() {
        this(Clock.systemUTC());
    }

    SessionCredentialCache(Clock clock) {
        this.clock = clock;
    }

    synchronized boolean store(Purpose purpose, char[] value) {
        if (retired || value.length == 0 || value.length > MAX_CHARACTERS) {
            return false;
        }
        expire();
        remove(purpose);
        entries.put(purpose, new Entry(value.clone(), clock.instant().plus(LIFETIME)));
        return true;
    }

    synchronized Optional<char[]> recall(Purpose purpose) {
        expire();
        return Optional.ofNullable(entries.get(purpose)).map(entry -> entry.value().clone());
    }

    synchronized boolean available(Purpose purpose) {
        expire();
        return entries.containsKey(purpose);
    }

    synchronized void remove(Purpose purpose) {
        Entry removed = entries.remove(purpose);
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
