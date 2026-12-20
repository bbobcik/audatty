# ADR 0016: Internal Logging Buffer

## Status

Accepted.

## Date

2026-05-29

## Context

Audatty needs diagnostics that are available inside the running application, not only in the external console or file
log.
The GUI log viewer will need a bounded source of recent log records.
The buffer must preserve useful problem context without becoming an unbounded transcript or leaking sensitive values.

## Decision

Audatty configures Logback programmatically during application startup.
The application entry point bootstraps logging before normal startup logs, Guice injector creation, or module
provisioning.
The bootstrap installs console, per-run file, and internal-memory appenders.
Record INFO and above by default.
Operators can enable DEBUG or TRACE for the Audatty namespace for fifteen minutes independently of the viewer filter.
Keep library logging restrictions in force at every recording level.
Use deques for eviction to avoid shifting the remaining records as each old record is removed.
Accumulate shell read and completed write counts, byte totals and last activity times per connection attempt.
Exclude desktop sudo responses from write counters and never pass payloads to the counters.
Record SSH health as key-value events in the redacted application log.
A generated session identifier groups attempts without using the remote address, username or credentials.
Record initial, reconnect and wake attempts, effective keepalive, connection establishment, changed traffic at five-minute intervals and a final snapshot at retirement.
Elapsed and connected durations use the monotonic clock.
The last read and write use UTC.
Summarize repeated shell timeout warnings per attempt on subsequent prompts at most once every five minutes and at change, recovery or retirement.
Do not count UI reads, infer recovery from leaving a prompt, or suppress unrelated failures and audit events.
The existing redaction converters remain part of console and file formatting.
The file appender rotates encoded records together and keeps a separate run identifier for concurrent starts.
Use exclusive locks outside the log data range so retention can identify active files while readers can inspect them.
Only files with the managed naming convention participate in [retention](../configuration/options.md#application-log-rotation-and-retention).
Check age and total space at each new segment and leave existing timestamp-only logs outside automated cleanup.
Report file failures to the console and internal buffer without storing unsent payloads for replay.
The internal-memory appender redacts formatted messages and throwable text before storing records.

SSH authentication diagnostics cross a stricter boundary before those appenders.
Audatty sets the Apache SSHD and MINA namespaces to `OFF` and rejects their logging calls before Logback creates an event, even if a logger level is increased.
Transport and authentication logger names overlap in what they can observe, so this policy does not attempt to identify or replace credentials in individual message formats.
In particular, a selected password can also become a keyboard-interactive response, and server prompts, banners, or disconnect errors can contain arbitrary text.
Shell, SFTP, and no-PTY probes report their purpose, authentication outcome, and a fixed reason when authentication fails.
These paths discard the underlying authentication exception text, causes, and suppressed failures before returning an error to the application.
Key-loader parser errors are also reported without parser details.
Terminal communication capture observes shell-channel traffic after SSH login and has its own policy in [ADR 0021](0021-live-raw-communication-diagnostics.md).

The internal memory store is a bounded ring-style buffer with a default total capacity of 4 MiB.
The capacity is split into two logical areas.
The all-message area receives fresh records and owns 75 percent of the capacity.
The retained area owns 25 percent of the capacity.

When the all-message area exceeds its capacity, old records are compacted by time-adjacent groups.
The representative level of a group is the highest log level present in that group.
Groups whose representative level is `DEBUG` or lower are discarded.
Groups whose representative level is `INFO` drop `TRACE` and `DEBUG` records, then move the remaining records to
retained storage.
Groups whose representative level is `WARN` or `ERROR` drop `TRACE` records, then move the remaining records to retained
storage.
When retained storage exceeds its capacity, the oldest retained groups are dropped.

The buffer exposes snapshots for future GUI and diagnostic surfaces.
Snapshots include fresh all-message records, retained records, byte counters, and capacity counters.
The buffer does not expose mutable internal lists.

Audatty exposes the internal buffer through a modal diagnostics viewer under `Help -> Diagnostics`.
The viewer displays records in a brief table, supports a log-level threshold filter, color-codes levels, and indicates
records with stack traces in the level column.
Detailed fields such as logger and thread are shown in the record detail dialog.
Stack traces are shown only in the record detail dialog so that the table stays readable.

## Consequences

The programmatic bootstrap makes startup logging independent of an external Logback XML file.
The application can inspect recent diagnostics without reading log files from disk.
Important warning and error context can survive longer than low-level trace noise.
The compaction policy is approximate because it uses estimated record sizes rather than JVM object sizes.
Future GUI log viewers should consume `InternalLogBufferSnapshot` rather than depending on Logback internals.
The first GUI log viewer follows that boundary and does not read Logback files or appenders directly.

## Validation

Unit tests cover group-level compaction for debug-only, info-level, warning-level, and retained-overflow scenarios.
Unit tests cover diagnostics table filtering and stack-trace presence detection.
The launch smoke test confirms the early bootstrap still emits console logs during command startup, Guice creation,
module binding, and main-window creation.
The SSH telemetry regression uses isolated child JVMs and disposable loopback SSH servers that accept either password or keyboard-interactive authentication.
It checks rejection followed by successful retry for shell, SFTP, and no-PTY probe calls.
It checks console, per-run file, internal records including throwable text, and the MCP internal log projection for synthetic credentials.
It also checks that the console still reports a safe authentication outcome and the shell timeline retains the failure stage and reason.
Preview acceptance repeats these sink checks using the installed Windows artifact with bundled Java and a fresh disposable profile.
