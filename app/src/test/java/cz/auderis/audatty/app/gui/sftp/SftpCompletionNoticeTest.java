package cz.auderis.audatty.app.gui.sftp;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import javax.swing.SwingUtilities;
import java.time.Duration;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static cz.auderis.audatty.app.gui.sftp.SftpCompletionNotice.Operation.COPY;
import static org.assertj.core.api.Assertions.assertThat;

class SftpCompletionNoticeTest {
    @ParameterizedTest
    @CsvSource({"9999,SUCCEEDED,0", "10000,SUCCEEDED,1", "10000,PARTIAL,1", "10000,FAILED,1", "10000,CANCELLED,0"})
    void shouldNotifyOnceAtThreshold(long millis, SftpCompletionNotice.Outcome outcome, int count) throws Exception {
        var clock = new AtomicLong();
        var events = new ArrayList<SftpCompletionNotice.Event>();
        var notices = new SftpCompletionNotice(clock::get, events::add);
        var ticket = notices.started(COPY);
        clock.set(Duration.ofMillis(millis).toNanos());
        ticket.finish(outcome, 1, 0);
        ticket.finish(outcome, 1, 0);

        SwingUtilities.invokeAndWait(() -> assertThat(events).hasSize(count));
    }

    @Test
    void shouldNotActivateWindowOnCompletion() {
        var pulses = new AtomicInteger();
        SftpCompletionNotice.backgroundCue(false, true, pulses::incrementAndGet);
        SftpCompletionNotice.backgroundCue(true, false, pulses::incrementAndGet);
        assertThat(pulses).hasValue(0);
        SftpCompletionNotice.backgroundCue(true, true, pulses::incrementAndGet);
        assertThat(pulses).hasValue(1);
    }
}
