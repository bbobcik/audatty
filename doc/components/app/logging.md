# Application Logging

## Overview

This package configures application logging and exposes redacted diagnostics for local inspection.

## Interface

- [`AudattyLogging.bootstrap`](../../../app/src/main/java/cz/auderis/audatty/app/logging/AudattyLogging.java) configures Logback using the log directory supplied by application startup, and `internalLogBuffer` exposes the diagnostic buffer.
- [`InternalLogBuffer.snapshot`](../../../app/src/main/java/cz/auderis/audatty/app/logging/InternalLogBuffer.java) returns an [`InternalLogBufferSnapshot`](../../../app/src/main/java/cz/auderis/audatty/app/logging/InternalLogBufferSnapshot.java) of recent and retained log messages.
- [`InternalLogAppender.append`](../../../app/src/main/java/cz/auderis/audatty/app/logging/InternalLogAppender.java), [`RedactedMessageConverter`](../../../app/src/main/java/cz/auderis/audatty/app/logging/RedactedMessageConverter.java), and [`RedactedThrowableConverter`](../../../app/src/main/java/cz/auderis/audatty/app/logging/RedactedThrowableConverter.java) apply redaction at the logging sinks.

## Invariants

- `AudattyLogging.bootstrap` guards initialization against repeated calls, retaining the directory from the first call.
- `InternalLogBuffer` synchronizes changes and enforces its capacity policy while retaining groups of diagnostically relevant messages.

## Side Effects

- The bootstrap configures the global Logback context and installs console, per-run file, and internal buffer appenders.
- `AudattyLogging` creates the log directory when needed.

## Verification

From the repository root, run `bash ./gradlew :app:test` on Linux or `./gradlew.bat :app:test` on Windows.
