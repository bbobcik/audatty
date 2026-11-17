# ADR 0001: Development Plan

## Status

Approved

## Date

2026-05-28

## Context

Audatty is intended to be a desktop SSH terminal client implemented in Java 25 with a Swing user interface and Apache
MINA SSHD for SSH connectivity. The product inspiration is KiTTY and PuTTY, with a stronger focus on modern terminal
behavior and a maintainable Java desktop codebase.

The long-term goal is a stable multi-session terminal client with modern Linux TTY support, connection management, and
selected distinguishing features such as deeper TMUX awareness where feasible. This ADR defines the first implementation
roadmap so subsequent ADRs and phase plans can be scoped consistently.

Key requirements for the minimum viable product are:

- SSH shell sessions.
- Password authentication.
- Public-key authentication.
- `known_hosts` host-key verification.
- `xterm-256color` terminal behavior.
- Terminal resize propagation.
- Copy and paste.
- Scrollback.

The next phase should add:

- Tabs.
- Basic session profiles.

Later phases should address:

- Richer modern TTY support, including mouse reporting.
- Multiple sessions with a suitable connection manager.
- Native or semi-native support of TMUX panes and windows, if feasible.
- Port forwarding.
- File transfers.
- Anti-idle behavior to reduce accidental disconnection from shell `TMOUT` or similar idle policies.

## Decision

We will implement Audatty in staged phases, keeping each phase independently usable and testable. The first phase will
focus on proving the core terminal and SSH architecture, not on a polished product surface. Later phases will expand the
user model, session model, and terminal fidelity after the core data path is stable.

The planned phases are:

1. Phase 0: Project foundation.
2. Phase 1: Minimum functional SSH terminal prototype.
3. Phase 2: Usable single-window client.
4. Phase 3: Multi-session workflow, profiles, and MCP.
5. Phase 4: Terminal fidelity and Linux TTY completeness.
6. Phase 5: Network power features and file transfer.
7. Phase 6: TMUX-aware features.
8. Phase 7: Stabilization, packaging, and operational maturity.

## Cross-Cutting Technology Decisions

- All aspects must be sufficiently covered by non-trivial tests.
  We will prefer modern JUnit + AssertJ, using parameterized tests as the preferred approach.
  We'll also include appropriate Java Flight Recorder metrics for runtime diagnostics and performance review.
- The main framework for the application will be Guice.
- Lombok is allowed and preferred.
- Custom annotation processing (when warranted) is allowed - this may be suitable e.g. for MCP implementation.
- Logging will be handled by Logback.
- Each phase must have associated ADR.
  If needed, there may be more than 1 ADR per phase (for example, one per each major feature).
- All stabilized design decisions that are relevant for coding agents must be recorded so that subsequent agent
  invocations will heed them.
- Instructions in `.github/skills` should be observed by coding agents.

## Phase 0: Project Foundation

**Completed.** [ADR 0002](0002-phase-0-project-foundation.md#action-plan) records the foundation work delivered in `041682e`.

Purpose: establish the project skeleton and technical ground rules before feature work begins.

Expected outcomes:

- Java 25 build configured with a conventional project structure.
- Gradle configured as the build tool.
- Multi-module repository structure established from the start.
- Swing application bootstrap with a minimal main window.
- Apache MINA SSHD dependency selected and wired into the build.
- Logging facade and default logging backend selected.
- Basic project documentation structure established.
- ADR process established under `doc/adr`.
- Initial coding, formatting, and test conventions recorded.
- Custom Swing terminal component architecture selected.
- JSON selected as the persistence format for profiles and user settings.

Exit criteria:

- A developer can clone the repository, build it, run tests, and launch a blank or placeholder desktop window.
- The project can accept phase 1 implementation work without reworking its structure.

## Phase 1: Minimum Functional SSH Terminal Prototype

**Implementation completed.** [ADR 0003](0003-phase-1-minimum-functional-ssh-terminal-prototype.md#subphase-strategy) records the delivered slices and tracks manual validation separately.

Purpose: prove the end-to-end SSH shell path and enough terminal emulation to use a normal remote shell.

Scope:

- Open one SSH shell session to a user-provided host, port, username, and authentication method.
- Support password authentication.
- Support public-key authentication using user-selected private keys.
- Verify host keys using an OpenSSH-compatible `known_hosts` file.
- Provide an explicit trust-on-first-use flow for unknown host keys.
- Reject changed host keys by default and present a clear diagnostic.
- Start remote shell with `TERM=xterm-256color`.
- Render basic terminal output with ANSI/VT escape handling sufficient for common shells and full-screen tools at
  prototype level.
- Send keyboard input to the remote shell.
- Propagate terminal resize events to the SSH channel PTY.
- Support clipboard copy and paste.
- Maintain scrollback.
- Provide clear connection state and error reporting.

Important implementation notes:

- Treat terminal emulation as a first-class subsystem with its own model, parser, renderer, and input mapping
  boundaries.
- Keep SSH transport code separate from Swing rendering code.
- Keep the first connection UI simple; a modal connect dialog is acceptable for this phase.
- Avoid profile persistence unless it becomes necessary for developer testing.

Suggested validation:

- Connect to a local or disposable Linux SSH server.
- Exercise interactive shell usage.
- Run commands that emit colored output.
- Resize the window and verify `stty size` changes remotely.
- Use `vim`, `less`, `top`, or similar full-screen programs as exploratory checks, while accepting that phase 1 may
  expose terminal gaps.
- Verify password auth, public-key auth, unknown host key handling, accepted host key reuse, and changed host key
  rejection.

Exit criteria:

- A single SSH shell session is usable for basic shell work.
- Authentication and host-key verification are implemented deliberately, not bypassed for convenience.
- Terminal resize, copy/paste, and scrollback work at a basic level.
- Known limitations of terminal emulation are documented for later phases.

## Phase 2: Usable Single-Window Client

**Implementation completed.** The single-window implementation and its validation plan are tracked in [ADR 0004](0004-phase-2-usable-single-window-client.md#implementation-steps).

Purpose: turn the prototype into a practical single-session application with better UX, errors, and maintainability.

Scope:

- Improve connection dialog ergonomics and validation.
- Add reconnect and disconnect commands.
- Add visible connection status.
- Add configurable font, font size, color theme, cursor style, and scrollback size.
- Add basic menu bar and keyboard shortcuts.
- Add safer paste behavior for multiline paste.
- Improve terminal selection behavior.
- Improve focus handling and keyboard mapping.
- Add structured error messages for authentication failure, network failure, host-key failure, and remote channel
  closure.
- Add tests around terminal parser behavior, host-key policy, and connection state transitions where practical.

Exit criteria:

- The application is comfortable enough for repeated single-session use.
- Failure modes are understandable to users and diagnosable by developers.
- The terminal subsystem has enough tests to make later fidelity work safer.

## Phase 3: Multi-Session Workflow, Profiles, and MCP

**Core workflow completed.** [ADR 0005](0005-phase-3-multi-session-workflow-profiles-and-mcp.md#implementation-steps) and [ADR 0026](0026-session-workspace-and-windowing.md) define the delivered connection-tree and session-window workflow.

Purpose: support daily usage patterns with multiple connections and reusable connection settings.

Scope:

- Add tabbed sessions. **Superseded by the connection tree, session overview, and separate windows.**
- Add basic session profiles containing host, port, username, authentication preference, terminal settings, and optional
  startup command.
- Add profile create, edit, duplicate, delete, and connect actions.
- Persist profiles locally.
- Add a connection manager view suitable for selecting and launching profiles.
- Add per-tab connection state. **Delivered as per-session state in the connection tree and terminal header.**
- Add session close confirmation when a remote shell is active.
- Add keyboard shortcuts for tab navigation and new connections. **Delivered through session navigation and connection commands.**
- Expose a simple MCP server using a streaming HTTP endpoint for agentic use.

Design constraints:

- Do not let profile persistence leak secrets into plain configuration files.
- Prefer references to keys and system credential integration over storing credentials directly.
- Keep the session abstraction independent from tabs so future windows, panes, or detached sessions remain possible.
- Keep MCP integration optional and disabled unless explicitly configured.
- Do not expose terminal sessions or profile data through MCP without an explicit local trust model.

Exit criteria:

- Users can maintain a small set of profiles and work with multiple simultaneous SSH sessions.
- Tabs are stable under connect, disconnect, reconnect, and close flows.
- MCP server behavior has a defined local activation and access model.

## Phase 4: Terminal Fidelity and Linux TTY Completeness

**Core fidelity slices completed.** [ADR 0011](0011-phase-4-terminal-fidelity.md) and the [terminal capability guide](../tty/terminal-emulation.md) record the supported keyboard, mouse, color, and Unicode behavior and the remaining fidelity work.

Purpose: make Audatty behave like a modern terminal emulator for common Linux CLI and TUI programs.

Scope:

- Improve VT/xterm escape sequence coverage.
- Support alternate screen buffer behavior correctly.
- Support bracketed paste.
- Support mouse reporting modes used by common terminal applications.
- Support common keyboard protocol expectations for function keys, modifiers, cursor keys, and application keypad modes.
- Improve Unicode handling, combining characters, wide characters, and ambiguous-width behavior.
- Improve color support, including truecolor.
- Improve cursor rendering and selection edge cases.
- Add parser and rendering regression tests using captured terminal streams.

Exit criteria:

- Common terminal applications behave correctly enough for regular use.
- Terminal capabilities are documented, including known unsupported sequences.
- Captured-stream regression tests protect high-risk parser behavior.

## Phase 5: Network Power Features and File Transfer

Purpose: add features expected from mature SSH clients beyond interactive shells.

Scope:

- [x] Local, remote, and dynamic port forwarding.
- Forwarding lifecycle UI: create, start, stop, inspect, and remove.
  **Saved-rule editing and Named Tunnels completed.** Start and stop are available for supported rules in Named Tunnels.
- [x] SFTP file browser or transfer panel.
- [x] Upload and download operations.
- [x] Transfer progress, cancellation, overwrite handling, and basic error recovery.
- [x] Anti-idle mechanism, configurable per profile.
- [x] Keepalive options distinct from anti-idle shell interaction.
- [x] Optional command or no-op sequence strategy for preventing shell `TMOUT`, with clear risks documented.

See [ADR 0012](0012-phase-5-network-power-features.md), the [configuration guide](../configuration/options.md), and [ADR 0027](0027-shell-timeout-prompt-protocol.md).

Design constraints:

- Anti-idle behavior must be explicit and configurable because it can conflict with site policy.
- SSH keepalive and shell anti-idle are different mechanisms and should not be presented as equivalent.
- Port-forwarding state should be visible and easy to stop.

Exit criteria:

- Users can configure and use common forwarding scenarios.
- Users can transfer files without leaving the application for basic SFTP workflows.
- Anti-idle behavior is available but controlled.

## Phase 6: TMUX-Aware Features

**Native integration remains deferred.** [ADR 0027](0027-shell-timeout-prompt-protocol.md) records the delivered timeout companion for intentionally attached tmux sessions.

Purpose: explore and implement deeper integration for users who rely on TMUX, without compromising plain SSH terminal
correctness.

Potential scope:

- Detect when TMUX is running or when the user attaches to a TMUX session.
- Offer profile options for automatic TMUX attach or create.
- Provide UI affordances for TMUX sessions, windows, or panes if reliable introspection is feasible.
- Map selected local commands to TMUX commands where appropriate.
- Investigate control mode as an integration path.

Research questions:

- Can TMUX control mode provide enough stable structure for native panes and windows without reimplementing TMUX
  semantics?
- Should Audatty display TMUX panes as native Swing panes, or simply assist with TMUX session discovery and commands?
- How should local tabs interact with remote TMUX windows?

Exit criteria:

- A deliberate decision is made between lightweight TMUX convenience features and deeper native integration.
- Implemented TMUX behavior is reliable, optional, and does not degrade normal terminal sessions.

## Phase 7: Stabilization, Packaging, and Operational Maturity

Purpose: prepare Audatty for regular use outside the development environment.

Scope:

- [ ] Application packaging for target desktop platforms.
- [x] Treat Windows as the first-class packaging target.
- [x] Installer or portable distribution strategy.
- [ ] Application icon and desktop integration.
- [x] Configuration migration strategy.
- [ ] Crash reporting or diagnostic log export, if acceptable for the project.
- [ ] Security review of credential handling, host-key handling, file permissions, logging, and update flow.
- [ ] Performance profiling for large scrollback, fast output, and multiple sessions.
- [ ] Accessibility review for keyboard navigation, contrast, and font scaling.
- [x] User documentation.
- [ ] Release checklist.

The [build guide](../../README.md) documents the portable Windows image and launcher smoke test.
[ADR 0019](0019-modular-configuration-sources-and-tabs.md) and [ADR 0024](0024-transient-credentials-and-settings-migration.md) record configuration migrations.

Exit criteria:

- The application can be installed and used by non-developer users.
- Security-sensitive behavior has been reviewed.
- Performance and reliability are acceptable for long-running sessions.

## Cross-Cutting Architecture Principles

- Separate SSH transport, terminal emulation, terminal rendering, user settings, and session orchestration.
- Keep Swing UI code on the Event Dispatch Thread and isolate blocking SSH operations from it.
- Make connection state explicit and testable.
- Treat terminal parsing as deterministic state-machine logic with regression tests.
- Prefer OpenSSH-compatible formats for host keys and user expectations where practical.
- Avoid storing secrets directly in Audatty-managed files.
- Make security-sensitive shortcuts explicit; do not silently disable host-key verification.
- Design session abstractions before binding them too tightly to tabs.

## Risks

- Terminal emulation can grow unexpectedly large; phase boundaries must prevent it from consuming all early development.
- Apache MINA SSHD integration may require careful adaptation for host-key verification, PTY handling, and
  authentication UX.
- Swing rendering performance may become a constraint with high-throughput terminal output and large scrollback.
- Deep TMUX integration may be less feasible than lightweight TMUX command support.
- Anti-idle features may conflict with organizational policy if presented casually.
- Java 25 packaging and runtime expectations may affect distribution choices.

## Consequences

This plan prioritizes a secure, useful SSH terminal path before broad feature growth. The MVP will not be a full PuTTY
or KiTTY replacement, but it will exercise the core architectural risks early: SSH connection lifecycle, host-key
verification, PTY behavior, terminal parsing, rendering, and clipboard interaction.

By deferring tabs, profiles, forwarding, file transfer, and TMUX integration until after the single-session terminal is
usable, the project reduces the chance of building workflow features on top of an unstable terminal core.

## Open Questions

- Which credential storage mechanism should be used for saved authentication preferences?
- What level of TMUX integration is worth the complexity?
