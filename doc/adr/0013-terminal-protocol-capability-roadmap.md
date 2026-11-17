# ADR 0013: Terminal Protocol Capability Roadmap

## Status

Accepted

## Date

2026-05-29

## Context

The authoritative wishlist in `doc/wishlist.md` includes a broad terminal-protocol capability plan under the `TERM-WL-*`
items.
That plan covers parser robustness, shell integration, safe paste, clipboard permissions, hyperlinks, mouse and keyboard
protocols, rendering polish, capability reporting, inline graphics, and a terminal feature policy model.

Audatty already implements a subset of this surface.
The terminal core has UTF-8 decoding, screen buffers, alternate screen, scrollback, SGR styling, 256-color and truecolor
parsing, mouse mode state, SGR mouse encoding, bracketed paste wrapping, and recent scroll-region fixes.
The app already has basic paste policy, SFTP transfer, presentation mode, and saved-server visual configuration.

The wishlist is too broad to adopt as one implementation phase.
Several capabilities are security-sensitive because remote output is untrusted and can request local clipboard writes,
hyperlink activation, image allocation, or misleading semantic state.
Several other capabilities are architectural because they require the parser to emit structured events instead of only
mutating cells.

The `APP-WL-*` and `SSH-WL-*` items remain relevant but are not the center of this ADR.
The `APP-WL-*` items contribute presentation, stored input sequences, tags, and quick session preview.
The `SSH-WL-*` items contribute operator-context ideas such as blast radius, tunnel visibility, privilege awareness,
structured probes, and connection health diagnostics.
The terminal-protocol work should create foundations that later support those product features without pulling them into
the same phase.

## Decision

Adopt the `TERM-WL-*` wishlist items as the direction for the terminal subsystem, but implement them in bounded
capability slices.
The near-term work will focus on correctness, safety, and foundations that reduce corruption in real terminal
applications.

This ADR amends the roadmap from ADR 0001 by inserting new terminal-protocol phases after Phase 5.
The original Phase 6, TMUX-aware features, remains in the plan but moves later.
ADR 0018 further defers TMUX-aware features so stabilization, packaging, diagnostics review, MCP control completion, and
terminal polish can proceed first.

The inserted phases are:

1. Phase 6: Terminal protocol foundation.
2. Phase 7: Terminal safety and semantic integration.
3. Phase 8: MCP control completion, terminal polish, and operational maturity.
4. Later dedicated phase: TMUX-aware features, formerly ADR 0001 Phase 6.

Phase 6 covers terminal parser hardening, parser limits, terminal semantic events, selected TUI compatibility gaps, and
renderer polish needed for common applications.
Phase 7 covers paste inspection, a minimal terminal feature policy model, OSC 7 and OSC 133 consumers, and the first
user-visible semantic integrations.
Phase 7 also introduces a semantic session model.
This model is broader than terminal semantic events.
It represents what Audatty knows, suspects, and has observed about an active remote work session.

Any component that handles a server-related aspect that may vary by remote platform, shell, operating system, terminal
family, or operational environment must be constructed in plug-in style.
The default implementation may be built in and selected automatically, but the architecture must allow profile, policy,
or later capability detection to choose a different implementation.
Plug-in implementations must normalize their output into Audatty-owned DTOs or events before other subsystems consume
it.
UI, SSH transport, MCP, and renderer code must not depend on platform-specific implementation details.

The inserted phases initially defer remote clipboard integration, clickable hyperlink activation, inline graphics,
native tmux mode, and full semantic transcripts until policy and event foundations exist.
Once those foundations are present, bounded clipboard approval, hyperlink activation, and command transcript slices may
land before native tmux and inline graphics work.

## Roadmap Amendment

The amended roadmap is:

1. Phase 0: Project foundation.
2. Phase 1: Minimum functional SSH terminal prototype.
3. Phase 2: Usable single-window client.
4. Phase 3: Multi-session workflow, profiles, and MCP.
5. Phase 4: Terminal fidelity and Linux TTY completeness.
6. Phase 5: Network power features and file transfer.
7. Phase 6: Terminal protocol foundation.
8. Phase 7: Terminal safety and semantic integration.
9. Phase 8: MCP control completion, terminal polish, and operational maturity.
10. Later dedicated phase: TMUX-aware features.

ADR 0001 remains the source for the original TMUX and stabilization phase intent.
ADR 0018 changes the relative position again so stabilization and maturity work are no longer blocked by native or
semi-native TMUX work.

The dependency is deliberate.
TMUX-aware features need a more reliable parser, semantic events, focus and mouse behavior, synchronized update
handling, and a clear policy boundary before Audatty can decide between lightweight TMUX assistance and deeper native
integration.

## Adopt Now In Phase 6

### Terminal Parser Foundation

Adopt `TERM-WL-001` now.
The parser should be refactored from a mostly screen-mutating state machine into a bounded terminal-protocol parser that
can also emit semantic events.
The parser architecture must be plug-in style.
Audatty should have a default VT/xterm-compatible parser, but the terminal subsystem must allow another parser
implementation to be selected later for exotic terminal variants.
It should continue to be handwritten unless a later spike proves that a library gives materially better correctness
without unacceptable integration cost.
This is the first instance of the broader server-aspect plug-in rule.
Parser variants must normalize their output into the shared terminal operation and semantic event model before data
reaches the renderer, session semantic model, or policy layer.

Required near-term behavior:

- Keep existing rendering behavior and tests green.
- [x] Define a terminal parser interface that hides parser implementation details from renderers and SSH transport.
- Normalize parser output into a unified terminal operation and semantic event model.
  **Operation and event emission completed.** The default parser still applies operations directly to the screen as well.
- Keep renderer-facing state independent from terminal variant quirks.
- Preserve deterministic parsing across arbitrary SSH read boundaries.
- Add explicit parser states for OSC, DCS, APC, PM, CSI parameter, CSI intermediate, and ignore modes.
  **String-control states completed.** CSI uses one state with separate parameter and intermediate handling.
- [x] Enforce size limits for string controls before implementing feature-specific payload handling.
- [x] Safely discard unsupported or malformed string controls without rendering garbage.
- Add debug-level diagnostics for unsupported sequences only after redaction and rate limiting are designed.

Parser string-control limits should start as reasonably large constants.
They can become configurable later if real users hit the limits or if policy needs per-profile control.

Parser implementations should be selected per saved server profile.
The selected parser then applies to sessions opened from that profile.

All parsers should produce an intermediate normalized operation stream.
The default parser must not be a special direct-mutating path, because that would make alternative parser
implementations harder to test and reason about.

The normalized operation model should use the following initial operation groups:

- Text and cell operations: printable text, erase, insert/delete character, insert/delete line, scroll, scroll-region
  changes, and style changes.
- Cursor operations: move, save, restore, visibility, shape, and focus-related modes.
- Mode operations: alternate screen, bracketed paste, mouse modes, focus reporting, synchronized output, keypad mode,
  and cursor-key mode.
- Semantic events: prompt markers, command lifecycle markers, cwd announcements, hyperlinks, clipboard requests, parser
  warnings, and capability reports.
- Policy requests: local clipboard write, hyperlink activation, inline media allocation, and any future file-transfer
  escape sequence.

The first implementation should not try to model every obscure historical terminal operation separately.
It should normalize to the operations needed by the current screen model, semantic session model, and near-term feature
policy.

### Terminal Semantic Event Model

**Foundation completed.** `TerminalSemanticEvent` and `DefaultSessionSemanticModel` provide event delivery and bounded snapshots.

Adopt the event foundation now, but not every event-consuming feature.
The terminal core should expose structured events for terminal semantics while keeping Swing and SSH dependencies out of
core logic.
Initial event types should cover shell markers, current directory announcements, hyperlinks, clipboard requests,
focus-mode changes, cursor-shape changes, and parser-limit violations.

The first implementation should use a hybrid event-delivery model.
Terminal core emits immutable push events for sequencing, timeline construction, policy decisions, and diagnostics.
The app/session layer aggregates those events into immutable pull snapshots for UI refresh, MCP DTO construction, and
late subscribers.
Persistent transcript storage is deferred.
Recent semantic event history should use a reasonable constant limit in the first implementation.
The limit should be large enough for diagnostics and MCP snapshots, but intentionally not a transcript-retention
mechanism.

### TUI Compatibility Polish

**Cursor shape, focus reporting, mouse updates, basic SGR attributes, and repaint batching delivered.** The synchronized-output fallback is an inactivity timer, so continuous synchronized output still lacks the fixed repaint deadline described below.

Adopt selected pieces of `TERM-WL-007`, `TERM-WL-008`, `TERM-WL-010`, `TERM-WL-013`, and `TERM-WL-014` now where they
improve common applications without major product policy.
This includes cursor shape, focus reporting when requested, synchronized output buffering with timeout, missing mouse
protocol gaps, and remaining basic SGR attributes such as italic and strikethrough.

The goal is better behavior in Vim, tmux, less, htop, and similar full-screen applications.
Advanced keyboard protocols and inline graphics are deferred.
Focus reporting should not be suppressed outside alternate screen when a remote application explicitly requested it.
The terminal should honor the protocol mode unless disabled by local feature policy.
Synchronized output should force repaint after a couple of seconds if the remote application never exits synchronized
mode.
The exact timeout can start as a constant and be tuned with manual validation.
Cursor blinking and shape should honor remote cursor-shape requests.
Local accessibility or preference overrides can be added later.

## Adopt Now In Phase 7

### Semantic Session Model

Adopt a semantic session model in Phase 7.
This is the foundation for evolving Audatty from an SSH client into a richer operational workbench for experienced
DevOps users.

The model should aggregate session facts from multiple sources:

- Saved profile metadata.
- Connection path and SSH lifecycle state.
- Terminal semantic events such as OSC 133 and OSC 7.
- Local user actions such as paste, command replay, file transfer, and tunnel actions.
- Runtime SSH features such as active forwards and SFTP transfers.
- Future no-PTY probes.
- Future inventory, blast-radius, incident, and privilege-awareness integrations.
- Future TMUX control-mode pane/window metadata.

The model must distinguish fact, inference, and user-provided metadata.
Remote-provided terminal metadata is advisory unless a later policy explicitly trusts a source.
Every semantic field should carry enough provenance to explain where it came from and how fresh it is.
Fields derived from remote output need provenance from the beginning.
This includes cwd, shell state, exit status, hyperlinks, clipboard requests, cursor-shape requests, and terminal feature
requests.
Fields derived from local actions also need source and freshness.
This includes paste events, input sequence replay, SFTP transfers, tunnel actions, focus state, and MCP requests.
Risk and operational context fields need enough metadata to distinguish user-entered profile data from future inventory,
probe, incident, or heuristic sources.
The first model should include source identity, observed-at timestamp, and confidence for fields that can be inferred or
contradicted.

Session semantic heuristics must be plug-in style when they interpret platform-specific server behavior.
Examples include shell prompt interpretation, privilege-state heuristics, nested SSH/container/Kubernetes context hints,
operating-system family detection, and future tmux pane-context interpretation.
Heuristic implementations must emit normalized semantic observations with source, confidence, freshness, and evidence
metadata.
The semantic session model decides how to aggregate those observations; it must not embed platform-specific heuristic
code directly.

The near-term model should represent:

- Session identity: session ID, saved-server ID, title, SSH target, username, and connection state.
- Runtime context: selected state, start time, last activity time, alternate-screen state, focus state, terminal size,
  and special-key mode.
- Shell state: unknown, prompt rendering, prompt idle, command editing, command running, command finished, and last exit
  status where available.
- Current location: cwd, source, host component, freshness, and validity.
- Risk context: environment, tags, profile risk metadata, suspected privilege state, and policy group.
- Operational activity: recent paste events, input sequence replay events, SFTP transfer events, port-forwarding events,
  and future probe events.
- Timeline anchors: command boundaries, local actions, policy decisions, and significant session lifecycle events.
- Capability state: enabled terminal modes, parser policy, feature policy, and supported terminal protocols.

The model should be stored as application runtime state, not inside Swing components.
Terminal core may emit semantic events and maintain terminal-local state, but the session-level aggregation belongs in
the app/session orchestration layer.
MCP, UI panels, policy checks, and future automation should consume immutable snapshots or narrow query services over
this model.
This boundary separates raw/native/low-level terminal state from interpreted/high-level session concepts.
Terminal-local state covers protocol-derived facts intrinsic to the terminal stream, such as terminal modes, current
parser state, cursor shape, focus reporting mode, bracketed paste mode, mouse mode, OSC 7 cwd announcements, OSC 133
markers, and hyperlink ranges.
App-level session state aggregates broader operational context, such as saved profile metadata, SSH lifecycle,
connection path, selected state, active forwarding rules, SFTP transfers, paste actions, command replay actions, probe
results, risk metadata, MCP exposure, and policy decisions.

The first implementation should avoid durable transcript storage.
It should keep bounded in-memory state and bounded recent event history.
Persistence, export, and long-term retention need a separate transcript and privacy decision.

Semantic state should appear in an additional panel in the single-window UI.
The terminal itself should remain visually focused on terminal content.

### Semantic Session Use Cases

The following future features should be designed against the semantic session model rather than direct terminal screen
scraping:

- Safer paste: combine paste content, shell state, cwd, risk context, privilege state, and target environment.
- [x] SFTP follows cwd: use OSC 7 cwd with source/provenance and user policy.
- [x] Command transcript: use OSC 133, local input, cwd, exit status, and output ranges.
- Copy last command output: use command timeline anchors rather than selection heuristics.
  **Range-based copying delivered through Command History.** The dedicated one-action command remains pending.
- [x] Failed-command navigation: use command finish events and exit status.
- Privilege awareness: combine prompt/shell markers, local command observations, optional probes, and profile risk
  metadata.
- Blast-radius display: combine saved profile metadata, tags, inventory, incidents, and probe snapshots.
- Structured remote probes: attach probe definitions, execution requests, results, duration, exit code, and freshness to
  the session timeline.
  **Structured probes delivered.** The session timeline integration remains pending.
- “What changed since last time?”: compare bounded semantic snapshots and probe results instead of raw terminal output.
  **Typed probe comparison delivered.** Comparing historical semantic snapshots remains pending.
- Tunnel manager: expose active forwarding state and risk metadata as session activity.
  **Named Tunnels and session forwarding counts delivered.** Per-tunnel risk metadata is still open.
- TMUX-aware features: map semantic state per pane/window when control-mode or terminal markers can provide a reliable
  pane identity.
- [x] MCP read-only context: expose redacted semantic snapshots for authorized profiles without exposing raw scrollback by
  default.
- Future MCP control: require semantic state and policy checks before sending terminal input, replaying sequences, or
  running probes.
- [x] Incident handoff: export selected semantic timeline entries only after explicit user action and redaction policy.

### MCP Relationship

MCP should treat the semantic session model as the main future read surface for session context.
It should not scrape Swing components or serialize internal terminal buffers directly.

The initial MCP surface from ADR 0006 remains conservative.
Future MCP extensions may expose redacted semantic snapshots before they expose raw terminal contents.
This gives agents useful context such as connection state, cwd, prompt idle/running state, active forwards, recent local
actions, and policy flags without immediately granting terminal readback.
All semantic snapshot fields are candidates for MCP read-only exposure before raw terminal contents are exposed.
Actual exposure still goes through profile-level MCP access, DTO redaction, and future policy checks.
MCP profile access remains one boolean for now.
Separate semantic-read permissions can be reconsidered only when MCP control-plane features need a richer permission
model.

Future MCP tools that affect remote systems must consult the semantic session model and policy layer.
Examples include sending terminal input, replaying stored sequences, running probes, starting tunnels, or opening SFTP
transfers.
Tool metadata must describe whether the operation is read-only, destructive, idempotent, and open-world.

The semantic model should therefore provide:

- Stable DTO-friendly snapshot boundaries.
- Redaction-ready fields.
- Source/provenance metadata.
- Freshness timestamps.
- Risk and policy indicators.
- Bounded recent event history.
- Explicit omission of credentials and secrets.

MCP exposure remains gated by application-level MCP enablement and saved-profile MCP access.
Profile-level MCP access should eventually evolve from one boolean into permissions only after a separate ADR accepts
the control surface.

### Critical Design Constraints

The semantic model must not become a second unbounded log of everything the terminal sees.
Raw bytes, full scrollback, transcripts, probe output, and file contents have different privacy and retention risks.
They should be modeled as separate optional artifacts with explicit limits.

The model must be source-aware.
A cwd from OSC 7, a privilege state guessed from a prompt, and a production flag entered by the user have different
trust levels.
Features must be able to tell the difference.

The model must tolerate partial and contradictory data.
Experienced operators routinely work through nested SSH, sudo, containers, tmux, and Kubernetes exec sessions.
Audatty should surface uncertainty rather than invent false precision.
Contradictory semantic sources should not be overwritten as if the newest value were unquestionably true.
The model should keep the selected current value plus evidence entries or source metadata sufficient to explain
conflict.
The UI should provide a discrepancy indicator, probably in the status bar or another visible place, that lets users
inspect detected contradictions and reconcile them manually.
MCP DTOs should expose value, confidence, and source fields rather than only flattened strings.

The model must remain independent from Swing.
UI components render the semantic model, not own it.

The model must remain independent from MCP transport.
MCP consumes redacted DTOs derived from the model, not mutable internal objects.

The model must not silently trigger remote actions.
Probe execution, helper installation, terminal input, and tunnel changes require explicit user or authorized tool
intent.

### Paste Inspection And Policy

**Foundation completed.** `GenericTerminalPasteInspectorTest` covers normalized findings, and the desktop review uses them before sending.

Adopt `TERM-WL-006` now beyond the already implemented bracketed paste wrapper.
Audatty should inspect local paste content before sending it to a remote shell.
The initial inspector should detect multi-line paste, trailing newline, control characters, and bidi controls.
Destructive-command pattern detection is deferred to a later phase because it needs more policy design to avoid noisy or
misleading warnings.

Paste inspection must never silently rewrite pasted text.
User-selected actions may include cancel, paste as-is, strip final newline, paste line by line, or open in the command
editor.
Paste inspection should be policy-driven.
The initial policy may be application-wide, but the architecture should allow profile or group policy later.
Paste inspectors must also follow the server-aspect plug-in rule when they evaluate content against platform-specific
syntax or operational conventions.
The initial generic inspector can cover platform-neutral hazards such as multiline paste, trailing newline, control
characters, and bidi controls.
Future inspectors may add shell-specific, operating-system-specific, database-specific, Kubernetes-specific, or
infrastructure-tool-specific checks without changing the paste-review UI.
Inspector implementations must return normalized findings with severity, explanation, affected range when available, and
safe user actions.

### Minimal Terminal Feature Policy

**Foundation completed.** [ADR 0014](0014-phase-6-7-foundation-slices.md#subphase-plan) tracks the policy service and decision logging.

Adopt a small version of `TERM-WL-016` now.
The immediate goal is a shared policy surface for paste inspection and future OSC 52, OSC 8, inline graphics, and
capability reporting.
The first policy can be application-wide with saved-server overrides added later.

The initial defaults should be conservative:

- Paste inspection enabled.
- Remote clipboard write requests denied or ignored until OSC 52 is implemented.
- Hyperlinks parsed but not opened automatically.
- Inline graphics disabled.
- Capability reporting limited to features actually implemented.
- Shell integration markers treated as advisory.

Policy decisions should be logged with reasonable detail.
Logs should include decision kind, outcome, session/profile identity, and non-sensitive reason codes.
Logs must not include pasted secret text, clipboard payloads, credentials, or raw sensitive terminal output.

### OSC 7 And OSC 133 Parsing

Adopt parsing for `TERM-WL-002` and `TERM-WL-003` in Phase 6, and adopt modest product consumers in Phase 7.
OSC 133 markers should update a per-session shell state model.
OSC 7 should update a per-session current-working-directory model.
OSC 133 shell integration should be opt-in.
Audatty should not silently install or assume shell integration.
OSC 133 markers should be treated as advisory.
Malformed, missing, or out-of-order markers should degrade semantic confidence rather than corrupting the terminal
screen.
The state machine should tolerate partial marker sequences and recover to unknown or candidate states when markers are
inconsistent.
Nested shells and sudo should be represented as uncertainty until a later integration can identify context boundaries
more reliably.
Before native TMUX integration, OSC 133 markers inside tmux should be associated with the visible terminal stream only.
Per-pane interpretation belongs in Phase 8 after pane identity is modeled.
The expected Phase 8 direction is tmux control mode with a separate parser instance per pane, subject to a dedicated
design decision.
OSC 7 host mismatches should be preserved and shown as advisory signals.
The semantic model should store the SSH target host, the OSC 7 host component, the path, and a mismatch flag.
The UI can present this as possible nested context.
MCP DTOs should expose the mismatch so agents do not assume the cwd belongs to the original SSH target.
Future nested SSH, container, and Kubernetes features can refine this into a structured execution-context stack.

Near-term UI exposure should be modest.
The status area or diagnostics can show prompt state and current directory.
SFTP follow-current-directory is adopted as the first follow-up consumer of the current-directory semantic state.
The SFTP dialog may offer an explicit use-terminal-current-directory option when an active session under the same saved
server has a trusted OSC 7 path.
The option must stay disabled when the OSC 7 host does not match the SSH target host, but the UI may explain the
mismatch.
Adopt a bounded semantic command transcript foundation once OSC 133, OSC 7, and event routing are stable.
The first transcript model stores command lifecycle metadata, cwd, host, exit status, and advisory output byte ranges
without raw command text or terminal output.

## Defer

**Basic OSC 52 clipboard writes and OSC 8 hyperlinks delivered.** The policy service gates clipboard writes, and explicit hyperlink activation goes through URI validation and confirmation.

Adopt basic OSC 52 clipboard writes behind the terminal feature policy and an explicit user approval UI.
The parser may carry the encoded payload to the application event handler, but semantic snapshots, diagnostics, MCP
DTOs, and logs must retain only redacted selection, size, and decision metadata.
Adopt basic OSC 8 hyperlink click behavior for explicit user activation.
The initial UI should require a modifier-click, validate the URI, limit opening to HTTP and HTTPS, and ask for
confirmation before launching the system browser.
Unsupported OSC 8 hyperlinks should still be stored as semantic ranges even when the clickable UI refuses to open them.
This preserves information for future transcript/export and allows broader URI policy work to proceed without coupling
it to the first parser slice.
Defer inline graphics until parser limits, renderer memory accounting, and scrollback eviction behavior are implemented.
Defer terminal capability query responses until there is a registry of implemented features and a way to avoid
advertising unsupported capabilities.
Defer raw command text, raw output retention, transcript export, and copy-last-command-output until transcript privacy,
redaction, and retention policy are designed.
Defer non-HTTP hyperlink schemes, automatic hyperlink opening, and richer hover previews until the URI policy model has
per-scheme rules.
Defer native tmux integration to Phase 8 because it changes the session model beyond terminal protocol parsing.
Defer advanced keyboard protocols such as Kitty keyboard until baseline xterm compatibility gaps are closed.
Defer destructive-command paste pattern detection until the paste policy model has enough context and testing to avoid
excessive false positives.

## Required Changes

### Phase 6 Terminal Core

`terminal:core` needs a parser architecture update.
The parser should separate byte decoding, control-sequence recognition, protocol-variant handling, normalized terminal
operations, screen mutation, and semantic event emission.
The screen model should remain independent of Swing and SSH.
Parser configuration should include payload limits for OSC, DCS, APC, and PM.

The parser should be selected through a small interface rather than direct construction of a concrete parser class.
The first implementation should be the default VT/xterm parser.
Alternative implementations should be able to produce the same normalized operations without requiring Swing renderer
changes.

Normalized output should be the renderer contract.
Examples include printable cells, cursor movement, scroll-region changes, style changes, semantic events, and
policy-relevant requests such as clipboard or hyperlink events.
Terminal-specific quirks should be handled before data reaches the renderer.

The terminal model needs a small semantic state carrier.
This should include current shell state, current working directory, focus reporting mode, cursor shape state, and
terminal feature flags.
It should not contain app UI classes or SSH transport classes.

Server-aspect plug-ins should use narrow interfaces and registry-based selection instead of direct construction.
Initial registries are expected for terminal parsers, semantic heuristics, and paste inspectors.
Selection may start from saved-server profile settings and later incorporate policy, negotiated capabilities, or
observed semantic context.
Each plug-in family must publish normalized outputs that downstream components can consume without knowing which
implementation produced them.

Terminal identity advertisement should be conservative by default.
Near-term candidates are `$TERM=xterm-256color` while xterm compatibility remains the target baseline and
`COLORTERM=truecolor` only when truecolor parsing and rendering are stable enough to advertise deliberately.
A future Audatty-specific terminfo name should exist only if the project is prepared to ship and maintain matching
terminfo entries.
The advertised identity may become configurable, but capability reporting should eventually be driven by an explicit
capability registry.
Until then, conservative advertising is safer than optimistic advertising.

### Phase 6 Terminal Swing

`terminal:swing` needs renderer support for additional cell attributes and cursor shape.
It also needs focus event routing only when the terminal core reports that focus reporting is enabled.
Mouse input should continue to allow a local-selection override.

If synchronized output is implemented in this phase, Swing should buffer repaint requests during synchronized update
mode and force a repaint on timeout or explicit mode exit.
The parser should keep processing bytes while painting is deferred.

### Phase 7 App Module

The app module needs a paste-review UI that can reuse the command editor for non-trivial paste changes.
It also needs a semantic session model, terminal policy holder, and a small diagnostics surface for parser events and
terminal capability state.
Settings persistence must be updated for any new user-visible policy or parser-limit options.
`doc/configuration/options.md` must be updated in the same changes that add configuration.
The app module also needs registration and selection points for semantic heuristic plug-ins and paste inspector
plug-ins.
The paste-review UI should consume normalized inspection findings rather than concrete inspector classes.
The semantic session aggregation layer should consume normalized heuristic observations rather than concrete platform
heuristics.

The semantic session model should be exposed through narrow services.
Suggested initial services are:

- `SessionSemanticStateSource` for immutable snapshots.
- `SessionSemanticEventSink` for app-level event aggregation.
- `SessionPolicyContextSource` for paste, clipboard, hyperlink, probe, and MCP policy decisions.

These names are illustrative.
The important boundary is that UI, MCP, terminal core, and SSH transport should not share mutable state directly.

### Phase 6 And Phase 7 Tests

Parser tests should move toward captured byte-stream fixtures for common applications.
Initial fixtures should cover Vim help scrolling, tmux status updates, OSC termination by BEL and ST, malformed OSC/DCS
limits, bracketed paste, focus mode, cursor shape, and synchronized output.

Tests should remain deterministic and should not depend on a live SSH server or local terminal.
Use JUnit Jupiter and AssertJ.
Prefer parameterized tests for protocol matrix behavior.

### Documentation

The terminal fidelity ADR should be extended or followed by implementation ADRs when a slice materially changes
architecture.
User-facing docs should clearly separate local paste inspection, remote bracketed paste, remote clipboard requests,
hyperlinks, and shell integration trust.

### Later TMUX-Aware Features

The later TMUX-aware phase inherits the original ADR 0001 Phase 6 purpose and scope.
It should start only after Phase 6 has stabilized core parser behavior, after Phase 7 has established semantic event and
policy boundaries, and after ADR 0018 maturity work has landed.

The TMUX decision should explicitly reuse the inserted phase outcomes:

- Use terminal semantic events where they help detect pane state.
- Use focus, mouse, cursor, and synchronized-output support as prerequisites for good TMUX behavior.
- Keep control-mode exploration separate from ordinary terminal parsing.
- Preserve a lightweight fallback path for users who only want automatic attach or session discovery.

### Phase 8 Stabilization And Maturity

Phase 8 inherits the original ADR 0001 Phase 7 purpose and scope.
The packaging and maturity work should include a terminal-protocol security review.
That review must cover parser limits, paste policy, semantic event trust, clipboard handling if implemented by then,
hyperlink handling if implemented by then, and diagnostics redaction.

## Related Wishlist Dependencies

`APP-WL-003` presentation-mode work benefits from the shared renderer and cursor-shape support.
`APP-WL-004` automation and stored input sequences should use paste inspection when replaying arbitrary text into a
shell.
`SSH-WL-003` blast-radius display and `SSH-WL-007` privilege-awareness work should later feed terminal policy decisions.
`SSH-WL-009` structured probes should prefer no-PTY exec and should not depend on terminal protocol semantics.
`SSH-WL-020` connection and terminal health diagnostics should consume connection-path, SSH lifecycle, terminal health,
and semantic session state rather than scraping UI state.
The original TMUX-aware Phase 6 from ADR 0001 is now Phase 8 and should consume the terminal-protocol foundation rather
than compete with it.
MCP control-plane growth from ADR 0006 should consume semantic session snapshots and policy decisions before it exposes
terminal input or raw terminal output.

## Validation Plan

Automated validation should cover:

- Fragmented CSI, OSC, DCS, APC, and PM sequences.
- [x] Payload limit enforcement for string controls.
- [x] Unknown sequence recovery without visible garbage.
- [x] Existing screen mutation behavior, including alternate screen, scroll regions, scrollback, and SGR attributes.
- [x] Paste inspection warnings and user-selected paste transformations.
- OSC 133 shell-state transitions with missing and out-of-order markers.
- [x] OSC 7 URI parsing and invalid payload handling.
- Semantic session snapshot updates for connection state, cwd, shell state, paste events, policy decisions, and active
  forwarding state.
- [x] Redacted MCP DTO construction from semantic session snapshots.
- [x] Focus mode parsing and focus event emission only when requested.
- [x] Cursor-shape parsing and rendering state.
- Synchronized output timeout behavior.

Manual validation should cover:

- Vim and Vim help scrolling.
- tmux with mouse mode and status updates.
- less, htop, and a shell with bracketed paste enabled.
- Local text selection override while remote mouse mode is active.
- Large malformed OSC/DCS streams from a disposable remote command.
- Paste warnings for multi-line and trailing-newline content.

## Consequences

This roadmap gives terminal work a safe order.
It prioritizes parser correctness and safety before high-risk local integrations.
It also creates a path toward shell-aware features such as prompt idle detection, SFTP following cwd, and semantic
transcripts without coupling them directly to Swing or SSH transport.

The near-term phase will increase terminal-core complexity.
That complexity is justified only if it remains deterministic, bounded, and covered by parser fixtures.
Future features that consume remote-provided metadata must treat that metadata as advisory unless a later policy
explicitly says otherwise.
