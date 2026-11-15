# ADR 0021: Live Raw Communication Diagnostics

## Status

Accepted

[ADR 0024](0024-transient-credentials-and-settings-migration.md) supersedes the capture lifetime and sensitive-send handling below.

## Date

2026-05-31

## Context

Audatty already has an internal log diagnostics viewer for application events.
That view deliberately redacts sensitive values and summarizes behavior at the logging layer.
Troubleshooting terminal compatibility sometimes requires a lower-level view of the exact bytes exchanged with the
remote shell.
Examples include escape-sequence negotiation, mouse tracking reports, focus reports, bracketed paste, cursor-shape
changes, and application behavior that depends on raw terminal traffic.

The raw traffic view is sensitive by nature.
It can include commands, pasted text, passwords sent to remote programs, OSC payloads, and remote output.
This wave intentionally exposes it only as a local desktop diagnostics tool and does not add MCP, transcript export, or
persistent capture storage.
A later feature flag or policy gate can restrict it further.

## Decision

Add a modeless live communication diagnostics window under `Tools > Diagnostics > Live communication`.
The neighboring application log action is named `Application log` in the same diagnostics submenu.
The live communication action operates on the currently selected foreground session.
Each session owns at most one live communication window.
Invoking the action again raises the existing window instead of creating another one.
The normal window close control disposes the diagnostics window and removes its live listener.

Raw capture belongs to the app session coordinator.
The SSH transport remains responsible only for reading and writing shell-channel bytes.
The terminal core remains responsible only for parsing terminal traffic.
The Swing terminal component reports the local origin of outgoing UI input as keyboard, mouse, or other.
The app coordinator records outgoing bytes after a successful write and incoming bytes after terminal parsing.

Incoming packets are classified as displayed or hidden using terminal parser operations.
If parsing emits a printable-text operation for the packet, the packet is treated as displayed.
Otherwise it is treated as hidden.
This is intentionally a diagnostic classification rather than a protocol guarantee, because raw SSH packets do not
intrinsically identify whether their bytes will become visible cells.

Captured packets are retained only in a bounded in-memory per-session buffer.
The diagnostics window renders each packet as a timestamped hex dump with printable ASCII on the right.
Scrolling away from the tail or selecting text pauses following.
The view keeps the current selection and reading position while the corresponding text is retained.
If retention removes the visible anchor, the viewport moves to the first retained line and explains the change.
Resume Live returns to the tail.
The window uses a monospaced text pane and color-codes packet classes:
incoming displayed bytes are black, incoming hidden bytes are gray, outgoing keyboard bytes are red, outgoing mouse
bytes are magenta, and other outgoing bytes are gray.
The view may be cleared locally without clearing the underlying session buffer.

Outgoing bytes from the dedicated sensitive-send action are replaced by a byte-count marker before capture.
Other traffic, including any remote echo of sensitive input, is captured as received.
It also does not persist raw bytes, expose raw bytes through MCP, export transcripts, or write raw traffic to the normal
application log.

## Consequences

The feature gives users direct evidence for terminal and transport problems without weakening SSH host-key verification
or authentication policy.
Sensitive raw data can be observed by anyone with local access to the open desktop session, so the window should remain
diagnostic-only until a future feature flag or policy gate is added.
The displayed-versus-hidden distinction is useful for escape-sequence troubleshooting but should not be treated as a
complete semantic audit of terminal rendering.
The in-memory buffer prevents unbounded growth while still allowing a window opened after a problem to show recent
traffic.

## Validation

Unit tests cover bounded capture retention, defensive byte copying, hex dump formatting, packet listener delivery,
terminal input-source reporting, and displayed-versus-hidden incoming classification.
The application build verifies that the Tools menu and live window wiring compile with the existing Swing
main-window composition.
