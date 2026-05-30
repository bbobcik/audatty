package cz.auderis.audatty.app.logging;

import ch.qos.logback.classic.pattern.ClassicConverter;
import ch.qos.logback.classic.spi.ILoggingEvent;

/**
 * Provides redacted message converter behavior for application logging code.
 */

public final class RedactedMessageConverter extends ClassicConverter {

    /**
     * {@inheritDoc}
     */
    @Override
    public String convert(ILoggingEvent event) {
        return LogRedactor.redactMessage(event.getLoggerName(), event.getFormattedMessage());
    }
}
