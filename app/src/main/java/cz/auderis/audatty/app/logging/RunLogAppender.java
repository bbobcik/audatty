package cz.auderis.audatty.app.logging;

import ch.qos.logback.classic.encoder.PatternLayoutEncoder;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.AppenderBase;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.function.Consumer;

/** AppenderBase serializes writes and guards against recursion when reporting to the other sinks. */
final class RunLogAppender extends AppenderBase<ILoggingEvent> {
    private final RunLogFiles files;
    private final PatternLayoutEncoder encoder;
    private final Clock clock;
    private final Consumer<String> warning;
    private Instant retryAt;
    private Instant summarizeAt;
    private long missed;

    RunLogAppender(RunLogFiles files, PatternLayoutEncoder encoder, Clock clock, Consumer<String> warning) {
        this.files = files;
        this.encoder = encoder;
        this.clock = clock;
        this.warning = warning;
    }

    @Override protected void append(ILoggingEvent event) {
        if (retryAt != null && clock.instant().isBefore(retryAt)) {
            missed++;
            return;
        }
        try {
            files.write(encoder.encode(event));
            if (retryAt != null) {
                retryAt = null;
                warning.accept("Write logs reason=LOG_FILE_RECOVERED missedRecords=" + missed + ". File logging has resumed.");
                missed = 0;
                summarizeAt = null;
            }
        } catch (IOException | SecurityException unavailable) {
            missed++;
            var now = clock.instant();
            retryAt = now.plusSeconds(60);
            closeFiles();
            if (summarizeAt == null || !now.isBefore(summarizeAt)) {
                summarizeAt = now.plusSeconds(300);
                warning.accept("Write logs reason=LOG_FILE_UNAVAILABLE missedRecords=" + missed
                        + ". Check directory permissions and available space. Use Diagnostics while file logging retries.");
            }
        }
    }

    @Override public synchronized void stop() {
        super.stop();
        closeFiles();
        encoder.stop();
    }

    private void closeFiles() {
        try {
            files.close();
        } catch (IOException unavailable) {
            warning.accept("Close logs reason=LOG_CLOSE_FAILED. Check disk health and available space.");
        }
    }
}
