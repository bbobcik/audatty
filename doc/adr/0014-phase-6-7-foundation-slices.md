# ADR 0014: Phase 6 And 7 Foundation Slices

## Status

Accepted

## Date

2026-05-29

## Context

ADR 0013 accepts the terminal protocol and semantic-integration roadmap for the inserted Phase 6 and Phase 7.
Those phases are too broad to implement as one change.
They span parser architecture, semantic events, TUI compatibility, paste inspection, policy, OSC 7 and OSC 133
consumers, semantic session state, and future MCP exposure.

The first implementation must preserve existing terminal behavior while creating real extension points.
The current parser directly mutates `TerminalScreen`.
The current paste path only distinguishes multiline paste through Swing preferences.
There is not yet a common plug-in shape for server-related behavior that varies by terminal family, shell, operating
system, or operational environment.

## Decision

Implement Phase 6 and Phase 7 through smaller foundation slices.
Each slice must leave the application usable and tests green.
Each slice should add enough structure for the next slice rather than implementing isolated behavior that later needs to
be replaced.

The first slice is Phase 6.1 and Phase 7.1.
It introduces the plug-in seams and normalized carrier objects that later slices will consume.

### Phase 6.1: Parser Plug-In And Semantic Event Foundation

Phase 6.1 introduces:

- A parser interface used by terminal consumers instead of depending only on the concrete default parser.
- A default VT/xterm parser implementation that preserves current behavior.
- Parser options for bounded string-control payloads.
- A parser plug-in descriptor and default plug-in.
- Immutable terminal semantic events for parser-limit and future OSC-derived signals.
- Listener delivery for terminal semantic events.
- Explicit parser states for unsupported string controls so malformed or excessive payloads are discarded safely.
- Terminal semantic events for selected terminal capability state changes such as focus reporting and cursor shape.

The default parser may still mutate `TerminalScreen` internally in this slice.
The normalized terminal operation stream from ADR 0013 remains a later Phase 6 slice because it is a larger refactor.
This slice must avoid making Swing or SSH aware of parser internals.

### Phase 6.2: String-Control Hardening And Captured Fixtures

Phase 6.2 hardens OSC, DCS, APC, and PM parsing beyond simple happy-path termination.
String controls terminate on BEL, ESC backslash, or single-byte C1 ST.
CAN and SUB cancel an active string control and discard the buffered payload without producing a semantic event.

Captured-stream fixtures should cover common TUI repaint patterns and unsupported string-control traffic that must not
leak into the rendered screen.
The initial fixture includes a Vim-style title update followed by help-buffer repaint text.
Later captured fixtures cover terminal feature streams for focus reporting, bracketed paste, synchronized output, cursor
shape, and mouse tracking.
Each feature fixture must be verified through both direct parser mutation and normalized operation replay.

### Phase 6.5: Normalized Operation Stream Foundation

Phase 6.5 starts the normalized terminal operation stream without moving rendering off the existing screen-mutating
parser yet.
The parser emits immutable operation carriers for printable text, controls, cursor movement, erasing, scrolling, modes,
style changes, cursor shape, and cursor save or restore.
Character insertion and deletion are part of the normalized stream so TUI repaint sequences can be replayed without
parser-specific CSI handling.
The current parser still mutates `TerminalScreen` in the same pass.
Parser plug-ins receive both semantic-event and operation listeners so non-default parser variants can normalize into
the same output model.
Effective terminal preferences include a parser plug-in identifier.
Sessions select the parser through the registry when they are opened, with unknown identifiers falling back to the
default VT/xterm-compatible parser.
Style operations carry the full normalized text style so replay does not depend on parser-private SGR state.
OSC 8 hyperlinks and OSC 52 clipboard requests are parsed into semantic events with payload handling constrained by the
app policy layer.
OSC 8 hyperlink events include the terminal cursor position at hyperlink start and end so later semantic consumers can
preserve bounded hyperlink ranges.

This keeps the first operation-stream slice low risk while creating a concrete contract for later renderer and
parser-variant work.
Future slices can replace direct screen mutation with operation application once the operation coverage is complete and
tested against captured streams.
The first operation applier can replay captured streams from emitted operations into a separate `TerminalScreen`.
This verifies that parser variants can normalize to operations before the renderer consumes terminal state.

### Phase 7.1: Paste Inspector And Semantic Heuristic Plug-In Foundations

Phase 7.1 introduces:

- A paste-inspector interface.
- A generic paste inspector that reports platform-neutral findings.
- Normalized paste findings with severity, explanation, affected range, and suggested safe actions.
- A semantic-heuristic interface for future platform-specific session observations.
- Normalized semantic observations with source, confidence, freshness, and evidence metadata.

The first generic paste inspector detects multiline paste, trailing newline, control characters, and bidi controls.
Destructive-command pattern detection remains deferred as decided in ADR 0013.
The first semantic-heuristic types are infrastructure only; actual privilege, nested-context, and shell heuristics are
later slices.

### Phase 7.2: Paste Review UI

Phase 7.2 connects normalized paste findings to the application paste-review dialog.
The first dialog presents finding explanations and lets the user cancel, paste as-is, strip the final newline, paste
line by line, or open the text in the command editor.
The line-by-line action normalizes pasted line separators to terminal Enter events before emission.
The review path still avoids logging raw paste text.

### Phase 7.3: Minimal Terminal Feature Policy Service

Phase 7.3 introduces an app-level terminal feature policy service.
The first implemented decision is paste handling.
Swing terminal components provide a narrow paste policy evaluator hook and sanitized paste context.
The context includes the configured paste policy, normalized inspection findings, character count, line count, and
bracketed-paste state.
It does not expose raw pasted text to the policy service.

The default app policy preserves the existing behavior:

- Reject multiline paste when the configured paste policy is reject multiline.
- Review any normalized paste finding when the configured paste policy is confirm multiline.
- Allow paste otherwise.

The policy service logs the decision outcome, reason, counts, bracketed-paste state, and finding codes.
It must not log raw paste text, clipboard payloads, credentials, or terminal output.
The default policy requires review for OSC 52 clipboard requests and ignores passive OSC 8 hyperlink annotations while
recording redacted policy-decision activity.
OSC 52 writes require explicit user approval before the decoded text is written to the local clipboard.
The encoded OSC 52 payload is passed only through the immediate application handling path and is sanitized before
terminal events enter the semantic snapshot.
Clipboard and hyperlink policy decisions receive a redacted session policy context derived from the semantic model.
The context includes session identity keys, connection state, shell state, selected state, terminal runtime modes,
current-directory host mismatch, feature policy posture, recent local activity types, and heuristic observation kinds.
It intentionally excludes terminal output, paste text, clipboard payloads, hyperlink URIs, current-directory paths, and
heuristic evidence maps.
Policy decision logs and semantic local-activity records include the same redacted session/profile identity and
non-sensitive state context.

### Phase 7.4: OSC 7 And OSC 133 Semantic Consumers

Phase 7.4 connects parsed OSC 7 and OSC 133 semantic events to the session semantic model.
The reviewed AudaTTY Shell Integration snippet adds OSC 7 directory reports and OSC 133 lifecycle markers to the current interactive Bash, Zsh, or fish session.
It works with the existing prompt, leaves startup files alone, and reuses native fish lifecycle markers when available.
The parser retains a numeric exit status from the finish marker and discards other marker parameters, including command-line text attached by some shells.
OSC 133 markers update the advisory shell state and the last command exit status when a finish marker includes one.
`OSC 133;B` marks the prompt as idle, while subsequent local terminal input can move the advisory shell state to command
editing.
Ordered marker transitions keep medium confidence.
Partial, unknown, or out-of-order marker transitions still update the bounded semantic state, but with low confidence so
downstream UI, MCP, and policy consumers do not treat them as fully reliable shell facts.
OSC 7 updates the advisory current-directory state.
The current-directory state stores the raw OSC 7 URI, announced host, path, SSH target host, host-mismatch flag, and
observation time.
The semantic model also keeps a bounded command transcript foundation derived from OSC 133 command start and finish
markers.
Transcript entries store sequence, host, cwd, start and finish time, exit status, advisory output byte range, completion
flag, and provenance.
They intentionally do not store raw command text or terminal output in this slice.

The SSH target host comes from the active connection parameters.
The host comparison is retained as advisory diagnostic metadata.
SFTP directory review uses the fresh path from the same verified direct SSH session regardless of the OSC 7 hostname.

### Phase 7.5: Semantic Snapshot Diagnostics

Phase 7.5 adds a selected-session diagnostics action backed by the bounded semantic session snapshot.
The first UI is a read-only diagnostics dialog available from the Terminal menu.
The semantic snapshot includes session identity from the saved profile and active session registration: session ID,
saved-server ID, title, SSH target, remote port, and username.
Runtime context includes session start time, selected state, and last semantic activity time with app-session
provenance.
It shows shell state, last exit status, update time, current-directory path and host provenance, host mismatch, and
recent terminal semantic event type summaries.
Current-directory, shell-state, and last-exit-status values carry source, confidence, and observation-time provenance.
The semantic model also records bounded local activity summaries, starting with paste outcomes and policy decision
metadata.
It records successful session port-forwarding activation as redacted local activity counts by forwarding kind.
SFTP transfer dialogs emit redacted transfer activity for active sessions opened under the same saved-server node.
The activity records direction, lifecycle status, overwrite choice, and byte counts, but not local or remote paths.
SFTP transfer dialogs can also consume the trusted current-directory semantic state from active sessions under the same
saved-server node.
The use-current-directory choice remains explicit in the dialog, and host-mismatched OSC 7 paths are exposed as
unavailable rather than silently trusted.
Stored input sequence replay uses the same paste inspection path and records a separate redacted replay activity when
text is accepted for emission.
The semantic model stores bounded normalized heuristic-observation metadata so future platform-specific heuristics have
a common aggregation surface.
It stores bounded OSC 8 hyperlink ranges internally for future transcript/export and policy work.
It shows bounded command transcript entries with sequence, completion, exit status, cwd, output byte count, timestamps,
and provenance.
Diagnostics expose only counts, URI schemes, positions, and provenance, not raw hyperlink URIs.
The Swing terminal panel also keeps a bounded OSC 8 range tracker for explicit user activation.
Ctrl-clicking a tracked HTTP or HTTPS hyperlink asks for confirmation before opening it in the system browser, while
activation activity records only redacted scheme and position metadata.
The snapshot derives normalized discrepancy summaries from contradictory or low-confidence semantic state.
The first discrepancies cover OSC 7 host mismatch, low-confidence OSC 133 shell state, and low-confidence OSC 133 exit
status.
The selected-session status bar shows a compact semantic-check indicator when discrepancies are present, and the
diagnostics dialog lists type, severity, source, and observation time.
It also keeps normalized terminal feature state derived from parser semantic events, starting with focus reporting,
cursor shape, bracketed paste, synchronized output, and mouse mode.
Runtime context includes the last observed terminal size with local source, confidence, and observation-time provenance.
It also includes local terminal focus state with provenance, separate from the remote focus-reporting protocol mode.
Runtime context records alternate-screen state and special-key routing mode with terminal-panel provenance.
SSH lifecycle state is stored in the semantic snapshot with local provenance so diagnostics and MCP consumers can use
the semantic model as the common session-context surface.
Capability state includes the selected terminal parser plug-in identifier with saved-profile provenance.
It also records the conservative terminal identity advertised by the SSH shell channel, starting with
`TERM=xterm-256color` and no additional environment variables.
Capability state also includes the active terminal feature-policy posture: paste policy, remote clipboard policy,
hyperlink policy, and inline graphics policy.

The diagnostics formatter intentionally omits raw OSC URIs, raw terminal output, input text, paste text, and semantic
event attribute maps.
It is a troubleshooting surface, not a transcript view.

### Phase 7.6: Redacted MCP Semantic Snapshot DTOs

Phase 7.6 extends the existing active-session MCP surface with a redacted semantic snapshot.
The first DTO exposes session identity, runtime context, shell state, last exit status, current-directory path,
announced host, expected host, host mismatch, update time, and terminal semantic event type names.
It also exposes bounded command transcript counts and failed-command counts without raw command text or output.
It also exposes the normalized terminal feature state that is useful for diagnostics and automation decisions.
It exposes the last observed terminal size as local runtime context.
It exposes local terminal focus state as nullable runtime context.
It exposes alternate-screen state and special-key routing mode as nullable local runtime context.
It exposes semantic connection state with source, confidence, and observation time even though the outer active-session
summary also keeps a direct connection-state field.
It exposes the selected parser plug-in identifier so MCP consumers can tell which normalized parser contract is active.
It exposes the advertised terminal `TERM` and the names of explicitly requested terminal environment variables, but not
arbitrary environment values.
It exposes the conservative terminal feature-policy posture so MCP consumers can reason about policy before future
control-plane tools exist.
It exposes hyperlink-range counts and URI schemes, but not raw hyperlink URIs.
It exposes heuristic-observation counts and distinct normalized kinds, but not observation values or evidence maps.
It exposes semantic-discrepancy counts and distinct normalized types, but not raw paths, URIs, command text, or evidence
payloads.
For remote-derived shell state, exit status, and current-directory values, the DTO also exposes source, confidence, and
observation time so MCP consumers do not have to treat flattened values as facts.
It does not expose raw scrollback, terminal output, raw OSC payloads, raw input, paste text, or terminal event attribute
maps.

The DTO is nested in the active-session summary because MCP access is already controlled by saved-profile MCP access
settings.
Later MCP tools can split semantic reads into a narrower permission if control-plane features need that distinction.

## Subphase Plan

Phase 6 should proceed as:

1. [x] Phase 6.1: parser plug-in seam, parser limits, and semantic-event carriers.
2. [x] Phase 6.2: OSC, DCS, APC, PM handling hardening and captured-stream fixtures.
3. [x] Phase 6.3: cursor shape, focus reporting, and missing SGR attributes.
4. Phase 6.4: synchronized output repaint batching.
   **Batching and idle timeout implemented.** The Swing timer restarts on incoming synchronized output.
5. Phase 6.5: normalized terminal operation stream refactor if the earlier seams prove stable.
   **Operation emission and replay completed.** The default parser still also applies screen mutations directly.

Phase 7 should proceed as:

1. [x] Phase 7.1: paste inspector and semantic-heuristic plug-in foundations.
2. [x] Phase 7.2: paste-review UI backed by normalized paste findings.
3. [x] Phase 7.3: minimal terminal feature policy service and policy decision logging.
4. [x] Phase 7.4: OSC 7 and OSC 133 parsing consumers.
5. [x] Phase 7.5: bounded semantic session model snapshots and UI diagnostics panel.
6. [x] Phase 7.6: redacted MCP semantic snapshot DTOs.

## Consequences

The first slice increases the number of small domain types.
That is acceptable because the new types define stable boundaries that later slices can use.

Current parser behavior remains intentionally conservative.
The default parser still owns screen mutation until the normalized terminal operation stream is implemented.
The new semantic event delivery is therefore additive in this slice.

Paste inspection becomes testable outside Swing.
The Swing paste UI can later consume the same normalized findings without needing to understand platform-specific
inspectors.
