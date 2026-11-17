# ADR 0004: Phase 2 Usable Single-Window Client

## Status

Accepted

## Date

2026-05-28

## Context

ADR 0001 defines Phase 2 as the usable single-window client phase. ADR 0003
completed the Phase 1 prototype: a single SSH shell session, custom terminal
model and parser, Swing terminal rendering, basic input, resize propagation,
copy and paste, Audatty-managed host-key storage, and a simple connect and
disconnect UI.

Phase 1 deliberately proved the core SSH and terminal data path before polishing
the user workflow. Phase 2 should keep the same single-session scope but make
the application comfortable enough for repeated use. It should improve
connection ergonomics, settings, terminal interaction, diagnostics, and test
coverage without introducing the broader multi-session model planned for
Phase 3.

The initial draft was reviewed before implementation. Review decisions are
incorporated below: bracketed paste is in scope, terminal title sequence
handling is deferred, encrypted private-key passphrase handling is deferred, and
profile-adjacent recent-connection storage is deferred to Phase 3 profile work.

## Feature List

Phase 2 is expected to implement these features:

- Main window menu bar with connection, terminal, view, and help actions.
- Keyboard shortcuts for connect, disconnect, reconnect, copy, paste, settings,
  special-key mode, clear screen or scrollback where appropriate, and
  application exit.
- Improved connect dialog layout, validation, defaults, and error presentation.
- Explicit reconnect command using the most recent successful connection
  parameters without storing secrets.
- Improved disconnect behavior, including disabled actions when disconnected
  and clear handling of in-progress connection attempts.
- Visible connection status that distinguishes disconnected, connecting,
  connected, disconnecting, failed, and remote-closed states.
  The status should indicate primary or alternate TTY screen state and whether
  special keys are controlled by the application or sent to the server.
- Structured user-facing diagnostics for authentication failure, network
  failure, host-key failure, private-key validation failure, channel open
  failure, and remote channel closure.
- Application preferences dialog for terminal font family, font size, color
  theme, cursor style, scrollback size, and paste behavior.
- JSON persistence for Phase 2 preferences in the existing settings subsystem.
- Terminal theme model with at least one default dark theme and one default
  light theme.
- Terminal font selection constrained to practical monospaced fonts where
  possible.
- Cursor rendering options, initially block, underline, and bar.
- Runtime application of terminal preferences without requiring restart where
  practical.
- Safer multiline paste behavior, including confirmation or explicit policy
  before sending pasted text containing line breaks.
- Bracketed paste support within the existing terminal parser and input
  boundaries.
- Improved terminal selection behavior for word selection, line selection, drag
  selection, and copy.
- Clearer clipboard behavior for copy, paste, and unavailable clipboard
  failures.
- Improved focus handling so terminal input focus is predictable after connect,
  dialog close, paste, reconnect, and window activation.
- Improved keyboard input mapping for common function keys, modifier
  combinations, application cursor mode, and common terminal shortcuts where
  Phase 1 coverage is incomplete.
- Modal special-key handling so cursor keys, navigation keys, and function keys
  can either control the application or be sent to the server.
- Terminal simulator improvements needed to reproduce Phase 2 interaction
  defects, especially paste, selection, focus, and theme scenarios.
- Documentation updates for Phase 2 settings, shortcuts, known terminal
  limitations, and manual validation.
- Automated tests for settings persistence, terminal preferences, paste policy,
  input mapping, connection action state, diagnostics mapping, reconnect
  behavior, and parser additions where practical.

Features currently out of scope for Phase 2:

- Tabs or multiple simultaneous terminal sessions.
- Persisted connection profiles.
- Saved recent-connection list outside full profile support.
- Saved passwords or managed credential storage.
- Encrypted private-key passphrase handling.
- Port forwarding.
- SFTP or file transfer.
- Anti-idle behavior.
- TMUX-aware behavior.
- Terminal title sequence handling.
- Full xterm compatibility.
- Mouse reporting beyond simulator-only support already present.
- Advanced Unicode behavior such as full grapheme clustering, combining
  character correctness, and East Asian ambiguous-width policy.
- Application packaging or installer work.

## Implementation Steps

**Implementation completed.** Commit `fc6a7d0` delivered the single-window client and focused tests.
The complete manual SSH validation matrix in step 18 has no recorded result here.

The proposed Phase 2 implementation sequence is:

1. Audit the Phase 1 UI, settings model, terminal panel, input encoder, and SSH
   session coordinator to identify the smallest stable extension points.
2. [x] Extend the settings model for terminal preferences and paste policy while
   preserving compatibility with existing Phase 1 settings files.
3. [x] Add terminal preference value objects for font, theme, cursor style,
   scrollback size, and paste behavior.
4. [x] Add tests for default settings, settings migration or fallback behavior, JSON
   serialization, and validation rules.
5. [x] Introduce a menu/action layer for connect, disconnect, reconnect, copy,
   paste, preferences, special-key mode, clear, and exit so menus and shortcuts
   share the same enabled-state logic.
6. [x] Add connection action-state tests using fake session coordinator
   collaborators.
7. [x] Improve the connect dialog validation and private-key error presentation
   without changing SSH transport boundaries.
8. [x] Implement reconnect using in-memory non-secret connection parameters from
   the most recent successful connection and make reconnect unavailable until a
   suitable previous connection exists.
9. [x] Replace ad hoc status text with a structured status and diagnostics model
   that maps internal failures to user-facing messages and exposes primary or
   alternate screen state plus special-key mode.
10. [x] Add tests for diagnostics mapping, connection-state transitions, and screen
    state reporting.
11. [x] Add the preferences dialog and runtime application of terminal preferences.
12. [x] Update the Swing terminal component to consume theme, font, cursor, and
    scrollback preferences without taking a dependency on SSH.
13. [x] Implement multiline paste policy and bracketed paste mode tracking and
    wrapping.
14. [x] Improve selection, copy, paste, and clipboard failure handling in
    `:terminal:swing`.
15. [x] Fill gaps in keyboard input mapping, especially function keys, modifiers,
    and application cursor mode.
16. Extend the terminal simulator and capture format only where Phase 2
    scenarios need additional observability.
17. Run focused module tests after each subsystem change, then run the full
    Gradle build.
18. Perform manual validation against a local or disposable SSH server,
    including reconnect, disconnect during connect, authentication failure,
    host-key failure, terminal preferences, copy, multiline paste, resize, and
    common full-screen applications.
19. [x] Update README and terminal documentation with Phase 2 usage notes,
    shortcuts, settings, validation notes, and known limitations.

## Architectural Constraints

- Keep `:terminal:core` independent from Swing, SSH, and application settings.
- Keep `:terminal:swing` independent from SSH transport implementation details.
- Keep `:ssh` independent from Swing rendering and application menu concerns.
- Do not bypass host-key verification.
- Do not store passwords or private-key passphrases in Audatty-managed JSON
  settings.
- Keep blocking SSH work off the Swing Event Dispatch Thread.
- Keep terminal parser and input behavior deterministic and covered by focused
  tests.
- Preserve the single-session application model during Phase 2; avoid designing
  menus, actions, or settings in a way that makes Phase 3 tabs harder.
- Keep dependency versions and coherent bundles centralized in
  `gradle/libs.versions.toml`.
- Use JUnit Jupiter and AssertJ, with parameterized tests as the default when a
  behavior has multiple meaningful cases.

## Validation Plan

Automated validation should cover:

- Settings defaults, validation, persistence, and compatibility with older JSON.
- Terminal preference value objects and runtime application logic.
- Menu and shortcut action enabled-state behavior.
- Reconnect behavior with fake SSH/session collaborators.
- Diagnostics mapping from internal failure categories to user-facing messages.
- Primary and alternate terminal screen state reporting.
- Special-key mode reporting.
- Multiline paste policy.
- Bracketed paste parser/input behavior.
- Selection and input-mapping behavior where practical without fragile UI
  automation.
- Terminal simulator capture additions if any are introduced.

Manual validation should cover:

- Launch the application and open the preferences dialog before connecting.
- Connect with password authentication.
- Connect with public-key authentication.
- Attempt connection with invalid host, invalid port, bad password, missing key
  file, and changed host key.
- Disconnect during connecting and while connected.
- Reconnect after a successful connection and after a failed connection.
- Change font, font size, theme, cursor style, and scrollback size.
- Copy selected terminal text.
- Paste single-line and multiline text using the configured paste policy.
- Paste text into an application that enables bracketed paste and verify the
  paste is bracket-wrapped.
- Resize the window and verify remote PTY size propagation.
- Exercise `less`, `vim`, `top`, or similar full-screen applications as
  exploratory checks.

## Exit Criteria

Phase 2 is complete when:

- The application is comfortable for repeated single-session use.
- Connection, disconnect, and reconnect actions are predictable and visibly
  state-aware.
- Primary or alternate terminal screen state is visible when the remote
  application changes screen buffers.
- Special-key mode is visible and can be toggled.
- Common failure modes are understandable to users and diagnosable by
  developers.
- Terminal preferences are persisted and applied consistently.
- Copy, paste, multiline paste safety, selection, focus, and common keyboard
  mappings are materially better than Phase 1.
- The terminal subsystem has broader tests around behavior that Phase 3 and
  Phase 4 will depend on.
- The full Gradle build passes.
- README and terminal documentation describe Phase 2 behavior and known
  limitations.

## Consequences

Phase 2 improves the single-session client without expanding into multi-session
workflow. This keeps the architecture focused on strengthening the terminal,
settings, diagnostics, and application action model before tabs and profiles add
more state.

Adding user preferences and richer UI actions will create APIs that Phase 3 can
reuse. Those APIs should be designed around session-neutral concepts so tabs,
profiles, and future connection-manager views can adopt them without forcing a
large rewrite.

## Deferred Decisions

- Terminal title sequence handling remains deferred to broader
  terminal-fidelity work.
- Encrypted private-key passphrase handling remains deferred.
- Saved recent connections and persisted profiles remain deferred to Phase 3.
