package cz.auderis.audatty.app.session;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

class SessionAttentionWatchTest {
    private final AtomicLong time = new AtomicLong();
    private final ArrayList<SessionAttentionWatch.Alert> alerts = new ArrayList<>();
    private final SessionAttentionWatch watch = new SessionAttentionWatch(time::get, alerts::add);

    @ParameterizedTest
    @ValueSource(longs = {29_999, 30_000})
    void requiresTheFullQuietIntervalBeforeAlerting(long quietMillis) {
        watch.arm(true);
        advance(quietMillis);
        watch.output(true, true, true);
        assertThat(alerts).hasSize(quietMillis == 30_000 ? 1 : 0);
    }

    @Test
    void alertsOnceAndOnlyInTheBackground() {
        watch.arm(true);
        watch.foreground(true);
        watch.explicitNotification();
        assertThat(watch.armed()).isTrue();
        watch.foreground(false);
        advance(30_000);
        watch.explicitNotification();
        watch.output(true, true, true);
        assertThat(alerts).hasSize(1);
        assertThat(watch.armed()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(longs = {14_999, 15_000})
    void startsAFreshAcknowledgementIntervalOnEachForegroundVisit(long foregroundMillis) {
        watch.arm(true);
        watch.explicitNotification();
        assertThat(watch.marker()).isEqualTo(SessionAttentionWatch.Marker.PROMINENT);
        watch.foreground(true);
        advance(14_999);
        watch.foreground(false);
        advance(60_000);
        watch.tick();
        assertThat(watch.marker()).isEqualTo(SessionAttentionWatch.Marker.ACKNOWLEDGED);
        watch.foreground(true);
        advance(foregroundMillis);
        watch.tick();
        assertThat(watch.marker()).isEqualTo(foregroundMillis == 15_000
                ? SessionAttentionWatch.Marker.NONE : SessionAttentionWatch.Marker.ACKNOWLEDGED);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void clearsTheMarkerImmediatelyOnKeyboardInputOrRearming(boolean rearm) {
        watch.arm(true);
        watch.explicitNotification();
        watch.foreground(true);
        if (rearm) watch.arm(true);
        else watch.keyboardInput();
        assertThat(watch.marker()).isEqualTo(SessionAttentionWatch.Marker.NONE);
        assertThat(watch.armed()).isEqualTo(rearm);
    }

    private void advance(long millis) {
        time.addAndGet(Duration.ofMillis(millis).toNanos());
    }
}
