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
    void isolatesLabelAndAttemptAndExpiresRememberedValue() {
        var time = new AtomicReference<>(Instant.parse("2026-01-01T00:00:00Z"));
        var clock = new Clock() {
            @Override public ZoneId getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(ZoneId zone) { return Clock.fixed(time.get(), zone); }
            @Override public Instant instant() { return time.get(); }
        };
        var cache = new SessionCredentialCache(clock);
        var sudo = "sudo";
        var su = "su";
        char[] input = { 'f', 'i', 'x' };
        assertThat(cache.remember(sudo, input)).isTrue();
        Arrays.fill(input, '\0');
        char[] recalled = cache.remembered(sudo).orElseThrow();
        assertThat(recalled).containsExactly('f', 'i', 'x');
        Arrays.fill(recalled, '\0');
        assertThat(cache.remembered(su)).isEmpty();
        assertThat(new SessionCredentialCache(clock).remembered(sudo)).isEmpty();
        time.set(time.get().plus(SessionCredentialCache.LIFETIME));
        cache.expire();
        assertThat(cache.remembered(sudo)).isEmpty();
    }

    @Test
    void forgetsIndividualValuesAndClearsAllOnLock() {
        var cache = new SessionCredentialCache();
        var sudo = "sudo";
        var su = "su";
        assertThat(cache.remember(sudo, new char[2_000])).isFalse();
        cache.remember(sudo, new char[] { 'a' });
        cache.remember(su, new char[] { 'b' });
        cache.forget(sudo);
        assertThat(cache.hasRemembered(sudo)).isFalse();
        assertThat(cache.hasRemembered(su)).isTrue();
        cache.lock();
        assertThat(cache.hasRemembered(su)).isFalse();
        cache.retire();
        assertThat(cache.remember(su, new char[] { 'b' })).isFalse();
    }
}
