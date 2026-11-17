# ADR 0015: Sensitive Input, Health, And Probe Foundation

## Status

Accepted

## Date

2026-05-29

## Context

The next accepted wishlist items are `APP-WL-002`, `SSH-WL-020`, and `SSH-WL-009`.
Together they move Audatty from a plain interactive SSH client toward an operator workspace that handles sensitive input
deliberately, explains connection failures, and runs transparent diagnostics without polluting the interactive shell.

`APP-WL-002` is partially implemented by ADR 0008.
Audatty already has transient password prompts with a show toggle, and it intentionally does not store passwords in JSON
settings.
The remaining useful part for this planning slice is the sensitive terminal-input boundary: users need a deliberate way
to send sensitive text to the remote terminal while the app treats that emission as redacted activity rather than
ordinary paste or replay.
Stored passwords remain out of scope until a credential-store ADR chooses an operating-system-backed storage mechanism.

`SSH-WL-020` asks for connection and terminal health diagnostics.
The immediate foundation should focus on facts Audatty can observe without active remote probing: SSH lifecycle steps,
timestamps, byte counts, reconnect counts, active shell state, and terminal repaint/coalescing counters.
Those facts should be useful when a connection fails before a shell opens, because users need to know which connection
steps succeeded and which failed.

`SSH-WL-009` asks for structured remote probes.
The foundation should use no-PTY exec by default and should never inject diagnostics into the interactive shell.
The first slice should establish probe definitions, execution result types, redaction expectations, and a transport
seam.
Running broad built-in probe catalogs, custom probe storage, remote helpers, and result history are later slices.

## Decision

Implement the three wishlist items as a new set of small foundation phases.
Each phase must leave the app usable, keep tests deterministic, and land as a focused commit.

### Phase 10.1: Sensitive Terminal Input Boundary

**Completed.** The dedicated sensitive-input path shipped in `d4b573d`.

Phase 10.1 extends the existing sensitive text dialog beyond authentication prompts.
It adds a terminal menu action for sending one sensitive text value to the selected session.
The dialog allows the user to enter sensitive text and optionally reveal it in-place.
The emitted bytes go through a dedicated sensitive-input path rather than ordinary paste.
The semantic model records only redacted activity metadata such as character count and line count.
Logs must not include the sensitive value.

The first sensitive-send action should send text as typed.
It should not persist the value.
It should not recall stored values.
It should not infer context-sensitive preselection from terminal output.

Stored password lists are deferred.
Before implementing recall or save controls, a separate credential-storage ADR must decide the backend, lookup scope,
user consent model, deletion behavior, migration behavior, and failure behavior.

### Phase 10.2: Connection Step And Health Timeline

**Completed.** The bounded connection timeline shipped in `020b841`.

Phase 10.2 introduces a bounded connection-health model for each session.
It records local connection steps such as request queued, TCP/SSH transport connected, authentication succeeded, port
forwarding started, shell channel opening, shell channel opened, failed, and closed.
Each step includes timestamp, status, source, and redacted detail.
The SSH connector emits structured lifecycle events instead of only coarse `CONNECTED` and `FAILED` states.

The health model also records reconnect count, last successful read timestamp, last successful write timestamp, bytes
received, bytes sent, and current connection state.
The model must remain independent from Swing.
The app can show the first health details through diagnostics before adding a dedicated rich health panel.

### Phase 10.3: Terminal Render Health

Phase 10.3 adds local terminal-render health counters.
The first counters are repaint request count, immediate repaint count, synchronized-output coalesced repaint count,
synchronized-output timeout repaint count, and last repaint timestamp.
These counters are local diagnostics only.
They are not evidence of server behavior.

The selected-session diagnostics view should display connection-health and render-health summaries without raw terminal
output.

### Phase 10.4: Probe Definition And Result Model

**Completed.** The typed probe catalog and result model shipped in `7a9d662`.

Phase 10.4 introduces a probe definition model and result model.
Probe definitions include ID, name, description, command, timeout, risk level, parser identifier, and required command
names.
Probe results include status, duration, exit code, stdout byte count, stderr byte count, redacted raw output
availability, and optional parsed fields.

The first parser may be a raw-output summary parser.
It should not expose full command output through diagnostics or MCP by default.

### Phase 10.5: No-PTY Probe Execution Seam

**Completed.** The dedicated probe transport shipped in `d78560f`.

Phase 10.5 adds an SSH no-PTY exec transport seam for probes.
Probe execution must be explicit user or authorized tool intent.
It must not write commands to the interactive shell.
It must enforce timeouts and return non-fatal failures.

The initial app integration may expose a small fixed probe action only after the execution seam and redaction behavior
are tested.
Custom probes, probe history, diffing snapshots, and automatic probes are deferred.

## Consequences

Sensitive input becomes visible as a distinct application action, which lets logs, diagnostics, semantic snapshots, and
later MCP surfaces treat it differently from ordinary paste.

Connection diagnostics become source-aware and useful before a terminal session fully opens.
This is necessary for `SSH-WL-020`, where users need to distinguish DNS/TCP/SSH/auth/channel/rendering failures.

Probe architecture starts with no-PTY exec to avoid corrupting interactive shells.
It will still need careful policy and UI work before a broad probe catalog is exposed.

## Validation Plan

Automated validation should cover:

- Sensitive text dialog behavior without persisting values.
- Sensitive terminal input records only counts and redacted activity metadata.
- Sensitive input does not use ordinary paste activity logging.
- Connection lifecycle step ordering for success and failure paths.
- Health counters for SSH reads and writes.
- Terminal render health counters for synchronized output coalescing.
- Probe definition validation.
- No-PTY probe command visibility, timeout behavior, exit code handling, and failure results.

Manual validation should cover:

- Sending sensitive text into a live session.
- Canceling the sensitive text dialog.
- Reviewing connection diagnostics after authentication failure.
- Reviewing connection diagnostics after unreachable host failure.
- Running an initial no-PTY probe against a test host once probe execution is integrated.
