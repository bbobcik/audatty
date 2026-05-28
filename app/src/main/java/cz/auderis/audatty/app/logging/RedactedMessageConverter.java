package cz.auderis.audatty.app.logging;

import ch.qos.logback.classic.pattern.ClassicConverter;
import ch.qos.logback.classic.spi.ILoggingEvent;

public final class RedactedMessageConverter extends ClassicConverter {

    @Override
    public String convert(ILoggingEvent event) {
        return LogRedactor.redactMessage(event.getLoggerName(), event.getFormattedMessage());
    }
}
