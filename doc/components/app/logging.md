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

## Reading recent events

Application log opens at the latest buffered record.
Use Refresh to read a new snapshot while keeping your place, or Jump to latest to select the newest visible record in the current snapshot.
Recording level controls collection.
Show from, Filter text and SSH health ID affect the display only.
Text search uses the buffered message, logger name and stack trace after the existing redaction step.
The SSH health ID is the correlation UUID shared by health events across connection attempts.
It is distinct from the runtime session ID.
Unscoped includes records without explicit health metadata, including other messages about the same connection.
Select All sessions when tracing events across these boundaries.
