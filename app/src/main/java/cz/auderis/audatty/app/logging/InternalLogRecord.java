package cz.auderis.audatty.app.logging;

import java.time.Instant;

public record InternalLogRecord(
        Instant timestamp,
        String threadName,
        String loggerName,
        InternalLogLevel level,
        String message,
        String throwableText,
        boolean retained,
        long estimatedBytes) {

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

    InternalLogRecord retainedCopy() {
        return new InternalLogRecord(
                timestamp,
                threadName,
                loggerName,
                level,
                message,
                throwableText,
                true,
                estimatedBytes);
    }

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
}
