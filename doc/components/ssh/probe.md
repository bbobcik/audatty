# SSH Probes

## Overview

This package executes bounded diagnostic commands over separate SSH exec channels without opening a terminal session.

## Interface

- [`SshProbeDefinition`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/probe/SshProbeDefinition.java) describes the command, timeout, risk classification, and parser identifier.
- [`SshProbeExecutor`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/probe/SshProbeExecutor.java) defines probe execution, with [`ApacheMinaSshProbeExecutor`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/probe/ApacheMinaSshProbeExecutor.java) providing the MINA implementation.
- [`StandardProbeCatalog.definitions`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/probe/StandardProbeCatalog.java) lists the fixed probes, and [`StandardProbeCatalog.hasPositiveEvidence`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/probe/StandardProbeCatalog.java) evaluates the fields returned for catalog probes.
- [`SshProbeResult`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/probe/SshProbeResult.java) carries status, elapsed time, any exit code, output byte counts, and parsed fields.

## Invariants

- [`SshProbeDefinition`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/probe/SshProbeDefinition.java) requires a positive timeout and a nonempty command.
- [`ApacheMinaSshProbeExecutor.executePinned`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/probe/ApacheMinaSshProbeExecutor.java) limits pinned execution to catalog probes and delegates fingerprint verification to [`ApacheMinaSshConnectionSetup.openPinnedProbe`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/ApacheMinaSshConnectionSetup.java).
- [`ApacheMinaSshProbeExecutor.executeCommand`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/probe/ApacheMinaSshProbeExecutor.java) counts stdout and stderr, parses bounded stdout for known probes, and clears the temporary output buffer.
- The `ssh-service` probe asks `systemctl` about both `ssh.service` and `sshd.service` and reduces the two answers to one state, which is `active` if either unit runs.
- The `platform-release` probe reduces `/etc/os-release` to `ID` and `VERSION_ID`, such as `rocky 9.4`, and keeps no other line.
- `inactive` is an observation only with exit 3; a recent `systemd` answers exit 4 when neither unit exists, which stays unknown.

## Side Effects

- [`ApacheMinaSshProbeExecutor.execute`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/probe/ApacheMinaSshProbeExecutor.java) contacts the configured SSH endpoint, runs the remote command, logs execution metadata, and closes the connection lease.

## Verification

From the repository root, run `bash ./gradlew :ssh:test` on Linux or macOS, or `./gradlew.bat :ssh:test` on Windows.

### Dedicated development fixture

The no-PTY development job uses a separate, freshly verified direct SSH channel pinned to the current session's known host key.
The disposable fixture installs the v2 supervisor at `/opt/audatty-dev/runner.py`.
It retains the fixed setup recipe and qualifies `fixture-test` in the disposable workspace.
A confirmed stop means the supervisor reaped the direct child.
The operation receipt records final stream byte counts and truncation independently of excerpt approval.
A dedicated workspace and environment carry across recipe calls, with a private agent history location for the instance.
The development job dialog shows status and allows local stop or review of a bounded result.
If the transport ends before an exit record, the job reports an unknown outcome and preserves its operation ID.

### Paired probe comparison

`probes.compare` accepts two distinct, explicitly selected saved profile IDs and one fixed catalog probe ID.
It prepares both targets before opening either connection and rechecks each target before its probe runs.
The comparison returns changed typed fields, source, and observation timestamps.
Missing, timed-out or incompatible observations contain no field diff.
A typed `inactive` state paired with exit 3 is comparable and keeps its original execution status.
The positive canary rule still requires affirmative evidence.
Use `probes.compare_results` to compare two retained observations without contacting SSH.
