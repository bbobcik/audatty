package cz.auderis.audatty.app.logging;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.AppenderBase;

import java.time.Instant;

public final class InternalLogAppender extends AppenderBase<ILoggingEvent> {

    private final InternalLogBuffer buffer;

    public InternalLogAppender(InternalLogBuffer buffer) {
        this.buffer = buffer;
    }

    @Override
    protected void append(ILoggingEvent event) {
        if (event == null || buffer == null) {
            return;
        }
        String message = LogRedactor.redactMessage(event.getLoggerName(), event.getFormattedMessage());
        String throwableText = event.getThrowableProxy() == null
                ? ""
                : LogRedactor.redactThrowable(ThrowableProxyUtil.asString(event.getThrowableProxy()));
        buffer.append(new InternalLogRecord(
                Instant.ofEpochMilli(event.getTimeStamp()),
                event.getThreadName(),
                event.getLoggerName(),
                InternalLogLevel.fromLogbackLevel(event.getLevel()),
                message,
                throwableText,
                false,
                InternalLogRecord.estimate(event.getThreadName(), event.getLoggerName(), message, throwableText)));
    }
}
