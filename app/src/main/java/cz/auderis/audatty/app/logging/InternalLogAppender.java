package cz.auderis.audatty.app.logging;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.AppenderBase;
import lombok.RequiredArgsConstructor;

import java.time.Instant;

/**
 * Provides internal log appender behavior for application logging code.
 */

@RequiredArgsConstructor
public final class InternalLogAppender extends AppenderBase<ILoggingEvent> {

    private final InternalLogBuffer buffer;

    /**
     * {@inheritDoc}
     */
    @Override
    protected void append(ILoggingEvent event) {
        if (event == null || buffer == null) {
            return;
        }
        String message = LogRedactor.redactMessage(event.getLoggerName(), event.getFormattedMessage());
        String throwableText = event.getThrowableProxy() == null
                ? ""
                : LogRedactor.redactThrowable(ThrowableProxyUtil.asString(event.getThrowableProxy()));
        java.util.UUID healthId = null;
        if (event.getKeyValuePairs() != null) {
            for (var pair : event.getKeyValuePairs()) {
                if ("sshHealthId".equals(pair.key) && pair.value instanceof java.util.UUID uuid) healthId = uuid;
            }
        }
        buffer.append(new InternalLogRecord(
                Instant.ofEpochMilli(event.getTimeStamp()),
                event.getThreadName(),
                event.getLoggerName(),
                InternalLogLevel.fromLogbackLevel(event.getLevel()),
                message,
                throwableText,
                false,
                InternalLogRecord.estimate(event.getThreadName(), event.getLoggerName(), message, throwableText)
                        + (healthId == null ? 0 : 32), healthId));
    }
}
