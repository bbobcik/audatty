package cz.auderis.audatty.app.logging;

import java.time.Instant;

/**
 * Carries internal log record data across application logging boundaries.
 */

public record InternalLogRecord(
        Instant timestamp,
        String threadName,
        String loggerName,
        InternalLogLevel level,
        String message,
        String throwableText,
        boolean retained,
        long estimatedBytes,
        java.util.UUID healthId) {

    public InternalLogRecord(Instant timestamp, String threadName, String loggerName, InternalLogLevel level,
                             String message, String throwableText, boolean retained, long estimatedBytes) {
        this(timestamp, threadName, loggerName, level, message, throwableText, retained, estimatedBytes, null);
    }

    public InternalLogRecord {
        timestamp = timestamp == null ? Instant.EPOCH : timestamp;
        threadName = threadName == null ? "" : threadName;
        loggerName = loggerName == null ? "" : loggerName;
        level = level == null ? InternalLogLevel.INFO : level;
        message = message == null ? "" : message;
        throwableText = throwableText == null ? "" : throwableText;
        estimatedBytes = estimatedBytes <= 0
                ? estimate(threadName, loggerName, message, throwableText)
                : estimatedBytes;
    }

    /**
     * Coordinates the estimate helper behavior for the surrounding workflow.
     */
    static long estimate(String threadName, String loggerName, String message, String throwableText) {
        return 96L
                + charBytes(threadName)
                + charBytes(loggerName)
                + charBytes(message)
                + charBytes(throwableText);
    }

    private static long charBytes(String value) {
        return value == null ? 0 : value.length() * 2L;
    }

    /**
     * Coordinates the retained copy helper behavior for the surrounding workflow.
     */
    InternalLogRecord retainedCopy() {
        return new InternalLogRecord(
                timestamp,
                threadName,
                loggerName,
                level,
                message,
                throwableText,
                true,
                estimatedBytes, healthId);
    }
}
