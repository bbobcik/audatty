package cz.auderis.audatty.app.logging;

import java.time.Duration;
import java.util.Properties;
import java.util.function.Consumer;

/** Startup policy, in bytes internally so rotation never depends on character counts. */
record LogRetention(long fileBytes, long totalBytes, Duration age) {
    private static final long MIB = 1024 * 1024;
    static final LogRetention DEFAULT = new LogRetention(10 * MIB, 100 * MIB, Duration.ofDays(30));

    LogRetention {
        if (fileBytes <= 0 || totalBytes < fileBytes || age.isZero() || age.isNegative()) {
            throw new IllegalArgumentException("Invalid log limits");
        }
    }

    static LogRetention load(Properties properties, Consumer<String> warning) {
        try {
            return new LogRetention(
                    number(properties, "maxFileMiB", DEFAULT.fileBytes / MIB) * MIB,
                    number(properties, "maxTotalMiB", DEFAULT.totalBytes / MIB) * MIB,
                    Duration.ofDays(number(properties, "maxAgeDays", DEFAULT.age.toDays())));
        } catch (IllegalArgumentException invalid) {
            warning.accept("Configure logs reason=INVALID_LOG_LIMITS. Using defaults. Set positive whole numbers "
                    + "for audatty.log.maxFileMiB, maxTotalMiB and maxAgeDays with total at least file size.");
            return DEFAULT;
        }
    }

    private static long number(Properties properties, String key, long fallback) {
        String value = properties.getProperty("audatty.log." + key);
        return value == null ? fallback : Integer.parseInt(value.strip());
    }
}
