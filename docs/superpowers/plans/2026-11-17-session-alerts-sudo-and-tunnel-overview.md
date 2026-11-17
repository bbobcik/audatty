# Audatty Session Alerts, Desktop Sudo Approval, and Tunnel Overview Implementation Plan

> **For implementation** — Use `superpowers:executing-plans` for inline execution or `superpowers:subagent-driven-development` if delegation is requested.
> Complete each task through its focused acceptance check and logical commit.

**Goal** — Help operators notice activity in the right session, approve a sudo request for a specific SSH connection, and inspect and control forwarding across all open connections.

**Architecture** — Terminal parsing produces bounded observations and the desktop owns the session watch, focus, and alerts.
The SSH transport owns the sudo companion channel, forwarding listeners, and traffic counters.
The desktop binds those transport capabilities to connection attempts, operator actions, and visible session identities.

**Tech stack** — Java 25, Swing and Corusco, Apache MINA SSHD 2.20.1 at the planning baseline, Java Sound, JUnit Jupiter, AssertJ, and disposable OpenSSH fixtures.

**Spec** — The agreed behavior is captured below, with proposed defaults and tunnel lifecycle decisions identified.
Read the relevant portions of [ADR 0012](../../../doc/adr/0012-phase-5-network-power-features.md), [ADR 0014](../../../doc/adr/0014-phase-6-7-foundation-slices.md), [ADR 0021](../../../doc/adr/0021-live-raw-communication-diagnostics.md), [ADR 0024](../../../doc/adr/0024-transient-credentials-and-settings-migration.md), [ADR 0026](../../../doc/adr/0026-session-workspace-and-windowing.md), and [ADR 0027](../../../doc/adr/0027-shell-timeout-prompt-protocol.md).

## Behavior contract

### 2. Show which task needs me

- **Notify me** is a one-shot switch on the live session, available from the Terminal menu and from the session's toolbar in either the docked or detached view.
  Both controls show the same state and operate on the session they display.
- Make **OSC notification**, **Output after silence**, and **Either** selectable triggers.
  Either trigger can consume the arming and simultaneous triggers produce one alert.
  An eligible event raises the prominent alert when the target terminal is in the background.
  Activity in the foreground updates the quiet interval and leaves the watch armed.
- Treat a complete supported OSC 99 notification as explicit attention, including during continuous output.
  Treat existing OSC 133 command markers as optional navigation evidence when the app already has a matching retained command range.
  A private OSC 8247 task message is warranted when a producer and a matching task ID exist for structured states such as `needs-input`.
  The documented OSC 99 subset and quiet-output trigger satisfy the first delivery.
- For activity, observe incoming terminal output using the selected policy.
  Offer **Any terminal output**, **Changed terminal content**, and **New lines**.
  **New lines** counts logical output lines emitted on the main screen, including blank lines, with soft wraps and alternate-screen redraws excluded.
  The same policy measures silence and recognizes resumed activity.
  The interval starts at the last matching activity on that connection attempt, including activity before arming.
  A connection already quiet for the full interval can alert on its next matching output.
  Cursor blinking, Swing repaint, and SSH keepalive leave the quiet interval alone.
  A quiet interval alone raises zero alerts.
- Flash Audatty's taskbar button without moving keyboard focus, and give the exact fired session a prominent icon in Connections.
  Show an accurate reason such as **Output resumed after 47 seconds**.
  Selecting the marked session goes through existing docked or detached session navigation.
- A fired icon becomes less prominent when that session comes to the foreground.
  A fresh acknowledgement interval starts then.
  A loss of focus resets the timer and keeps the acknowledged icon visible.
  Returning starts the full interval again.
  Keyboard input accepted by that session clears the icon immediately and follows the normal input path.
  Expiration clears the icon after one uninterrupted foreground interval.
  Rearming clears either alert icon and cancels the previous acknowledgement timer immediately.
- Proposed defaults are **Either**, **Changed terminal content**, 30 seconds of silence, 15 seconds of uninterrupted acknowledgement, flash and icon on, and sound off until selected.
  Save defaults in Application Settings and provide a temporary per-session override for triggers, activity policy, intervals, and alert effects.
  Use positive whole seconds for both intervals and load their defaults when older settings lack those fields.
  A replacement SSH attempt starts with a fresh quiet baseline and a cleared watch and alert.
- Try the first 3–4 seconds of `Chris Huelsbeck - Royalty-Free Music Vol. 2 - 03 Tunnel X1.ogg`.
  Choose a clean ending and bundle the excerpt as its own selectable cue.

### 9. Approve sudo in a desktop dialog tied to one SSH connection

- Offer desktop sudo as an explicit per-connection setup with a reviewed shell integration and a small, unprivileged companion.
  The existing terminal askpass flow remains available for hosts, shells, or PAM conversations that require it.
- Use a dedicated no-PTY channel on the same verified SSH transport as the active shell.
  The companion creates an expiring request tied to the original terminal and waits for its response.
  The private OSC channel can express advisory attention if needed later.
  For this delivery, a request on the companion channel drives the desktop prompt directly.
- Display the locally verified SSH endpoint, SSH login account, and exact originating session.
  Treat the remote command or prompt as an advisory hint.
  Require a fresh explicit approval for each request, using either one-time entry or a deliberately selected vault value.
  Return that value once to the waiting companion through its request channel.
  Credential values stay out of terminal I/O, the clipboard, settings, diagnostics, and MCP.
- Proposed limits are one pending request per attempt and a 60-second timeout.
  On cancel, disconnect, replacement, or expiration, invalidate the request and release the waiting helper.
  An interrupted delivery is reported as uncertain and requires a new sudo invocation.
  An ordinary process running as the remote account can ask for attention, so approval depends on the operator expecting that specific request.

### Tunnel overview and management

- Add **Tools → Diagnostics → Tunnel Overview…** as a global, modeless table for Audatty-managed user forwarding.
  Include live forwards started by shell sessions and independently started Named Tunnels.
  A shared listener has one row owned by the transport that opened it.
  Bastion legs are part of the SSH route for a row.
- Each row shows **Name**, **Mode**, **Source**, **Target**, **Connected clients**, **Source → target**, **Target → source**, and **Enabled**.
  Source is the actual listening endpoint and indicates which machine hosts it.
  Target is the fixed destination for local and remote forwards and **Per SOCKS request** for dynamic forwards.
  Use settled connected client counts and cumulative forwarding payload bytes, excluding SSH and SOCKS framing.
  Byte totals remain with the row across an off/on cycle within the same owning connection.
- **Disable** is an ephemeral change to the live rule.
  Proposed behavior is to confirm when active clients would be disconnected, stop the listener, and close its owned forwarding channels.
  The shell, SSH connection, and sibling forwards stay usable.
  Keep the disabled row available for **Enable** while its owner lives.
  Enable starts the same endpoints on the original verified connection and reports bind conflicts without adopting another owner's listener.
  A closed or replaced owner drops its rows and a new shell connection applies its saved rules afresh.
  The runtime control performs zero configuration writes.
- **Go to session** activates the exact live owning desktop session, including a detached session.
  An independently owned named tunnel has an unavailable **Go to session** action with the explanation **Independent named tunnel**.
  A previously displayed row cannot route to a different session with the same profile name.

## Implementation boundaries and order

- Planning baseline is `2539958` on `feature/aty-25-dependency-refactoring`, with session tree changes already in progress in the same checkout.
  The refactor advanced to `a5b78ec` during planning and moved the Connections renderer and session presentation into separate GUI packages.
  Follow the refactor in **Review Task 1 dependency refactor**.
  Re-resolve source paths by class name at execution and coordinate shared desktop edits with that chat before touching its active files.
  Integrate through the landed owners and preserve the renderer's dependency on display data supplied by composition.
- Complete N1 before N2, S1 before S2, and T1 before T2 before T3.
  The three tracks have independent transport or model work.
  Serialize edits to `MainWindowFactory` and `MainMenuFactory` when integrating their desktop actions.
- Refactor ownership with characterization tests before changing behavior.
  Preserve terminal, SSH, settings, Swing, and MCP module boundaries.
  Keep SSH I/O, audio work, and payload accounting off the Swing event thread.
- Use the current AudEnv `recommend test --project .` and `recommend build --project .` routes at execution time.
  Each Gradle selector below is a set of wrapper arguments to pass through the verified compact runner with full output retained in the private log directory.
  A focused selector passes when the named cases execute successfully and its acceptance fixture reports zero skips.
  Match significant failures in the UI and application log using safe reason codes and actionable recovery text.
- Land each task as one logical commit with the active ticket prefix.
  Record the revision, focused selector, actual cases, and log path at each checkpoint.
  If a prerequisite probe fails, keep the dependent task open and continue independent work.

## Review focus

| Situation | Required evidence |
|---|---|
| Alert fires in one tab while another has focus, then the operator re-arms before an old timer expires | N1 rejects stale callbacks and N2 proves the prominent icon, foreground acknowledgement, keyboard delivery, and preserved focus. |
| OSC is split across output batches or a program repeatedly redraws the same line | N1 proves a complete explicit event fires once and selected activity rules handle OSC, redraws, new lines, and continuous output consistently. |
| Two sessions share the same SSH host and login, and one reconnects during a sudo prompt | S1 and S2 prove the other request stays isolated and the stale request obtains no value. |
| Two forwards on one transport reach the same target, or one forward is shared by multiple sessions | T1 separates bytes by listener and T2 proves one retained owner, one row, and isolated disable. |
| A client is attached during disable, or an old table row is activated after its owner closes | T2 proves targeted teardown and T3 proves stale selection never navigates or toggles a replacement. |

## N1. Produce and qualify the session watch events

**Files**

- Modify `terminal/core/src/main/java/cz/auderis/audatty/terminal/core/TerminalParser.java`, `TerminalSemanticEvent.java`, `TerminalSemanticEventType.java`, and `TerminalScreen.java` in that package.
- Modify `terminal/swing/src/main/java/cz/auderis/audatty/terminal/swing/TerminalPanel.java` at the incoming parse boundary and `app/src/main/java/cz/auderis/audatty/app/session/TerminalSessionCoordinator.java` at output delivery, local-keyboard admission, and attempt disposal.
- Create `app/src/main/java/cz/auderis/audatty/app/session/SessionAttentionWatch.java` and `settings/src/main/java/cz/auderis/audatty/settings/SessionAttentionSettings.java`.
- Test in `TerminalParserTest`, new `SessionAttentionWatchTest` in the session test package, and `TerminalSessionCoordinatorTest`.

**Interface** — `SessionAttentionWatch` consumes the current attempt identity, monotonic timestamps, explicit notification or remote activity observations, foreground transitions, and accepted terminal keyboard events.
It exposes armed state, marker state, and at most one alert effect per arming.
The presentation reads typed reason and elapsed quiet time.

- [ ] Add failing parser cases for one complete OSC 99 notification, fragmented input, oversized and malformed packets, query and activation subtypes, and ordinary OSC 133 markers.
  Add deterministic watch cases at 29.999 and 30 seconds, at 14.999 and 15 seconds, with both triggers together, with a foreground event, and with re-arming before an old timer completes.
- [ ] Run `:terminal:core:test --tests '*TerminalParserTest'` and `:app:test --tests '*SessionAttentionWatchTest' --tests '*TerminalSessionCoordinatorTest'` and capture the failing feature assertions.
- [ ] Parse a bounded one-way subset of [OSC 99](https://sw.kovidgoyal.net/kitty/desktop-notifications/) for completed single-frame title requests.
  Accept `p=title` or its default, with `d=1` or the standard completion default.
  Apply the existing OSC framing and string budget.
  Publish a typed event without retaining remote notification text or sending a terminal reply.
  Derive activity during remote parsing from bytes accepted, actual content mutations, and new output lines as appropriate for the selected policy.
  Distinguish appended output from resize, redraw, cursor-only motion, and alternate-screen setup without copying the screen or scrollback per batch.
- [ ] Bind the watch to `TerminalSessionCoordinator` and the existing connection attempt and ordered terminal input path.
  Reject late callbacks by attempt and arming identity.
  Keep the effect delivery separate from the state transitions and test **New lines** at the parser boundary with append, soft wrap, redraw, and alternate-screen input.
- [ ] Rerun the focused tests and commit the watch contract.

## N2. Wire the controls, Connections marker, and audio

**Files**

- Modify `app/src/main/java/cz/auderis/audatty/app/MainWindowFactory.java`, `app/src/main/java/cz/auderis/audatty/app/gui/connection/ConnectionTreeCellRenderer.java`, and `app/src/main/java/cz/auderis/audatty/app/gui/session/SessionTreePresentation.java` or their landed owners.
- Modify `app/src/main/java/cz/auderis/audatty/app/gui/shell/MainMenuFactory.java` and `SessionTerminalView.java`, and `app/src/main/java/cz/auderis/audatty/app/gui/session/SessionWorkspace.java`.
- Use the `SystemPreferences` and `ApplicationSystemPreferencesEdit` paths for persisted defaults and reuse `WindowsTaskbarAttention` and the resource/playback boundary in `TimeoutWarningSound`.
- Add `app/src/main/resources/cz/auderis/audatty/app/media/session-attention.wav` when the source produces an acceptable cut.
- Add `app/src/acceptanceTest/java/cz/auderis/audatty/app/SessionAttentionAcceptanceTest.java` and update `doc/configuration/options.md` and `README.md`.

**Interface** — The Terminal menu and each terminal toolbar bind to the same session watch and its selected state.
The renderer reads both the session's base icon and its attention marker.

- [ ] Add failing acceptance cases that arm from either surface, switch to another session while typing, fire without stealing focus, activate the correct detached terminal, leave halfway through the acknowledged interval, and return for a fresh 15 seconds.
  Assert that accepted keyboard input is delivered and clears the marker, and that rearming restores the base icon immediately.
  Add backward-compatible settings deserialization and save round-trip cases.
- [ ] Run `:app:swingAcceptanceTest --tests '*SessionAttentionAcceptanceTest'` and `:settings:test`.
- [ ] Wire menu, toolbar, preferences, accessible marker text, and deliberate navigation through `SessionWorkspace` and the application focus path.
  Expose the session override as **Notification Settings…** next to the menu toggle so ordinary arming stays a single action.
  Synchronize docked and detached state from the same session owner.
  Reuse native taskbar flashing through one owner for concurrent reasons so a session notification cannot cancel an unrelated pending MCP approval signal.
- [ ] At execution, read the confirmed Ogg archive member into scratch space, audition 3–4 second cuts, and choose a clean ending.
  Use a verified decoder and a Java Sound-compatible PCM WAV resource.
  Reuse off-EDT playback and keep the cue distinct from the existing timeout sound.
  If the source or playback fails, record the precise reason and finish the flash and icon checks independently.
- [ ] Rerun the focused tests and `:app:installDist :app:windowsAppImageSmoke`.
  Verify that the installed app resolves and audibly plays the distinct cue when enabled and reports a safe recovery reason if playback fails.
  Commit preferences, presentation, media, and configuration docs together.

## S1. Qualify the connection-bound sudo companion

**Files**

- Modify `ssh/src/main/java/cz/auderis/audatty/ssh/SshShellSession.java` and `ApacheMinaSshShellSessionConnector.java` in that directory.
  Create `SshSudoCompanion.java` there for the typed protocol and bounded channel lifetime.
- Create `ssh/src/main/resources/cz/auderis/audatty/ssh/sudo-companion.py` as the single companion asset used by the fixture and the reviewed desktop setup.
- Add `ssh/src/integrationTest/java/cz/auderis/audatty/ssh/SshSudoCompanionIT.java` and a focused task in `ssh/build.gradle` using the existing disposable test conventions.

**Interface** — `SshShellSession.openSudoCompanion(SshSudoCompanion.Activation activation)` opens a typed purpose-scoped handle on that shell's authenticated transport.
The activation carries a validated setup identity and rendezvous locator for the reviewed companion.
`SshSudoCompanion` exposes pending requests with opaque IDs and an expiring one-use approve or cancel operation that accepts only its own pending ID.
A shell fixture or a host that lacks the feature reports a typed unavailable outcome.

- [ ] Add failing disposable OpenSSH/PAM cases with a synthetic account and sudo permitted only for the fixture executable.
  Exercise two simultaneous SSH sessions with the same peer and username, mismatched request IDs, duplicate approval, decline, expiration, closed connection, and server policy forbidding the second SSH channel.
  Assert typed outcomes and verify the synthetic value is absent from captured PTY traffic and SSH-layer logs.
- [ ] Add and run `:ssh:sudoCompanionIntegrationTest` with a required-case count matching its fixture matrix.
  Record the failing cases before adding the companion.
- [ ] Add a fixed-purpose broker over a no-PTY exec channel on the current SSH transport, using the `tmuxTimeout` channel lifecycle as the existing reference.
  Prove the reviewed, user-owned helper and shell activation on a disposable Linux account with Python 3 before expanding shell or host coverage.
  Use a per-attempt owner-only Unix-socket rendezvous on the remote host between the broker and the waiting askpass program.
  Deliver the locator via the reviewed session-only setup and keep the credential response on the dedicated channel and the helper's private sudo pipe.
  Use typed bounded messages, keep one pending request per attempt for up to 60 seconds, clear secret buffers, and release helper state on timeout, failure, or shutdown.
  Keep the broker's invocation purpose fixed and the normal terminal path available if setup fails.
- [ ] Qualify isolation and deterministic cleanup, including when old helper output arrives after a new connection is established.
  If the target PAM policy or SSH server restrictions disallow this channel or a private one-response helper, record the unsupported condition and keep desktop activation unavailable for that target.
  Rerun the focused suite and commit the qualified transport and helper.

## S2. Add the desktop sudo approval

**Files**

- Add `app/src/main/java/cz/auderis/audatty/app/gui/dialog/SudoApprovalDialog.java` and `app/src/main/java/cz/auderis/audatty/app/session/SessionSudoApproval.java`.
- Modify `SessionConnectionAttempt.java` and `TerminalSessionCoordinator.java` in the session package and the reviewed snippet and window wiring in `ServerSnippets.java` and `MainWindowFactory.java`.
- Use `SensitiveTextDialog`, `SensitiveTextVault`, and `VaultAccessDialog` for transient entry and deliberate vault selection.
- Add `app/src/acceptanceTest/java/cz/auderis/audatty/app/SudoApprovalAcceptanceTest.java` and update [configuration options](../../../doc/configuration/options.md) and the [sudo companion decision](../../../doc/adr/0024-transient-credentials-and-settings-migration.md).

**Interface** — `SessionSudoApproval` binds one companion request to the exact live attempt and its verified binding.
It exposes a deliberate approval action and invalidates it when the attempt or request expires.

- [ ] Add failing Swing cases for two identical profile names, an unrelated foreground session, reconnect during vault unlock, cancellation, and expiration during review.
  Prove that only the reviewed request receives a synthetic value and that typing is undisturbed in the unrelated session.
  Assert that the synthetic value never reaches the terminal screen, live communication buffer, or application log.
- [ ] Run `:app:swingAcceptanceTest --tests '*SudoApprovalAcceptanceTest'` with a live desktop.
- [ ] Present a local pending request with originating session, host, and account, using the existing attention surface for a background request.
  Reuse the session alert presentation when N2 is available and use the existing local attention path otherwise.
  Open the approval on operator selection, then recheck the attempt and request immediately before handing the response to the helper.
  Use one-time entry or deliberate scoped vault selection, clear transient values, and report unavailable or uncertain delivery through safe UI and log messages.
- [ ] Rerun `:app:swingAcceptanceTest --tests '*SudoApprovalAcceptanceTest'` and `:ssh:sudoCompanionIntegrationTest`.
  Commit desktop integration and user instructions together.

## T1. Measure clients and payload at a forwarding listener

**Files**

- Modify `ssh/src/main/java/cz/auderis/audatty/ssh/SshForwardingRegistry.java` and `SshClientFactory.java` in that directory.
  Add `SshForwardingMetrics.java` at the MINA adapter boundary.
- Add `ssh/src/integrationTest/java/cz/auderis/audatty/ssh/SshForwardingMetricsIT.java` and the focused task in `ssh/build.gradle`.

**Interface** — A forwarding listener ID identifies one successful binding and its owning verified transport.
`SshForwardingMetrics.Snapshot` exposes `connectedClients`, `sourceToTargetBytes`, and `targetToSourceBytes` from that listener alone.

- [ ] Add a disposable forwarding fixture that sends different known byte counts in each direction for **LOCAL**, **REMOTE**, and **DYNAMIC**, including two simultaneous listeners targeting the same endpoint and two clients on one listener.
  Assert exact totals after payload drains, gauge changes on open and close, and zero gauge increase after a failed open.
  Verify SOCKS negotiation, shell traffic, and sibling or bastion channels do not enter the totals.
  Prove the adapter can identify and close the accepted channels of one listener while a sibling client still exchanges traffic.
- [ ] Add and run `:ssh:forwardingMetricsIntegrationTest` with a required-case count covering all three modes.
- [ ] Qualify attribution with the pinned MINA 2.20.1 APIs.
  Use `TcpipClientChannel` and `TcpipServerChannel` endpoint metadata and channel lifecycle to bind the accepted channel to a unique listener on that transport.
  Use the actual bound source address and port for local and dynamic listeners and the peer's forwarded-listener tuple for remote listeners.
  Confirm endpoint timing and alias behavior in the fixture before relying on it.
  Instrument the inbound connection-service data delivery and outbound channel stream writer, or an equivalent per-forwarding-channel hook proven by the fixture.
  Map traffic from the accepting socket toward the destination to **Source → target**.
  This is outbound SSH payload for local and dynamic forwarding and inbound SSH payload for remote forwarding.
  Count payload lengths on the I/O path and carry only numbers into snapshots.
  Define the measurement boundary as bytes accepted by the SSH forwarding bridge, with cumulative payload totals independent of TCP acknowledgements.
- [ ] Run the fixture with concurrent same-target forwards and wrong-owner traffic.
  If pinned MINA cannot unambiguously attribute a mode or close only its channels, record the specific missing hook and keep T2/T3 unqualified until an adapter passes the same cases.
  Commit the verified adapter and fixture together.

## T2. Give each runtime forwarding rule an independent lifecycle

**Files**

- Modify `SshForwardingRegistry.java`, `ApacheMinaSshShellSessionConnector.java`, and `ApacheMinaSshConnectionSetup.java` in `ssh/src/main/java/cz/auderis/audatty/ssh/`.
- Modify `app/src/main/java/cz/auderis/audatty/app/NamedForwarding.java` and bridge the published shell attempt to the runtime session ID through `TerminalSessionCoordinator.java`.
- Add `ssh/src/test/java/cz/auderis/audatty/ssh/SshForwardingRegistryTest.java` and extend `SshForwardingMetricsIT` for per-listener teardown.

**Interface** — `SshForwardingRegistry.snapshot()` returns immutable rows keyed by an opaque forwarding ID, with owner kind, endpoints, rule name, state, generation, reason, and metrics.
`setEnabled(id, expectedGeneration, enabled)` returns an asynchronous typed result.
The app resolves a shell row through its exact published session attempt.

- [ ] Characterize the four startup failure policies, shared listener ownership, named tunnel stop/shutdown, and shell teardown before changing the runtime model.
  Add failing cases for disable/re-enable with active clients, closing an owner during enable, duplicate requests, a conflicting bind during enable, changed settings while disabled, and a borrowed listener disappearing.
- [ ] Run `:ssh:test --tests '*SshForwardingRegistryTest'`, `:ssh:forwardingMetricsIntegrationTest`, and `:app:test --tests '*NamedForwardingDialogTest'`.
- [ ] Refactor both forwarding entry points to register one runtime control for each owned forwarding rule.
  Separate listener and forwarded-channel lifetime from transport lifetime, including in `NamedForwarding`.
  A disabled live named tunnel keeps its owning verified SSH transport until explicit Stop or connection shutdown.
  Drive its browser action and the overview from the same availability state, and include the retained transport in the existing exit cleanup.
  On disable, unbind the listener and close only its attributed channels, then publish **Disabled** when the gauge is zero.
  On enable, reacquire the listener through the original transport and keep totals with the row across renewed listener generations.
  Serialize changes per row and recheck generation and live owner before each published transition.
- [ ] Exercise sibling traffic and the same live shell through a disable/re-enable cycle, assert unchanged configuration bytes, and verify no listener survives closing its owner.
  Rerun focused commands and commit the lifecycle boundary.

## T3. Present the global Tunnel Overview and row actions

**Files**

- Add `app/src/main/java/cz/auderis/audatty/app/gui/diagnostics/TunnelOverviewDialog.java` and `TunnelOverviewTableModel.java` in the same package.
- Modify `MainWindowFactory.java` and `app/src/main/java/cz/auderis/audatty/app/gui/shell/MainMenuFactory.java` and use the existing exact-session activation path in `SessionWorkspace`.
- Add `app/src/acceptanceTest/java/cz/auderis/audatty/app/TunnelOverviewAcceptanceTest.java` and update `README.md`, `doc/configuration/options.md`, and the forwarding component documentation.

**Interface** — The table consumes immutable runtime rows and the typed toggle result.
Row actions carry the forwarding ID and generation through sorting, refresh, and confirmation.

- [ ] Add failing Swing cases for Tools menu discovery with no selected connection, concurrent LOCAL/REMOTE/DYNAMIC rows, sorted-table selection, pending and failed transitions, exact detached session navigation, unavailable navigation for independent named tunnels, and a stale row after its owner reconnects.
  Verify that declining to disable a tunnel with clients preserves the listener, a newly arrived client requires confirmation before disconnection, and accepting changes the selected row only.
- [ ] Run `:app:swingAcceptanceTest --tests '*TunnelOverviewAcceptanceTest'`.
- [ ] Add **Tunnel Overview…** under **Tools → Diagnostics**.
  Display the specified columns with readable endpoints and binary byte units, and update only while the dialog is open at a bounded cadence.
  Provide **Enable/Disable** and **Go to session** as row actions and keyboard-accessible controls for the selected row.
  Confirm client disconnection when applicable, preserve the selection by row ID through refreshes, and show typed failure reason and recovery in the row and log.
  Recheck for newly attached clients at disable admission and request confirmation if the operator has yet to approve disconnection for that row.
- [ ] Rerun `:app:swingAcceptanceTest --tests '*TunnelOverviewAcceptanceTest' --tests '*ForwardingRulesAcceptanceTest'` and commit the global view.

## Integrated acceptance and rollback

- [ ] Run the current AudEnv commands for `test`, `:support:test-utils:architectureTest`, `:app:swingAcceptanceTest -Paudatty.sustained.strict=true`, `:ssh:integrationTest`, `:ssh:sudoCompanionIntegrationTest`, `:ssh:forwardingMetricsIntegrationTest`, and the Windows image smoke check with a live desktop and disposable SSH environment.
- [ ] On Windows, run a two-session scenario with one background alert, a simultaneous sudo request in each session, and multiple active tunnels.
  Verify the marked session, foreground acknowledgement, re-arm, distinct cue, no focus steal, credential routing, directional counts, ephemeral toggle, and exact navigation.
  Retain synthetic-fixture logs and packaged audio/playback evidence.
- [ ] Revert consumer commits before their producer commits if a track needs rollback.
  For sudo, the reviewed setup undo and connection shutdown must release the companion.
  For forwarding, test teardown and existing Named Tunnels operation after rollback.
  For alerts, verify old settings files and the existing shell-timeout and MCP approval alerts throughout.
