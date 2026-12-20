package cz.auderis.audatty.app.session;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class ShellTrafficTest {
    @ParameterizedTest
    @ValueSource(ints = {0, 1, 3})
    void aggregatesWithoutOverflowOrInventingActivity(int count) {
        var traffic = new ShellTraffic(Clock.fixed(Instant.EPOCH, ZoneOffset.UTC));
        for (int i = 0; i < count; i++) {
            traffic.read(Integer.MAX_VALUE);
            traffic.written(7);
        }
        var time = count == 0 ? null : Instant.EPOCH;
        assertThat(traffic.snapshot()).isEqualTo(new ShellTraffic.Snapshot(count, (long) count * Integer.MAX_VALUE,
                time, count, 7L * count, time));
    }
}
