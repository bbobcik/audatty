# SSH session liveness implementation plan

**Goal** — Keep idle interactive shells open past ten minutes, use a 240-minute internal heartbeat by default and explain unexpected disconnects.

**Architecture** — Apply independent idle and heartbeat policies to each interactive SSH transport.
Capture a safe reason at the SSH boundary and let the application present it once.

**Tech stack** — Java 25, Apache MINA SSHD 2.20.1, Swing, JUnit Jupiter and AssertJ.

**Spec** — The behavior below extends [ADR 0012, phase 5B](adr/0012-phase-5-network-power-features.md) and [SSH keepalive settings](configuration/options.md#ssh-keepalive-settings).

## Approved behavior

Three observed disconnects followed the last shell read by 600.036 to 600.995 seconds.
This matches MINA's default idle timeout, though the old logs cannot establish the initiator.
Other drops coincided with Windows network loss even with one-minute heartbeats.

| Interactive shell | Local inactivity cutoff | SSH IGNORE interval |
|---|---|---|
| No profile or no custom interval enabled | Disabled | 240 minutes (14,400 seconds) |
| Custom interval enabled | Disabled | Existing profile value in seconds |
| Reconnect | Reapply policy | Resolve once for the new session |

The four hours are the time between heartbeat packets.
An idle shell should remain usable beyond four hours.
IGNORE requires no reply and cannot detect a dead peer or guarantee survival through a shorter firewall timeout.
Keep existing connection, authentication, operation and shell timeout limits.

**Approved compatibility decision** — The existing boolean cannot distinguish an untouched default from an intentional opt-out.
An unchecked box selects the internal interval, including on existing profiles.
This changes the previous behavior of sending no heartbeat.
The stored override remains available when the box is selected again.

## Global constraints

- Keep MINA configuration inside `ssh` and presentation inside `app`.
- Preserve authentication, host trust, MCP permissions, shell anti-idle, sleep handling and manual reconnect.
- No automatic reconnect, credential retention, input replay, new scheduler or global MINA defaults.
- Use only allowlisted diagnostics without host details, exception text or shell data.
- Use the recommended compact Gradle wrapper with the focused selectors below and headless GUI checks.
- Keep each task independently reviewable and commit only when authorized.

## Review focus

| Case | Expected result | Test owner |
|---|---|---|
| Unchecked profile retains a stored 60 seconds | Effective interval is four hours | 1 |
| Custom interval exceeds four hours | No second timer or implicit cap | 1 |
| Quiet bastion hop | No ten-minute cutoff on the route | 2 |
| Shell ends during reconnect | Old callback cannot change the new session | 3 |
| EOF without a recorded cause | No attribution to the server | 3 |

Paths below are relative to each module's `src/main/java/cz/auderis/audatty/<module>/` or matching `src/test/java` directory.

## Task 1 — Resolve the internal interval and explain profile overrides

- [x] In `ssh/SshKeepalivePolicyTest.java`, add parameterized cases for disabled with stored 60 or 300 seconds, enabled at 1, 60, 14,400 and 86,400 seconds, and existing invalid durations.
- [x] Run `:ssh:test --tests '*SshKeepalivePolicyTest'` and confirm the missing resolution behavior.
- [x] Add `Duration effectiveShellInterval()` to `ssh/SshKeepalivePolicy.java` returning `enabled ? interval : Duration.ofMinutes(240)`.
  Keep the stored interval unchanged and resolve missing policy through `disabled()`.
- [x] In `app/gui/config/MainWindowConfigurationPanelFactory.java`, label the checkbox “Use custom SSH keepalive interval” and show “Default is 240 minutes” when unchecked.
  Add a headless binding test covering toggling, saved-value retention and reload.
- [x] Update `doc/configuration/options.md` and append a dated amendment to ADR 0012 explaining the new default, existing profiles, seconds versus minutes and the distinction from shell input.
- [x] Rerun the policy test, `:settings:test --tests '*SshKeepaliveSettingsTest'` and the focused configuration binding test.
  Verify no settings rewrite or schema migration is required.

## Task 2 — Remove the interactive idle cutoff and apply one heartbeat

- [x] Extend the existing fixture in `ssh/SshPurposeConnectionTest.java` with a local embedded SSH server and verified test host key.
  Use a short test-only inherited idle timeout and a bounded control connection that demonstrably expires.
  Keep the server timeout longer than the test and suppress unrelated traffic.
- [x] Run `:ssh:test --tests '*SshPurposeConnectionTest.quietShell*'` against the existing connector and reproduce the closure.
  If the control does not expire, correct the fixture before drawing conclusions.
- [x] In `ssh/ApacheMinaSshConnectionSetup.java`, trace direct and reviewed-route sessions through authentication.
  Apply `CoreModuleProperties.IDLE_TIMEOUT.set(session, Duration.ZERO)` for shell-owned transports only, verifying the pinned MINA implementation treats zero as disabled and reads the session override.
  Include each dedicated bastion hop and exclude independent SFTP and probe sessions.
- [x] Replace `ssh/ApacheMinaSshShellSessionConnector.configureKeepalive` in the shared shell setup with a single MINA `IGNORE` heartbeat using the resolved interval.
  Ensure each shell transport is configured exactly once before MINA starts its heartbeat and retains the existing shutdown path.
  Log the effective interval and whether it came from the default or profile.
- [x] Assert the actual session properties and verify shell round-trip after the control expires.
  Exercise heartbeat delivery with a short custom interval and count protocol messages independently of shell bytes.
  Verify cleanup and reconnect without waiting four hours or relying on a fixed sleep.
- [x] Rerun the new test plus `:ssh:test --tests '*SshPurposeConnectionTest' --tests '*ApacheMinaSshShellSessionCleanupTest' --tests '*ApacheMinaSftpTransferServiceTest'`.
  Include route coverage and confirm separate service timeouts remain unchanged.

## Task 3 — Explain disconnects without guessing

- [x] Extend `ssh/SshShellSessionEventTest.java` and `app/session/TerminalSessionCoordinatorTest.java` for local close, confirmed idle expiry, explicit SSH disconnect, transport error and unexplained EOF.
  Include duplicate callbacks, close before handle publication and reconnect races.
- [x] Run `:ssh:test --tests '*SshShellSessionEventTest' :app:test --tests '*TerminalSessionCoordinatorTest'` and confirm anonymous EOF currently produces “REMOTE CLOSED”.
- [x] Add a typed close reason in `ssh/SshShellSessionEvent.java` using stable allowlisted codes in the existing attributes map.
  In `ApacheMinaSshShellSessionConnector.java`, capture explicit MINA timeout or disconnect evidence before cleanup and use the existing single completion guard.
  Preserve local intent and fall back to unknown when evidence is absent.
- [x] In `app/session/TerminalSessionCoordinator.java`, retain the reason through the active attempt's completion and map it once to safe status and log text.
  For unknown EOF use “SSH connection ended. Check connectivity and reconnect.”
  Preserve intentional disconnect and sleep paths without spurious warnings.
- [x] Rerun both tests and the cleanup tests.
  Assert identical reason and recovery text in status and captured application log, one terminal transition and no arbitrary remote text.

## Acceptance and rollout

- [x] Verify a new session survives the former ten-minute limit, accepts subsequent input and uses the expected heartbeat interval.
- [x] Verify a simulated network interruption ends the session once with actionable guidance and no automatic retry.
- [x] Review the profile behavior change and focused test results before packaging.
  Use an isolated test instance and leave existing live connections untouched.
  The updated policy takes effect when the new build opens a connection.

## Verification record

189 focused tests passed with no skips.
The desktop acceptance sources compiled, and all executed UI checks ran headlessly.
The embedded SSH test shortened the inherited timeout to two seconds and observed an idle SFTP control expire while the shell still exchanged bytes in both directions.
It checked the four-hour setting directly and observed a one-second custom heartbeat over SSH.
No four-hour soak or live restart was performed.
The close reason reflects evidence available when the reader completes.
A bare EOF without a confirmed cause remains unattributed.
