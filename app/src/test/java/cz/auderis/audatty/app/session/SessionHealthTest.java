package cz.auderis.audatty.app.session;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

class SessionHealthTest {
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void reportsChangedTrafficOnceAndLinksAttempts(boolean wake) throws Exception {
        var logger = (Logger) LoggerFactory.getLogger(SessionHealthTest.class);
        var events = new ListAppender<ILoggingEvent>();
        events.start();
        logger.addAppender(events);
        try {
            var time = new AtomicLong();
            var health = new SessionHealth(time::get, logger);
            var traffic = new ShellTraffic(Clock.fixed(Instant.EPOCH, ZoneOffset.UTC));
            javax.swing.SwingUtilities.invokeAndWait(() -> {
                health.begin(1, false, 60, traffic);
                time.set(Duration.ofMillis(120).toNanos());
                health.connected();
                traffic.read(123);
                traffic.written(5);
                time.addAndGet(Duration.ofSeconds(300).toNanos());
                health.sample();
                health.sample();
                health.end(wake ? SessionHealth.End.SYSTEM_SLEEP : SessionHealth.End.LOCAL_DISCONNECT);
                health.sample();
                health.begin(2, wake, 60, new ShellTraffic(Clock.systemUTC()));
                health.end(SessionHealth.End.CONNECT_FAILED);
            });
            var lines = events.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
            assertThat(lines).hasSize(6);
            String session = lines.getFirst().split(" ")[2];
            assertThat(lines).allMatch(line -> line.contains(session));
            assertThat(lines.get(2)).contains("event=ACTIVITY", "receivedBytes=123", "sentBytes=5", "connectedMs=300000");
            assertThat(lines.get(3)).contains(wake ? "SYSTEM_SLEEP" : "LOCAL_DISCONNECT", "elapsedMs=300120");
            assertThat(lines.get(4)).contains("attempt=2", wake ? "trigger=WAKE" : "trigger=RECONNECT");
            assertThat(lines.get(5)).contains("CONNECT_FAILED", "receivedBytes=0", "connectedMs=0");
        } finally {
            logger.detachAppender(events);
            events.stop();
        }
    }
}
