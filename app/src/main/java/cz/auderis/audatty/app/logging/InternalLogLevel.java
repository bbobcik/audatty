package cz.auderis.audatty.app.logging;

/**
 * Enumerates internal log level values used by application logging behavior.
 */

public enum InternalLogLevel {
    TRACE(0),
    DEBUG(10),
    INFO(20),
    WARN(30),
    ERROR(40);

    private final int severity;

    InternalLogLevel(int severity) {
        this.severity = severity;
    }

    /**
     * Creates state from the from logback level representation.
     */
    static InternalLogLevel fromLogbackLevel(ch.qos.logback.classic.Level level) {
        if (level == null) {
            return INFO;
        }
        if (level.isGreaterOrEqual(ch.qos.logback.classic.Level.ERROR)) {
            return ERROR;
        }
        if (level.isGreaterOrEqual(ch.qos.logback.classic.Level.WARN)) {
            return WARN;
        }
        if (level.isGreaterOrEqual(ch.qos.logback.classic.Level.INFO)) {
            return INFO;
        }
        if (level.isGreaterOrEqual(ch.qos.logback.classic.Level.DEBUG)) {
            return DEBUG;
        }
        return TRACE;
    }

    /**
     * Handles the severity operation.
     */
    public int severity() {
        return severity;
    }

    /**
     * Returns whether at least is true for the current state.
     */
    public boolean atLeast(InternalLogLevel other) {
        return severity >= other.severity;
    }
}
