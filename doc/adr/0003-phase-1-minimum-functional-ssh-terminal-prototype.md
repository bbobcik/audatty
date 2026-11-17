# ADR 0003: Phase 1 Minimum Functional SSH Terminal Prototype

## Status

Accepted

## Date

2026-05-28

## Context

ADR 0001 defines Phase 1 as the minimum functional SSH terminal prototype.
ADR 0002 completed the project foundation: a Java 25 Gradle multi-module
application with a placeholder Swing window, terminal core placeholder types,
SSH scaffolding, settings scaffolding, Guice wiring, dependency conventions, and
initial tests.

Phase 1 should prove the end-to-end data path for one interactive SSH shell:
connection setup, authentication, host-key verification, PTY allocation,
terminal parsing, Swing rendering, keyboard input, resize propagation,
clipboard interaction, and connection error reporting.

This phase should prioritize architecture correctness and security-sensitive
behavior over a polished product surface. It is acceptable for the connection UI
to remain simple and for terminal emulation to be incomplete, provided the
limitations are explicit and the design leaves room for later fidelity work.

## Feature List

Phase 1 is expected to implement these features:

- Basic application configuration store.
- Single active SSH shell session.
- Simple connect dialog collecting host, port, username, and authentication
  method (with remembered last values or pre-filled from CLI arguments).
- Password authentication.
- Public-key authentication with a user-selected private key file.
- OpenSSH-compatible `known_hosts` lookup.
- Trust-on-first-use prompt for unknown host keys.
- Changed host-key rejection by default with a clear diagnostic.
- SSH client lifecycle abstraction in `:ssh`, independent of Swing.
- PTY allocation for the remote shell with `TERM=xterm-256color`.
- Remote shell start and clean channel/session/client shutdown.
- Terminal size negotiation on connection.
- Terminal resize propagation from Swing to the SSH channel PTY.
- SSH output streaming into terminal core.
- Keyboard input mapping from Swing into the SSH channel.
- Basic ANSI/VT terminal parser sufficient for common shell output.
- Basic alternate-screen support sufficient for Phase 1 exploratory use, with
  richer support deferred to later terminal-fidelity work.
- Terminal screen model with cursor position, attributes, basic colors, line
  wrapping, clearing, and scrolling.
- Scrollback buffer with a temporary configurable default size.
- Swing terminal renderer replacing the Phase 0 placeholder panel.
- Basic caret/cursor rendering.
- Clipboard copy and paste.
- Developer-facing Swing terminal simulation tool for exercising terminal input
  and output without a live SSH connection.
- Simulation tool capture/export support so observed input/output scenarios can
  be converted into regression test cases later.
- Visible connection state: disconnected, connecting, connected, disconnecting,
  failed.
- User-facing diagnostics for authentication failure, host-key failure, network
  failure, and remote channel closure.
- Unit tests for host-key policy, connection state transitions, terminal parser
  behavior, terminal buffer behavior, input mapping, and resize event handling
  where practical.
- Documentation of known terminal emulation limitations after implementation.

Features currently out of scope for Phase 1:

- Tabs or multiple simultaneous sessions.
- Persisted profiles.
- Saved passwords or managed credential storage.
- Encrypted private-key passphrase handling.
- Port forwarding.
- SFTP or file transfer.
- Anti-idle behavior.
- TMUX-aware behavior.
- Full xterm compatibility.
- Mouse reporting.
- Truecolor, wide-character, combining-character, and advanced Unicode
  behavior beyond what falls out naturally from the initial implementation.
- Application packaging or installer work.

## Subphase Strategy

Phase 1 covers several independently risky subsystems. It should therefore be
implemented as a sequence of reviewable subphases. Each subphase should normally
land as one focused commit, unless implementation reveals a clear reason to
split an individual subsystem further.

Subphase commits should keep the application buildable and the unit test suite
passing. Manual SSH validation is expected only after the integration subphases
begin; earlier subphases should rely on deterministic unit tests and fakes.

The proposed subphases are:

1. [x] Phase 1A: terminal core screen model.
2. [x] Phase 1B: terminal parser.
3. [x] Phase 1C: Swing terminal view and local input surface.
4. Phase 1D: Swing terminal simulation and capture tool.
   **Simulator and capture export completed.** The export includes inputs and visible screen text, while attributed cells, parser diagnostics, and scrollback remain outside the format.
5. [x] Phase 1E: SSH connection model and host-key policy.
6. [x] Phase 1F: SSH authentication and shell channel lifecycle.
7. [x] Phase 1G: application session orchestration and connect UI.
8. Phase 1H: end-to-end wiring, manual validation, and documentation cleanup.
   **Wiring, automated build, and documentation completed.** The [validation notes](#validation-notes) track the manual SSH validation separately.

## Implementation Steps

The proposed Phase 1 implementation sequence is grouped by subphase.

### Phase 1A: Terminal Core Screen Model

Purpose: create a deterministic terminal state model independent from Swing and
SSH.

Scope:

- Replace placeholder terminal core types with a real screen model.
- Model terminal size, rows, cells, cursor position, text attributes, tab stops,
  scrollback, and resize behavior.
- Define how the model represents default colors, basic colors, and empty cells.
- Keep the API usable by both parser tests and Swing rendering.

Validation:

- Add parameterized tests for printable cell placement, cursor movement helpers,
  line wrapping boundaries, scrollback, tab stops, and resizing.
- Run `.\gradlew.bat :terminal:core:test`.

Suggested commit boundary:

- `Phase 1A: add terminal screen model`

### Phase 1B: Terminal Parser

Purpose: convert server output bytes into deterministic terminal model updates.

Scope:

- Implement a streaming UTF-8 and ANSI/VT parser for the initial supported
  sequence set.
- Preserve parser state across arbitrary input chunks.
- Support C0 controls, CSI cursor movement, erase operations, SGR attributes,
  scrolling, and any minimal DEC private modes accepted for Phase 1.
- Safely ignore or skip unsupported OSC, DCS, and unknown controls without
  corrupting parser state.
- Define a small response path for terminal queries only if needed by the
  initial supported behavior.

Validation:

- Add parser tests for printable text, chunk boundaries, carriage return, line
  feed, backspace, tab handling, clears, cursor movement, SGR attributes,
  scrolling, malformed or unknown sequences, and resize-sensitive behavior.
- Run `.\gradlew.bat :terminal:core:test`.

Suggested commit boundary:

- `Phase 1B: add terminal parser`

### Phase 1C: Swing Terminal View And Input Surface

Purpose: replace the placeholder terminal panel with a renderer and local input
surface that still has no SSH dependency.

Scope:

- Render the terminal core model in `:terminal:swing`.
- Add cursor rendering, dirty repaint strategy, selection, copy, paste entry
  point, and size-to-row/column calculation.
- Emit terminal resize notifications as row/column sizes.
- Implement input mapping for printable characters, Enter, Backspace, Tab,
  Escape, arrow keys, Home, End, Page Up, Page Down, Delete, and common modifier
  combinations.
- Keep rendering and input encoding separate from SSH transport.

Validation:

- Add deterministic tests for input mapping and resize calculation where
  practical without fragile UI automation.
- Keep Swing tests headless where possible.
- Run `.\gradlew.bat :terminal:swing:test`.

Suggested commit boundary:

- `Phase 1C: add Swing terminal component`

### Phase 1D: Swing Terminal Simulation And Capture Tool

Purpose: provide a developer-facing GUI tool for exercising terminal behavior
without a live SSH connection, including malformed input, edge cases, and
reproducible scenario capture.

Scope:

- Add a development tool entry point that hosts the real Swing terminal
  component and terminal core parser/model.
- Allow scripted server-to-client byte input using readable text, escaped
  control notation, hex bytes, or loaded fixture files.
- Allow interactive client-to-server input through the same input path used by
  the real terminal component.
- Show the rendered terminal view and a textual diagnostic view of the terminal
  model, cursor, attributes, modes, parser state, scrollback, and emitted
  client-to-server bytes.
- Support fault-oriented scenarios such as split escape sequences, malformed
  UTF-8, unknown CSI/OSC/DCS sequences, rapid output bursts, resize events,
  paste events, and special-key input.
- Capture scenario data: input byte streams, chunk boundaries, resize events,
  user input events, emitted terminal responses, final screen text, selected
  attributes, and any parser diagnostics.
- Export captured scenarios in a deterministic repository-friendly format that
  can later become parser, renderer, or input-mapping regression test fixtures.
- Keep the tool independent from SSH transport; it should simulate terminal
  input/output streams, not open network connections.

Validation:

- Add tests for capture/export data structures and deterministic serialization.
- Add tests for any scenario decoding helpers used by the tool.
- Manually exercise the tool with representative normal, malformed, and
  edge-case streams.
- Run `.\gradlew.bat :terminal:swing:test` and any affected application tests.

Suggested commit boundary:

- `Phase 1D: add terminal simulation tool`

### Phase 1E: SSH Connection Model And Host-Key Policy

Purpose: define SSH connection inputs and implement host-key verification before
real shell lifecycle work.

Scope:

- Define connection parameters, authentication method model, host-key result
  model, and connection-state model in `:ssh`.
- Implement OpenSSH-compatible `known_hosts` lookup where practical.
- Store accepted host keys in an Audatty-managed known-hosts file.
- Implement unknown-host trust-on-first-use decision flow behind an interface.
- Implement accepted-key persistence.
- Reject changed host keys by default with a diagnostic that can be surfaced by
  the UI later.
- Keep host-key policy testable without network access.

Validation:

- Add host-key policy tests for known key acceptance, unknown key trust,
  unknown key rejection, changed key rejection, host alias matching where
  supported, and persistence behavior.
- Run `.\gradlew.bat :ssh:test`.

Suggested commit boundary:

- `Phase 1E: add SSH host-key policy`

### Phase 1F: SSH Authentication And Shell Channel Lifecycle

Purpose: establish real SSH session/channel lifecycle independent from Swing.

Scope:

- Implement SSH client/session/channel lifecycle management with Apache MINA
  SSHD.
- Support password authentication.
- Support public-key authentication with a selected private key file.
- Request a PTY with `TERM=xterm-256color`.
- Start the remote shell.
- Expose input, output, resize, close, and failure events through transport
  abstractions.
- Ensure clean channel, session, and client shutdown.

Validation:

- Add unit tests around lifecycle state transitions using fakes where direct
  Apache MINA SSHD testing would require network access.
- Add narrowly scoped integration or manual validation notes for real SSH
  behavior.
- Run `.\gradlew.bat :ssh:test`.

Suggested commit boundary:

- `Phase 1F: add SSH shell session lifecycle`

### Phase 1G: Application Session Orchestration And Connect UI

Purpose: connect the independent terminal and SSH subsystems through an
application-level coordinator.

Scope:

- Add a session coordinator in `:app` or an appropriate application layer.
- Wire remote output into the terminal parser.
- Wire local terminal input and parser-generated responses into the SSH channel.
- Wire terminal resize notifications into SSH `window-change` requests.
- Add a simple connect dialog collecting host, port, username, and
  authentication method.
- Remember last connection values through the basic settings store or pre-fill
  them from CLI arguments, without introducing full profiles.
- Expose temporary settings needed for Phase 1 use, including scrollback size.
- Add connect and disconnect actions.
- Surface connection state and diagnostics in the main window.
- Keep blocking SSH work off the Swing Event Dispatch Thread.

Validation:

- Add coordinator tests using fake SSH and terminal collaborators.
- Add application wiring tests for the Phase 1 graph.
- Run `.\gradlew.bat :app:test`.

Suggested commit boundary:

- `Phase 1G: wire single-session application flow`

### Phase 1H: End-To-End Validation And Documentation Cleanup

Purpose: verify the complete prototype against real SSH behavior and record
known limitations.

Scope:

- Run the full Gradle test suite.
- Perform manual validation against a local or disposable SSH server.
- Verify password auth, public-key auth, unknown host-key trust, known host-key
  reuse, changed host-key rejection, colored output, resize propagation with
  `stty size`, scrollback, copy/paste, and exploratory use of `less`, `vim`, or
  `top`.
- Use the terminal simulation tool to capture any observed terminal defects or
  incompatibilities that should become future regression cases.
- Document known terminal emulation limitations.
- Update README usage notes if Phase 1 changes how the application is run or
  tested.
- Update this ADR or add follow-up ADRs if implementation stabilizes additional
  architectural decisions.

Validation:

- Run `.\gradlew.bat build`.
- Record manual validation results, captured scenarios, and known gaps.

Suggested commit boundary:

- `Phase 1H: document Phase 1 validation`

## Architectural Constraints

- `:terminal:core` must not depend on Swing or SSH.
- `:terminal:swing` may depend on `:terminal:core`, but must not depend on SSH
  transport implementation details.
- `:ssh` must not depend on Swing rendering.
- SSH host-key verification must not be bypassed.
- Blocking SSH operations must not run on the Swing Event Dispatch Thread.
- Terminal parser behavior should be deterministic and covered by focused unit
  tests.
- The terminal simulation tool must exercise the same parser, model, renderer,
  and input encoder used by the real terminal path.
- Captured simulation scenarios must be deterministic and suitable for later
  conversion into regression fixtures.
- Network-dependent validation should be manual or integration-style and should
  not make the normal unit test suite depend on an ambient SSH server.
- Dependency versions and bundles must remain centralized in
  `gradle/libs.versions.toml`.
- Tests should use JUnit Jupiter and AssertJ, with parameterized tests as the
  default when behavior has multiple meaningful cases.

## Initial Supported Terminal Behavior

The initial parser should target enough behavior for ordinary shell interaction
and exploratory use of common full-screen tools. The proposed starting set is:

- Printable text.
- C0 controls needed for shell interaction: NUL ignore, BEL ignore or hook,
  BS, HT, LF, CR, ESC.
- CSI cursor movement: CUU, CUD, CUF, CUB, CNL, CPL, CHA, CUP.
- CSI erase operations: ED and EL.
- SGR reset, bold, faint if easy, underline, inverse, foreground colors, and
  background colors.
- Basic 8-color and 256-color SGR handling.
- Save and restore cursor if needed by common output.
- Basic alternate-screen support, while full correctness is deferred to later
  terminal-fidelity work.

The implementation should document unsupported sequences encountered during
manual validation rather than expanding Phase 1 indefinitely.

## Validation Plan

Automated validation should cover deterministic behavior:

- Host-key policy outcomes.
- Authentication option modeling.
- Connection state transitions.
- Terminal parser state changes.
- Terminal buffer resizing and scrollback.
- Swing input mapping where it can be tested without fragile UI automation.
- Terminal simulation capture/export behavior.
- Session coordinator behavior with fake SSH and terminal collaborators.

Manual validation should cover real end-to-end behavior:

- Connect to a local or disposable Linux SSH server.
- Authenticate with a password.
- Authenticate with a private key.
- Accept an unknown host key and reconnect successfully.
- Reject a changed host key.
- Run commands that produce colored output.
- Resize the window and verify the remote `stty size` changes.
- Use scrollback after producing more output than fits on screen.
- Copy terminal text and paste into the remote shell.
- Exercise `less`, `vim`, and `top` as exploratory terminal fidelity checks.
- Capture notable terminal defects or edge cases with the simulation tool for
  later regression-test construction.

## Exit Criteria

Phase 1 is complete when:

- A user can open one SSH shell session from the desktop application.
- Password and public-key authentication are available.
- Host-key verification is deliberate, OpenSSH-compatible where practical, and
  rejects changed keys by default.
- The remote shell receives `TERM=xterm-256color`.
- Basic shell output is rendered in the Swing terminal component.
- Keyboard input reaches the remote shell.
- Terminal resize events update the remote PTY size.
- Scrollback, copy, and paste work at a basic level.
- The terminal simulation tool can inject server-to-client streams, exercise
  local input, show diagnostic state, and export captured scenarios for later
  regression tests.
- Connection state and common failures are visible to the user.
- The main unit test suite passes.
- Known terminal emulation limitations are documented for later phases.

## Consequences

Phase 1 will replace the placeholder terminal surface with a real but limited
terminal implementation. This introduces the core architectural risk of the
project early, while still avoiding multi-session workflows, profile
persistence, and advanced network features.

The phase is expected to produce incomplete terminal fidelity. That is
acceptable if the parser and model boundaries are stable, testable, and easy to
extend in Phase 2 and Phase 4.

## Validation Notes

- The full Gradle build passed with `.\gradlew.bat build`.
- SSH container integration tests can be run with
  `.\gradlew.bat :ssh:integrationTest`; they use Testcontainers to exercise
  real OpenSSH server combinations without depending on an ambient SSH host.
- Automated validation covers terminal model behavior, parser behavior, Swing
  input and rendering support, simulation capture/export, settings persistence,
  host-key policy, SSH lifecycle modeling, and application orchestration.
- Manual end-to-end validation against a real SSH server still requires an
  available local or disposable SSH target.
- The terminal simulator can be launched with
  `.\gradlew.bat :terminal:sim:run` to capture terminal
  defects and edge cases for later regression-test construction.

## Accepted Scope Decisions

- Accepted host keys will be persisted in an Audatty-managed known-hosts file
  rather than modifying the user's default OpenSSH `known_hosts` file.
- Encrypted private-key passphrase handling is deferred.
- Phase 1 will include basic alternate-screen support, with fuller correctness
  deferred to later terminal-fidelity work and possible specialized handling for
  selected applications such as TMUX considered later.
- Multiline paste safety prompts are deferred.
- Scrollback size will be exposed as a temporary setting before full profile
  support exists.
