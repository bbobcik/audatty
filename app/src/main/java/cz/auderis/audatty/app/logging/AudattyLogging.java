package cz.auderis.audatty.app.logging;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.encoder.PatternLayoutEncoder;
import ch.qos.logback.core.ConsoleAppender;
import ch.qos.logback.core.CoreConstants;
import ch.qos.logback.core.FileAppender;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Provides audatty logging behavior for application logging code.
 */

public final class AudattyLogging {

    private static final String CONSOLE_PATTERN = "%d{HH:mm:ss.SSS} %-5level [%thread] %logger - %redactedMsg%n%redactedEx";
    private static final String FILE_PATTERN = "%d{yyyy-MM-dd HH:mm:ss.SSS} %-5level [%thread] %logger - %redactedMsg%n%redactedEx";
    private static final DateTimeFormatter RUN_TIMESTAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private static final InternalLogBuffer INTERNAL_LOG_BUFFER = new InternalLogBuffer();
    private static volatile boolean bootstrapped;
    private static volatile InternalLogLevel recordingLevel = InternalLogLevel.INFO;
    private static long generation;

    public static InternalLogLevel recordingLevel() {
        return recordingLevel;
    }

    /** Keep third-party logging at INFO or lower verbosity, including during troubleshooting. */
    public static synchronized void recordAt(InternalLogLevel level) {
        if (level != InternalLogLevel.INFO && level != InternalLogLevel.DEBUG && level != InternalLogLevel.TRACE) {
            throw new IllegalArgumentException("Expected INFO, DEBUG or TRACE");
        }
        if (!(LoggerFactory.getILoggerFactory() instanceof LoggerContext context)) return;
        var logger = context.getLogger("cz.auderis.audatty");
        logger.setLevel(Level.valueOf(level.name()));
        recordingLevel = level;
        long token = ++generation;
        logger.info("Diagnostic recording level={} durationMinutes={}", level, level == InternalLogLevel.INFO ? 0 : 15);
        if (level != InternalLogLevel.INFO) {
            CompletableFuture.delayedExecutor(15, TimeUnit.MINUTES).execute(() -> expire(token));
        }
    }

    private static synchronized void expire(long token) {
        if (token == generation) recordAt(InternalLogLevel.INFO);
    }

    private AudattyLogging() {
    }

    /**
     * Handles the bootstrap operation.
     */
    public static synchronized void bootstrap(Path logDirectory) {
        if (bootstrapped) {
            return;
        }
        if (!(LoggerFactory.getILoggerFactory() instanceof LoggerContext context)) {
            bootstrapped = true;
            return;
        }
        context.reset();
        SshLibraryEventFilter sshLibraryFilter = new SshLibraryEventFilter();
        sshLibraryFilter.start();
        context.addTurboFilter(sshLibraryFilter);
        context.getLogger(SshLibraryEventFilter.SSHD).setLevel(Level.OFF);
        context.getLogger(SshLibraryEventFilter.MINA).setLevel(Level.OFF);
        registerRedactionConverters(context);

        ConsoleAppender<ch.qos.logback.classic.spi.ILoggingEvent> consoleAppender = consoleAppender(context);
        FileAppender<ch.qos.logback.classic.spi.ILoggingEvent> fileAppender = fileAppender(context, logDirectory);
        InternalLogAppender internalLogAppender = internalLogAppender(context);

        ch.qos.logback.classic.Logger rootLogger = context.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
        rootLogger.setLevel(Level.INFO);
        rootLogger.addAppender(consoleAppender);
        rootLogger.addAppender(fileAppender);
        rootLogger.addAppender(internalLogAppender);
        context.getLogger("cz.auderis.audatty")
               .setLevel(Level.INFO);
        bootstrapped = true;
    }

    /**
     * Coordinates the console appender helper behavior for the surrounding workflow.
     */
    private static void registerRedactionConverters(LoggerContext context) {
        @SuppressWarnings("unchecked")
        Map<String, String> ruleRegistry = (Map<String, String>) context.getObject(CoreConstants.PATTERN_RULE_REGISTRY);
        if (ruleRegistry == null) {
            ruleRegistry = new HashMap<>();
            context.putObject(CoreConstants.PATTERN_RULE_REGISTRY, ruleRegistry);
        }
        ruleRegistry.put("redactedMsg", RedactedMessageConverter.class.getName());
        ruleRegistry.put("redactedEx", RedactedThrowableConverter.class.getName());
    }

    private static ConsoleAppender<ch.qos.logback.classic.spi.ILoggingEvent> consoleAppender(LoggerContext context) {
        ConsoleAppender<ch.qos.logback.classic.spi.ILoggingEvent> appender = new ConsoleAppender<>();
        appender.setName("CONSOLE");
        appender.setContext(context);
        appender.setEncoder(encoder(context, CONSOLE_PATTERN));
        appender.start();
        return appender;
    }

    /**
     * Coordinates the file appender helper behavior for the surrounding workflow.
     */
    private static FileAppender<ch.qos.logback.classic.spi.ILoggingEvent> fileAppender(LoggerContext context, Path logDirectory) {
        Path logPath = logDirectory.resolve("audatty-" + RUN_TIMESTAMP.format(LocalDateTime.now()) + ".log");
        try {
            Files.createDirectories(logPath.getParent());
        } catch (java.io.IOException exception) {
            throw new IllegalStateException("Cannot create Audatty log directory " + logPath.getParent(), exception);
        }
        FileAppender<ch.qos.logback.classic.spi.ILoggingEvent> appender = new FileAppender<>();
        appender.setName("RUN_FILE");
        appender.setContext(context);
        appender.setFile(logPath.toString());
        appender.setAppend(false);
        appender.setEncoder(encoder(context, FILE_PATTERN));
        appender.start();
        return appender;
    }

    /**
     * Coordinates the internal log appender helper behavior for the surrounding workflow.
     */
    private static InternalLogAppender internalLogAppender(LoggerContext context) {
        InternalLogAppender appender = new InternalLogAppender(INTERNAL_LOG_BUFFER);
        appender.setName("INTERNAL_RING_BUFFER");
        appender.setContext(context);
        appender.start();
        return appender;
    }

    /**
     * Coordinates the encoder helper behavior for the surrounding workflow.
     */
    private static PatternLayoutEncoder encoder(LoggerContext context, String pattern) {
        PatternLayoutEncoder encoder = new PatternLayoutEncoder();
        encoder.setContext(context);
        encoder.setPattern(pattern);
        encoder.start();
        return encoder;
    }

    /**
     * Handles the internal log buffer operation.
     */
    public static InternalLogBuffer internalLogBuffer() {
        return INTERNAL_LOG_BUFFER;
    }
}
