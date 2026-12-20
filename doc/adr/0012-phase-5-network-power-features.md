# ADR 0012: Phase 5 Network Power Features And File Transfer

## Status

Accepted

## Date

2026-05-29

## Context

ADR 0001 defines Phase 5 as network power features and file transfer.
The planned scope includes port forwarding, SFTP transfer, anti-idle behavior, and keepalive options.
These features touch SSH lifecycle, user-visible runtime state, saved-server configuration, and security-sensitive
operational policy.

Anti-idle is the smallest useful first slice because it can be explicitly configured per saved server and can reuse the
existing shell input path.
It is also risky enough to require deliberate UI and documentation because it may conflict with site policy.

## Decision

Implement Phase 5 in subphases.
The first subphase adds explicit saved-server shell anti-idle.
SSH transport keepalives, port forwarding, and SFTP are implemented in later subphases.

Shell anti-idle is distinct from SSH keepalive.
Shell anti-idle sends a configured byte sequence to the remote shell at a configured interval.
It is disabled by default.
It is saved-server-only for the first implementation.
The default sequence is an empty string, so users must deliberately choose what to send before it can affect a remote
shell.

## Feature List

- Add saved-server anti-idle settings.
- Keep anti-idle disabled by default.
- Configure anti-idle interval in seconds.
- Configure anti-idle sequence as saved-server-only text.
- Send the anti-idle sequence only while the session is connected.
- Stop anti-idle when the session disconnects, fails, or closes.
- Log anti-idle lifecycle and emitted byte counts without logging sequence contents.
- Document that shell anti-idle is distinct from SSH keepalive and may violate site policy.
- Add deterministic settings and policy tests.

## Out Of Scope

- Inherited anti-idle settings.
- Anti-idle sequences for ad hoc unsaved connections.
- Automatic anti-idle recommendations.
- Shared SFTP sessions with active shell sessions.
- Drag-and-drop file transfer.
- Resume of partially completed SFTP transfers.

## Subphases

### Phase 5A: Saved-Server Shell Anti-Idle

**Completed.** The saved-server settings and scheduler shipped in `0e07f3a`.

Add saved-server anti-idle settings and runtime scheduling.
This subphase should land as one commit.

### Phase 5B: SSH Keepalive

**Completed.** Independent SSH keepalive settings and heartbeat behavior shipped in `69481dc`.

Add SSH-level keepalive options as a separate setting group.
Keep them visually and semantically distinct from shell anti-idle.
The first Phase 5B slice uses Apache MINA SSHD session heartbeat with `IGNORE` requests.
The keepalive setting is saved-server-only and disabled by default.

#### Amendment 2026-12-20

Interactive shells now use a 240-minute SSH IGNORE interval when the saved override is off or absent.
The existing boolean selects a custom interval in seconds and requires no migration.
Disable the independent MINA idle cutoff for each shell transport, including dedicated route hops.
Keep shell anti-idle and non-shell connection policies independent.

### Phase 5C: Port Forwarding

**Saved rules and session startup completed.** The rule editor and automatic listener lifecycle are delivered, and Named Tunnels can start and stop supported rules independently.

Add local, remote, and dynamic forwarding models and lifecycle UI.
Forwarding state must be visible and easy to stop.
This subphase may require more than one commit.
The first Phase 5C slice stores saved-server forwarding rules and starts enabled rules automatically when a session
opens.
Rules stop when the owning shell session closes.
Fine-grained runtime start and stop controls remain a follow-up within Phase 5C.
The implemented Phase 5C slice makes configured rules inspectable and removable in saved-server configuration,
starts enabled rules automatically, skips disabled rules, logs lifecycle state, and stops all trackers when the owning
shell session closes.
Each rule selects how SSH session startup handles a forwarding listener failure.
Reuse requires a live Audatty-owned listener with the same forwarding endpoints, authenticated account, and verified SSH path.
The session or named tunnel that started the listener retains ownership of its lifetime.
Per-rule runtime toggles during an already-open shell session remain a known enhancement outside this phase.

### Phase 5D: SFTP Transfer

**Completed.** The basic transfer workflow is covered by `ApacheMinaSftpTransferServiceTest` and `SftpPaneAcceptanceTest`.

Add SFTP browsing, upload, download, progress, cancellation, overwrite handling, and basic recovery.
This subphase may require an additional dependency and should update `gradle/libs.versions.toml`.
The implemented Phase 5D slice adds Apache MINA SFTP, a saved-server transfer dialog, remote directory browsing,
upload and download actions, progress updates, cancellation, and explicit overwrite control.
Transfers use a separate authenticated SFTP connection so the shell session lifecycle remains independent.

## Implementation Notes

Anti-idle settings belong to saved-server profiles.
Anti-idle runtime scheduling belongs to the app session coordinator because it already owns selected session lifecycle
and terminal input.
The SSH module should define the transport-neutral anti-idle policy carried with connection parameters.

Anti-idle logs must not include the configured sequence text.
Only lifecycle, interval, and byte-count information may be logged.

## Validation Plan

Automated validation should cover:

- Anti-idle settings defaults and validation.
- Saved-server JSON round-trip for anti-idle settings.
- Connection parameters preserve anti-idle policy.
- Disabled or blank-sequence anti-idle does not schedule shell writes.

Manual validation should cover:

- Configure anti-idle on a saved server.
- Connect and verify periodic sequence delivery on a disposable shell.
- Disconnect and verify the anti-idle task stops.
- Confirm ad hoc password connections do not retain anti-idle behavior.
- Confirm logs do not include the anti-idle sequence contents.
- Open the SFTP transfer dialog for a disposable saved server.
- Browse a remote directory.
- Download a file with overwrite disabled and enabled.
- Upload a file with overwrite disabled and enabled.
- Cancel a large transfer and verify the UI reports cancellation.

## Consequences

Phase 5 gives users controlled anti-idle, SSH keepalive, port forwarding, and basic SFTP transfer without conflating
their operational semantics.
The implementation deliberately avoids inherited anti-idle settings until there is more confidence in operational policy
expectations.
Advanced port-forwarding runtime controls and advanced SFTP workflows remain future enhancements.
