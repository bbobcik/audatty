package cz.auderis.audatty.app.logging;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.turbo.TurboFilter;
import ch.qos.logback.core.spi.FilterReply;
import org.slf4j.Marker;

/**
 * Rejects SSH library events before Logback creates or formats an event.
 * Authentication runs asynchronously, and both auth and transport loggers can see
 * credential data. Audatty emits its own bounded diagnostics for those stages.
 */
final class SshLibraryEventFilter extends TurboFilter {
    static final String SSHD = "org.apache.sshd";
    static final String MINA = "org.apache.mina";

    @Override
    public FilterReply decide(Marker marker, Logger logger, Level level, String format, Object[] args, Throwable failure) {
        String name = logger.getName();
        return inNamespace(name, SSHD) || inNamespace(name, MINA) ? FilterReply.DENY : FilterReply.NEUTRAL;
    }

    private static boolean inNamespace(String logger, String namespace) {
        return logger.equals(namespace) || logger.startsWith(namespace + ".");
    }
}
