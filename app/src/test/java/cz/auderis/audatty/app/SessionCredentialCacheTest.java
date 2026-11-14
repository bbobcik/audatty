package cz.auderis.audatty.app;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class SessionCredentialCacheTest {
    @Test
    void isolatesPurposeAndAttemptAndExpiresRememberedValue() {
        var time = new AtomicReference<>(Instant.parse("2026-01-01T00:00:00Z"));
        var clock = new Clock() {
            @Override public ZoneId getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(ZoneId zone) { return Clock.fixed(time.get(), zone); }
            @Override public Instant instant() { return time.get(); }
        };
        var cache = new SessionCredentialCache(clock);
        var sudo = SessionCredentialCache.Purpose.SUDO;
        var su = SessionCredentialCache.Purpose.SU;
        char[] input = { 'f', 'i', 'x' };
        assertThat(cache.store(sudo, input)).isTrue();
        Arrays.fill(input, '\0');
        char[] recalled = cache.recall(sudo).orElseThrow();
        assertThat(recalled).containsExactly('f', 'i', 'x');
        Arrays.fill(recalled, '\0');
        assertThat(cache.recall(su)).isEmpty();
        assertThat(new SessionCredentialCache(clock).recall(sudo)).isEmpty();
        time.set(time.get().plus(SessionCredentialCache.LIFETIME));
        cache.expire();
        assertThat(cache.recall(sudo)).isEmpty();
    }

    @Test
    void forgetsIndividualValuesAndClearsAllOnLock() {
        var cache = new SessionCredentialCache();
        var sudo = SessionCredentialCache.Purpose.SUDO;
        var su = SessionCredentialCache.Purpose.SU;
        assertThat(cache.store(sudo, new char[2_000])).isFalse();
        cache.store(sudo, new char[] { 'a' });
        cache.store(su, new char[] { 'b' });
        cache.remove(sudo);
        assertThat(cache.available(sudo)).isFalse();
        assertThat(cache.available(su)).isTrue();
        cache.lock();
        assertThat(cache.available(su)).isFalse();
        cache.retire();
        assertThat(cache.store(su, new char[] { 'b' })).isFalse();
    }
}
