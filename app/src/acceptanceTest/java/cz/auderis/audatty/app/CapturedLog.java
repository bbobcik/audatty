package cz.auderis.audatty.app;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.slf4j.LoggerFactory;

import java.util.List;

/** Collects the warnings of the application packages until it is closed. */
final class CapturedLog implements AutoCloseable {
    private final Logger logger = (Logger) LoggerFactory.getLogger("cz.auderis.audatty.app");
    private final ListAppender<ILoggingEvent> events = new ListAppender<>();

    CapturedLog() {
        events.start();
        logger.addAppender(events);
    }

    /** The complete text of each warning about an operation, in order. */
    List<String> failures(String operation) {
        return List.copyOf(events.list).stream().filter(event -> event.getLevel().isGreaterOrEqual(Level.WARN))
                .map(ILoggingEvent::getFormattedMessage).filter(message -> message.startsWith(operation + " failed ")).toList();
    }

    @Override public void close() {
        logger.detachAppender(events);
        events.stop();
    }
}
