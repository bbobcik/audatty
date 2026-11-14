# Audatty GUI Workspace Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Give Audatty operators a trustworthy keyboard target, unmistakable production cues, a compact terminal-first workspace, and a way to watch, move, and place several live sessions.

**Architecture:** App-owned workspace state links a live session to its editable Swing view and keeps tree browsing, committed selection, and keyboard focus independent.
Inert miniatures reuse the Swing terminal renderer.
Layout persistence stores window geometry and profile-qualified roles through typed records.

**Tech Stack:** Java 25, Swing, FlatLaf, MigLayout, existing Corusco bindings where useful, Gradle, JUnit Jupiter, AssertJ.

**Spec:** [Workspace behavior in this document](#workspace-behavior), informed by the workspace audit and Audit Audatty GUI usability of `main` at `f7b0264`.
See [quick session preview](../../../doc/wishlist.md#app-wl-006-quick-session-preview), [execution context](../../../doc/roadmap.md#a08-persistent-execution-context-and-production-guardrails), [workspace recovery](../../../doc/roadmap.md#a11-workspace-recovery-after-interruption), and [Presentation Mode](../../../doc/adr/0009-presentation-mode.md).

## Global Constraints

- Use Java 25 and the checked-in Gradle wrapper.
- Follow `AGENTS.md` and `.github/skills/audatty-swing-gui/SKILL.md`.
- Refactor to the principle first, then change behavior.
- Keep `terminal:core` free of Swing, SSH, MCP, settings, and platform runtime details.
- Keep `terminal:swing` free of SSH transport details and keep app session policy in `:app`.
- Preserve host-key verification, authentication policy, paste inspection, sensitive-input handling, and MCP authorization and targeting.
- Use the EDT for Swing state and terminal rendering, with blocking I/O on existing workers.
- Persist logical placement keys and operator metadata only.
- Keep passwords, passphrases, private key contents, tokens, raw terminal transcripts, and raw probe output out of settings and logs.
- Use the same safe failure reason and recovery text in UI and the corresponding log.
- Use JUnit Jupiter and AssertJ, parameterized for multiple meaningful cases.
- Use one local commit per task with the current `ATY-…` ticket prefix.

## Review Focus

1. Task 2 pins the focus owner and exact keystroke destination while a delayed connection completes, the operator browses the tree, or a menu opens.
2. Tasks 1 and 3 pin the session label and production cue at 920 × 560 with identical shell titles, long routes, and conflicting user colors.
3. Task 5 pins cancellation, stale candidates, and zero typing or resize commands from previews when a session closes or reconnects.
4. Task 8 pins same-instance handoff and the final PTY size while a running TUI emits output during a move.
5. Tasks 7 and 9 pin usable placement and reviewed recovery after a display disappears, a layout version is unsupported, or a profile changes.

---

## Workspace behavior

| Requirement | Proposed behavior |
|---|---|
| Input ownership | A compact line shows instance identity, readiness, and actual keyboard ownership, with deliberate activation from the tree and the terminal kept visible during profile browsing. |
| Environment | The operator’s production classification drives a persistent `PROD` label and perimeter accent across the terminal, miniatures, presentation mirror, and detached windows. |
| Overview | `View > Session Overview` opens live miniatures and an accessible list with explicit activation and cancel-to-return. |
| Density | Independent View toggles and reversible Compact Mode reclaim space while keeping identity, readiness, production, and shutdown recovery visible. |
| Live detach | Move and Return transfer the existing editable terminal between windows, with window close returning it and `Close Session…` ending the connection. |
| Placement | Restore window bounds and chrome automatically, with reviewed reopening for named layouts that retain main and detached session roles. |
| Failure attribution | A background failure identifies the affected instance and offers an explicit way to show it while the operator keeps keyboard focus. |

The first split-off workflow uses a second window.
The workspace contract can support a later in-window split.

## Delivery order and verification

| Gate | Tasks | Evidence required before dependent work ships |
|---|---|---|
| **P0 — Action safety** | [Action safety plan](2026-11-14-audatty-gui-action-safety.md), S1–S6 | Correct live session retirement, preserved drafts and settings, exact SFTP paths, and visible profile actions. |
| **P0 — Identity and input** | Workspace 1 → 2 → 3 → 4, after S1 and S3–S4 | Stable labels, an input cue driven by focus, and legible production status with long route details. |
| **P1 — Navigation and terminal space** | [Navigation plan](2026-11-14-audatty-gui-navigation.md), N1–N7, and workspace 5–6 | Shared reviewed row and menu actions, inert cancellable previews, and more terminal cells with a keyboard route back. |
| **P1 — Placement and live windows** | Workspace 7 after 5–6, then 8 → 9 | Display fallback works, a running TUI survives moving views, and named layouts reopen repeated profile roles through review. |
| **P2 — Diagnostic reading** | Navigation N8 | Sustained output preserves the operator’s reading position and selection within the current retention limit. |

The safety plan can ship independently after S1–S6 pass.
Start S2 in parallel with the initial lifecycle work.
Use this shared-file landing order: S1 → S3–S4 → S5–S6 → workspace 1–4 → N1–N3 → workspace 5–6 → N4–N7 → workspace 7–9 → N8.
Develop independent components in parallel and serialize integration of shared menus and window composition.
Run graphical acceptance on one desktop at a time.
The Windows audit baseline was 357 visible terminal pixels out of 906 client pixels at the 920 × 560 minimum, with 264 pixels recovered by hiding the editing toolbar and restoring the divider to 280.
This is a comparison point for the same fixture, font, and window size.
The complementary Windows probe at 125% scaling reproduced U01, U02, U03, U04, U09, and U16.
Its evidence and source-only findings are recorded in the linked chat.
Production-source and installed-launcher checks use the current checkout at implementation time.

### Audit coverage

| Findings | Owning tasks |
|---|---|
| F1–F3 | Workspace 1–3 |
| F4–F7 | Workspace 5–9 |
| F8–F9 | Workspace 2, 4, and 5, with saved and live row activation in N1 |
| U01 · Session and profile removal | S1 |
| U02, U16 · Profile drafts and clipped editor | S3–S4 |
| U03, U09 · Replay and bookmark cancellation | S5–S6, with Task 9 reusing replacement review |
| U04 · SFTP path and file selection | S2 |
| U05 · Terminal pointer and links | N4 |
| U06–U08, U11 · Row actions, temporary profiles, menus, and availability | N1–N3 |
| U10, U12 · Search and command history | N5 |
| U13 · Live Communication | N8 |
| U14, U15 · Inventory recovery and dialog keyboard access | N6–N7, with S2 covering SFTP |

Run `audenv assist list`, full project context, and the project’s `recommend test` route before implementation checks.
The commands below specify Gradle wrapper arguments.
Use the current project-compact route when available and retain logs.
Use `SwingTestSupport`, an isolated profile, and the connector override pattern in `FileInventoryAcceptanceTest.openWindow` for desktop checks.
Use fixture output, a controlled connection-completion latch, and a per-session connector check for keys and resize events.
Use 125% scaling for the reproduced editor and SFTP checks, the supported normal and compact sizes, and a real keyboard pass for tree and dialog actions.
Run all affected unit suites and `build :app:installDist :app:swingAcceptanceTest` at integration.
Use the installed launcher with `--smoke-test` and a fresh profile.
For detach, also run the project’s `:ssh:tuiAcceptanceTest` route and the desktop handoff check in Task 8.
Retain screenshots, per-session input and resize counts, exact test results, and log paths.
Use the repository’s existing staged settings writes and fresh-profile smoke procedure.

For each commit step, stage only the task files and substitute the current work ticket before committing.
Each task leaves a usable workspace on its own.
If a gate fails, retain the evidence and stop dependent integration at the last passing task.
Roll back dependent commits in reverse order and preserve user settings, profile bookmarks, and named-layout files.
If geometry or named restore fails qualification, keep the passing single-window flow available.
Keep new geometry fields optional and leave the legacy bookmark file in its original format.
Keep independently verified action-safety fixes when deferring a later menu or window release.

## Task 1 — Decouple displayed sessions from the tree and give each instance a stable name

**Files**

- Create `app/src/main/java/cz/auderis/audatty/app/SessionWorkspace.java` for committed session and workspace content selection.
- Modify `app/src/main/java/cz/auderis/audatty/app/MainWindowFactory.java` in `showSelectedNode`, `openSession`, `closeSession`, and `selectedSession`, and `app/src/main/java/cz/auderis/audatty/app/gui/shell/WorkspacePanel.java` for an empty view.
- Modify `app/src/main/java/cz/auderis/audatty/app/ActiveSessionNode.java` and `app/src/main/java/cz/auderis/audatty/app/SessionSearchDialog.java` for operator-facing names.
- Test in `app/src/test/java/cz/auderis/audatty/app/SessionWorkspaceTest.java` and update the fixture constructor in `app/src/test/java/cz/auderis/audatty/app/TerminalSessionCoordinatorTest.java`.

**Interfaces**

- `SessionWorkspace(WorkspacePanel workspace)`, `void showSession(ActiveSessionNode session)`, `void showConfiguration(JComponent content)`, `void clear()`, and `Optional<ActiveSessionNode> selectedSession()`.
- `void WorkspacePanel.clearContent()` empties the hosted view.
- `ActiveSessionNode(String id, long ordinal, String title, String presentationTitle, TerminalPanel terminalPanel, TerminalSessionCoordinator coordinator)`.
- `String ActiveSessionNode.displayLabel()` and `long ActiveSessionNode.ordinal()`.
- Consume S1’s retirement stage and keep its identified Closing and failure states visible.
- Preserve the existing runtime ID and MCP identity fields.

- [ ] **Refactor the workspace boundary.** Move committed selection and content mounting through `SessionWorkspace` with the existing gestures and selected-session publication.
- [ ] **Add regression tests.** In `shouldExposeOnlyTheSessionShownInTheWorkspace`, assert `assertThat(workspace.selectedSession()).contains(first)` after show and `assertThat(workspace.selectedSession()).isEmpty()` after showing configuration or clearing.
  In `shouldKeepDisplayLabelsStableWhenRemoteTitleChangesAndAnotherSessionCloses`, assert `assertThat(first.displayLabel()).isEqualTo("gateway #1")` and `assertThat(third.displayLabel()).isEqualTo("gateway #3")` after closing instance 2 and giving both survivors remote title `sh`.
- [ ] **Run the red check.** Run `:app:test --tests SessionWorkspaceTest` and expect the display-label contract to fail before the label is wired.
- [ ] **Assign the stable label.** Assign a monotonically increasing ordinal at registered session creation, including the first instance. Use the label first in the tree, cross-session Find, and close confirmation. Show the remote title as secondary text. Keep profile names, profile keys, and runtime IDs authoritative for connection, protocol, and policy code.
- [ ] **Clear stale actions when the displayed session retires.** Publish the selection change and show a surviving view or the application overview.
  Keep S1’s closing state visible until retirement completes.
- [ ] **Run the green checks.** Run `:app:test --tests SessionWorkspaceTest --tests TerminalSessionCoordinatorTest --tests AppMcpLifecycleAuthorityTest`. Expect zero failures and confirm stable labels in the tree, Find, and Close Session for two identical `gateway` fixtures.
  Run `:app:swingAcceptanceTest --tests SessionRemovalAcceptanceTest` to verify S1’s close and cancellation behavior through the new workspace state.
- [ ] **Commit** `$ticket Decouple workspace selection and label session instances`.

## Task 2 — Make activation deliberate and show the actual keyboard target

**Files**

- Create `app/src/main/java/cz/auderis/audatty/app/gui/shell/SessionTerminalView.java` for a compact header around the existing editable component.
- Modify `app/src/main/java/cz/auderis/audatty/app/ActiveSessionNode.java`, `app/src/main/java/cz/auderis/audatty/app/SessionWorkspace.java`, and `app/src/main/java/cz/auderis/audatty/app/MainWindowFactory.java` for view lifetime, focus observation, and activation.
- Modify `app/src/main/java/cz/auderis/audatty/app/TerminalSessionCoordinator.java`, `app/src/main/java/cz/auderis/audatty/app/SwingSessionLifecycleDelegate.java`, `app/src/main/java/cz/auderis/audatty/app/gui/shell/MainWindowKeyBindings.java`, and `app/src/main/java/cz/auderis/audatty/app/gui/shell/StatusBarPanel.java`.
- Record the activation rule in `doc/adr/0026-session-workspace-and-windowing.md`, using the next free ADR number if 0026 has been assigned.
- Test in `app/src/acceptanceTest/java/cz/auderis/audatty/app/SessionFocusAcceptanceTest.java`.

**Interfaces**

- Consumes `SessionWorkspace.showSession`, `SessionWorkspace.selectedSession`, and `ActiveSessionNode.displayLabel()` from Task 1.
- `SessionTerminalView(String label, JComponent terminal)`, `void setSessionLabel(String label)`, and `void setInputState(boolean keyboardOwner, boolean connected)`.
- `SessionTerminalView ActiveSessionNode.view()`.
- `void StatusBarPanel.setStatusText(String text)` keeps its existing signature and presents bounded status details.
- `boolean MainWindowFactory.activateSession(ActiveSessionNode session, boolean requestKeyboardFocus)` commits the target on the EDT and returns false for a retired session.
- `void MainWindowFactory.openSession(JFrame frame, ServerNode server, BooleanSupplier permitted, boolean activate)` allows the authorized lifecycle path to add a session without moving the operator’s view.
- `void MainWindowKeyBindings.bindWorkspaceCommand(JFrame frame, String actionId, int keyCode, Action action)` binds the exact Ctrl+Shift+letter combination.
- Consume S3’s `ConfigurationEditorPanel.canLeave()` when an explicit activation or window close would discard an editor.

- [ ] **Add desktop regression cases.** In `shouldKeepTreeFocusUntilLocalActivation`, exercise native Down and Enter with server key routing enabled.
  Assert `assertThat(focusOwner()).isSameAs(tree)` after Down, `assertThat(keyboardWritesTo("gateway #2")).isEmpty()` before activation, and `assertThat(keyboardWritesTo("gateway #2")).containsExactly("x")` after Enter then typing `x`.
  Assert that browsing a group keeps the terminal mounted and Enter opens the group’s editor.
  Assert that choosing Stay on a dirty editor keeps both the editor and its selection.
- [ ] **Add delayed connection and keyboard-scope cases.** In `shouldLeaveKeyboardWithItsCurrentOwnerDuringConnectionCompletion`, await a delayed connection while the tree owns focus and assert `assertThat(focusOwner()).isSameAs(tree)`.
  Parameterize `shouldExposeKeyboardOwnershipAcrossTerminalTreeAndMenu` for a focused terminal, tree, menu, and modeless dialog.
  Assert `assertThat(keyboardCue()).isEqualTo("Keyboard input")` only for a focused, ready terminal and `assertThat(keyboardCue()).isEqualTo("Keyboard input elsewhere")` for the other three.
  In `shouldReserveOnlyTheWorkspaceCommand`, assert `Ctrl+Shift+L` emits zero keyboard bytes and plain `Ctrl+C` emits byte 3 in server mode.
  Add a Czech AltGr check to desktop qualification.
- [ ] **Add the authorized-selection case.** In `shouldKeepLocalKeyboardWithTheOperatorDuringAuthorizedLifecycleActions`, exercise the existing delegate.
  Pin authorized MCP OPEN to the previous local view and assert MCP SELECT commits the exact current ID while `assertThat(focusOwner()).isNotSameAs(otherTerminal)`.
  Denied and stale requests leave view and focus unchanged.
- [ ] **Run the red checks.** Run `:app:swingAcceptanceTest --tests SessionFocusAcceptanceTest`.
  On the audit baseline, the existing Down and connection-completion paths fail the tree-focus checks.
- [ ] **Implement local activation.** Mount one `SessionTerminalView` per session.
  Use explicit activation for Enter, double-click, Find result activation, and local session open.
  While a terminal is displayed, selecting a profile or group only changes the tree selection and its applicable configuration actions.
  Enter or double-click on a group opens its configuration.
  Leave server-editor activation in place in this task.
  N1 replaces server Enter and double-click with reviewed Open and gives the editor an explicit Edit Profile path.
  A cleared tree selection leaves a still-mounted session available.
  Explicit inventory actions that reveal a profile continue to open the corresponding editor.
  Retain automatic profile navigation when already editing configuration.
- [ ] **Implement the input cue.** Remove the coordinator’s focus request when connecting finishes.
  Update the cue from actual AWT focus, focused window, menu selection, and readiness, and remove observers on disposal.
  When an unfocused terminal is ready, use `Keyboard input elsewhere`.
  Use the connection state when it is unavailable.
  Keep the stable name and state readable at the compact target width and expose complete values through the accessible name when a profile label truncates.
  Bound the footer’s route/status detail at this step so a long label cannot clip the terminal-adjacent cue.
  Base the cue on [the Java 25 focus events](https://docs.oracle.com/en/java/javase/25/docs/api/java.desktop/java/awt/Component.html#requestFocusInWindow()).
- [ ] **Wire the app-owned shortcut.** Use the existing Ctrl+Shift+letter handling to invoke `Ctrl+Shift+L` once even in server mode.
  Scope the exception to the registered workspace command and preserve existing remote input for the other chords.
- [ ] **Retain authorized targeting.** Have the delegate route OPEN as a background registration and SELECT through `activateSession(session, false)`.
  Park focus on a local control before a view swap that could transfer input, and keep the existing authorization and selection publication.
  Record the revised tree navigation and selection contract in the workspace ADR.
- [ ] **Run the green checks.** Run `:app:swingAcceptanceTest --tests SessionFocusAcceptanceTest --tests TerminalFindDialogAcceptanceTest --tests ConnectionInventoryAcceptanceTest` and `:app:test --tests AppMcpLifecycleAuthorityTest --tests TerminalSessionCoordinatorTest`.
  Expect zero failures or skips.
  Count keyboard bytes separately from terminal protocol focus reports.
- [ ] **Commit** `$ticket Make session activation and keyboard ownership explicit`.

## Task 3 — Make production visible beside the terminal

**Files**

- Create `app/src/main/java/cz/auderis/audatty/app/gui/shell/SessionAppearance.java` for the text and accent shared by session surfaces.
- Modify `app/src/main/java/cz/auderis/audatty/app/gui/shell/SessionTerminalView.java`, `app/src/main/java/cz/auderis/audatty/app/ActiveSessionNode.java`, `app/src/main/java/cz/auderis/audatty/app/ConnectionTreeCellRenderer.java`, and `app/src/main/java/cz/auderis/audatty/app/PresentationWindow.java`.
- Modify `app/src/main/java/cz/auderis/audatty/app/MainWindowFactory.java` in environment handling, committed Visual saves, and session-target text.
- Modify `doc/configuration/options.md` for the precedence and application of appearance.
- Test in `app/src/acceptanceTest/java/cz/auderis/audatty/app/SessionAppearanceAcceptanceTest.java` and extend `app/src/acceptanceTest/java/cz/auderis/audatty/app/TerminalVisualPreferencesAcceptanceTest.java`.

**Interfaces**

- `SessionAppearance(String environmentText, boolean production)`, with `PROD`, `TEST`, `DEV`, or `Unclassified` as the visible label and `Production` as the accessible expansion of `PROD`.
- `SessionAppearance ActiveSessionNode.appearance()` resolves from `coordinator.executionContext().environment()`.
- `void SessionTerminalView.setAppearance(SessionAppearance appearance)` updates the cue without changing the terminal preferences.
- `static void PresentationWindow.updateSourceAppearance(TerminalPanel source, SessionAppearance appearance)` refreshes the matching mirror’s cue and inherited visuals.
- `void MainWindowFactory.refreshOpenTerminalVisuals()` applies committed effective visual fields to existing panels.

- [ ] **Add the production tests.** Parameterize `shouldShowLiveProductionCueIndependentlyOfFocusAndProfileColors` for focused and unfocused terminals with a conflicting inherited border and a long route.
  At 920 × 560, assert `assertThat(visibleBadgeText()).isEqualTo("PROD")` and, for the unfocused case, `assertThat(keyboardCue()).isEqualTo("Keyboard input elsewhere")`.
  Reclassify to TEST and assert `assertThat(visibleBadgeText()).isEqualTo("TEST")` on the terminal and matching mirror.
  Assert the fixture ANSI glyph region and PTY size stay identical through the classification-only change.
- [ ] **Add the live visual-save check.** In `shouldApplyCommittedVisualEditsToOpenSessions`, save group and profile cases with border color `#CA3B30` and assert `assertThat(openTerminal.preferences().borderColor()).isEqualTo(Color.decode("#CA3B30"))`.
  A failed save retains the prior color and an unrelated profile retains its own effective preference.
- [ ] **Run the red checks.** Run `:app:swingAcceptanceTest --tests SessionAppearanceAcceptanceTest --tests TerminalVisualPreferencesAcceptanceTest`.
  Expect missing cues and stale running appearance on the audit baseline.
- [ ] **Implement the shared appearance.** Drive the perimeter and `PROD` text from the operator-owned classification.
  Reserve the same insets across classifications and retain the inherited border and tint inside the application perimeter.
  Give the badge a fixed allocation ahead of variable-length profile or destination text.
  Use plain-text environment labels in the tree and presentation mirror.
  Reclassifying a live session updates both its cue and existing paste policy through the coordinator.
  Document the interaction with the optional user tint, which still composites over terminal content.
  Apply the principle in [W3C’s guidance on redundant color cues](https://www.w3.org/WAI/WCAG22/Understanding/use-of-color).
- [ ] **Refresh committed visual settings.** Resolve effective preferences and apply changed font, theme, cursor, border, and tint fields from S3’s successful publication callback.
  For running terminals keep the opening-time parser, scrollback capacity, and paste policy.
  Use the stable label and current destination in paste, editor/replay, and sensitive-input target text.
- [ ] **Run the green checks.** Re-run the red-check commands and `:app:test --tests ExecutionContextTest --tests TerminalSessionCoordinatorTest`.
  Expect zero failures or skips and the existing stale-target guard to pass.
  Inspect the narrow long-route badge in grayscale.
- [ ] **Commit** `$ticket Put production cues on live session surfaces`.

## Task 4 — Attribute connection state and failures to the right session

**Files**

- Modify `app/src/main/java/cz/auderis/audatty/app/ConnectionTreeCellRenderer.java`, `app/src/main/java/cz/auderis/audatty/app/ActiveSessionNode.java`, and `app/src/main/java/cz/auderis/audatty/app/MainWindowFactory.java` at the status and session-diagnostic handlers.
- Test in `app/src/acceptanceTest/java/cz/auderis/audatty/app/SessionDiagnosticsAcceptanceTest.java`.

**Interfaces**

- Reuse `TerminalSessionStatus.connectionState()`, `ActiveSessionNode.displayLabel()`, and `ActiveSessionNode.appearance()`.
- `void MainWindowFactory.showSessionFailure(JFrame frame, ActiveSessionNode session, UserDiagnostic diagnostic)` presents the safe message for that instance and an explicit `Show affected session` action.

- [ ] **Add the failing scenario.** In `shouldAttributeBackgroundFailureWithoutMovingKeyboardFocus`, fail `gateway #2` while `gateway #1` owns input.
  Assert `assertThat(notificationText()).contains("gateway #2", safeRecoveryText)`, `assertThat(focusOwner()).isSameAs(firstTerminal)`, and `assertThat(logText()).contains(safeRecoveryText)`.
  In `shouldShowConnectionStateWithoutColor`, parameterize CONNECTING, CONNECTED, DISCONNECTING, DISCONNECTED, and FAILED and assert the accessible status text equals the matching state label.
- [ ] **Run the red check.** Run `:app:swingAcceptanceTest --tests SessionDiagnosticsAcceptanceTest`. Expect a missing instance label or focus disruption and conflated status icons.
- [ ] **Attribute failures without a focus transfer.** Use a session-tracked, initially nonactivating notification for a background failure.
  `Show affected session` rechecks the runtime ID before activation.
  Preserve the existing guarded path for diagnostics the operator opens deliberately.
  Give transitional and failed icons distinct shapes and retain their state text.
  Keep S1’s closing and failed-retirement states distinct from reconnectable session failures.
- [ ] **Run the green checks.** Run the graphical class above and `:app:test --tests UserDiagnosticMapperTest --tests TerminalSessionCoordinatorTest`.
  Expect zero failures or skips.
  Dismissing the notification or closing its target leaves the operator’s session undisturbed.
- [ ] **Commit** `$ticket Attribute failures and readiness to session instances`.

## Task 5 — Add the read-only session overview and switcher

**Files**

- Create `app/src/main/java/cz/auderis/audatty/app/gui/presentation/SessionOverviewWindow.java` for the overview, list mode, and refresh lifecycle.
- Modify `app/src/main/java/cz/auderis/audatty/app/MainWindowFactory.java`, `app/src/main/java/cz/auderis/audatty/app/gui/shell/MainMenuFactory.java`, and `app/src/test/java/cz/auderis/audatty/app/gui/shell/MainMenuFactoryTest.java` for the View action and shortcut.
- Modify `terminal/swing/src/main/java/cz/auderis/audatty/terminal/swing/TerminalMirrorPanel.java` and `terminal/swing/src/test/java/cz/auderis/audatty/terminal/swing/TerminalMirrorPanelTest.java` for optional cursor painting.
- Test in `app/src/acceptanceTest/java/cz/auderis/audatty/app/SessionOverviewAcceptanceTest.java`.

**Interfaces**

- `SessionOverviewWindow.Entry(String id, String label, SessionAppearance appearance, String state, TerminalPanel source, boolean committed)`.
- `SessionOverviewWindow(JFrame owner, Supplier<List<Entry>> entries, Predicate<String> activate, Runnable cancel)`.
- `void SessionOverviewWindow.open()` opens or raises the single overview instance.
- `void TerminalMirrorPanel.setCursorVisible(boolean visible)` defaults to the existing Presentation Mode behavior.
- The factory activates IDs through `activateSession`; the overview only requests activation.

- [ ] **Add preview and cancel tests.** In `shouldPreviewAndCancelWithoutWritingOrResizing`, parameterize 2, 8, and 32 sessions, including an alternate-screen dashboard.
  Assert `assertThat(keyboardWrites()).isEmpty()`, `assertThat(ptyResizes()).isEmpty()`, and `assertThat(committedId()).isEqualTo(originalId)` after candidate changes and Escape.
  Verify the alternate-screen fixture appears in its miniature.
- [ ] **Add explicit activation and stale-candidate tests.** In `shouldActivateTheExactOpenInstance`, assert `assertThat(committedId()).isEqualTo(chosenId)` after Enter.
  In `shouldLeaveClosedCandidateUncommitted`, close the highlighted source and assert `assertThat(committedId()).isEqualTo(originalId)` after Enter with no current candidate.
  In `shouldRefreshTheSameCandidateAcrossReconnect`, assert `assertThat(previewIds()).containsExactlyElementsOf(originalIds)` and that the highlighted ID stays stable across readiness changes.
- [ ] **Add accessibility and scale tests.** In `shouldReachEveryOpenSessionByKeyboard`, assert `assertThat(reachableIds()).containsExactlyElementsOf(openIds)` for 33 sessions and both view modes.
  Assert the accessible name includes the local instance label, environment, and state.
- [ ] **Run the red checks.** Run `:app:swingAcceptanceTest --tests SessionOverviewAcceptanceTest`. Expect the View action and overview behavior to be absent.
- [ ] **Implement the overview and switching.** Use one owned modeless window and order both views by stable ordinal.
  Enter or double-click resolves the candidate against the live session map before activating.
  Clear a vanished candidate without silently selecting a different instance.
  Escape restores the previous focus when the previous context still exists and remains current.
  Bind `Ctrl+Shift+O` through `bindWorkspaceCommand`.
  Show the last committed session and keyboard focus as distinct states while the overview owns the keyboard.
  Dispose the overview with the application and release old mirrors as their sessions retire.
- [ ] **Bound miniature rendering.** Use inert live mirrors with the cursor hidden.
  Run one coalesced 200 ms EDT refresh for visible previews, skip offscreen tile fitting and painting, and stop refresh when hidden, minimized, or disposed.
  Keep image state in memory for the lifetime of the view.
- [ ] **Run the green checks.** Run the graphical class above, `:terminal:swing:test --tests TerminalMirrorPanelTest`, and `:app:test --tests MainMenuFactoryTest`.
  Require zero skips and no refresh callbacks after hiding.
  Render the 2-, 8-, and 32-session cases and check one-key cancellation.
  Measure the desktop heartbeat with sustained fixture output and require p95 ≤100 ms on the reference Windows lane using the `SustainedOutputAcceptanceTest` sampling method.
- [ ] **Commit** `$ticket Add an inert session overview and switcher`.

## Task 6 — Reclaim terminal space with compact controls

**Files**

- Modify `app/src/main/java/cz/auderis/audatty/app/gui/shell/MainWindowShellPanel.java`, `app/src/main/java/cz/auderis/audatty/app/gui/shell/ConnectionManagerPanel.java`, `app/src/main/java/cz/auderis/audatty/app/gui/shell/ConnectionManagerToolbarPanel.java`, `app/src/main/java/cz/auderis/audatty/app/gui/shell/StatusBarPanel.java`, and `app/src/main/java/cz/auderis/audatty/app/gui/shell/MainMenuFactory.java`.
- Modify `app/src/main/java/cz/auderis/audatty/app/MainWindowFactory.java`, `settings/src/main/java/cz/auderis/audatty/settings/UiLayoutSettings.java`, and `doc/configuration/options.md`.
- Test in `app/src/acceptanceTest/java/cz/auderis/audatty/app/CompactWorkspaceAcceptanceTest.java`, `app/src/test/java/cz/auderis/audatty/app/gui/shell/MainWindowShellPanelTest.java`, `app/src/test/java/cz/auderis/audatty/app/gui/shell/MainMenuFactoryTest.java`, and `settings/src/test/java/cz/auderis/audatty/settings/UiLayoutSettingsTest.java`.

**Interfaces**

- `UiLayoutSettings.ChromeVisibility(boolean manager, boolean editingToolbar, boolean detailedStatus)`, defaulting to `(true, false, true)` for profiles without visibility settings.
- `UiLayoutSettings.chromeVisibility()` and `UiLayoutSettings.chromeBeforeCompact()`, with nullable `chromeBeforeCompact` identifying an active Compact Mode and holding the restore values.
- `UiLayoutSettings withChrome(ChromeVisibility current, ChromeVisibility beforeCompact)` retains the other layout fields.
- `void MainWindowShellPanel.setChromeVisibility(ChromeVisibility visibility)`, `ChromeVisibility chromeVisibility()`, and `int expandedDividerLocation()`.
- `void StatusBarPanel.setDetailsVisible(boolean visible)` hides optional details while preserving shutdown status and Retry.

- [ ] **Add density checks.** In `shouldReclaimTerminalAreaAndRestoreThePreviousChrome`, use real action names and a synthetic long route at 920 × 560.
  With the manager visible and its editing toolbar hidden, assert `assertThat(visibleTerminalWidth()).isGreaterThanOrEqualTo(600)` on the reference fixture.
  With Compact Mode on, assert `assertThat(visibleTerminalWidth()).isGreaterThanOrEqualTo(clientWidth() * 9 / 10)` and `assertThat(productionBadge()).isEqualTo("PROD")`.
  Record the matching rows and columns at a fixed font.
  At 640 × 420 in Compact Mode, assert the badge and keyboard cue are completely inside the visible client rectangle.
- [ ] **Add restore checks.** In `shouldPersistCompactModeAndTheLastExpandedDivider`, restart while compact, toggle it off, and assert `assertThat(expandedDividerLocation()).isEqualTo(280)` and `assertThat(chromeVisibility()).isEqualTo(beforeCompact)`.
  Check that enabling an individual toggle restores the other prior values and that shutdown Retry is available with details hidden.
- [ ] **Run the red checks.** Run `:app:swingAcceptanceTest --tests CompactWorkspaceAcceptanceTest` and `:settings:test --tests UiLayoutSettingsTest`. Expect the controls and round-trip tests to fail before the shell and record changes.
- [ ] **Tighten the shell layout.** Stop the existing toolbar from imposing a window-wide minimum.
  Retain every applicable editing action in Connections or the tree context menu, using S1’s explicit Close Session and Remove Profile verbs.
  Set normal and compact minimums to 920 × 560 and 640 × 420 logical units respectively.
- [ ] **Wire compact controls and persistence.** Add `Connection Manager`, `Connection Editing Toolbar`, `Detailed Status`, and `Compact Mode` as View checkboxes.
  `Ctrl+Shift+M` toggles Compact Mode and `Ctrl+Shift+L` reveals and focuses a hidden tree.
  An individual toggle exits Compact Mode and applies the edit to the prior visibility combination.
  Keep the presentation-only controls reachable through View when the sidebar is hidden and expose the mode actions for N7 to share.
  Preserve the last expanded divider and use the layout store from the existing settings write paths.
- [ ] **Run the green checks.** Run `:app:swingAcceptanceTest --tests CompactWorkspaceAcceptanceTest --tests SessionFocusAcceptanceTest`, `:app:test --tests MainWindowShellPanelTest --tests MainMenuFactoryTest`, and `:settings:test --tests UiLayoutSettingsTest`.
  Verify native rendering and keyboard recovery at 100% and 150% Windows scaling.
  Verify that Preferences and OpenSSH alias saves carry the chrome settings forward.
- [ ] **Commit** `$ticket Add persistent compact workspace controls`.

## Task 7 — Restore usable window geometry

**Files**

- Create `settings/src/main/java/cz/auderis/audatty/settings/WindowPlacement.java` for persisted logical geometry.
- Create `app/src/main/java/cz/auderis/audatty/app/gui/shell/WindowPlacementSupport.java` for display-aware restoration and normal bounds tracking.
- Modify `settings/src/main/java/cz/auderis/audatty/settings/UiLayoutSettings.java`, `app/src/main/java/cz/auderis/audatty/app/MainWindowFactory.java`, `app/src/main/java/cz/auderis/audatty/app/gui/presentation/SessionOverviewWindow.java`, and `doc/configuration/options.md`.
- Test in `app/src/test/java/cz/auderis/audatty/app/gui/shell/WindowPlacementSupportTest.java`, `settings/src/test/java/cz/auderis/audatty/settings/UiLayoutSettingsTest.java`, and `app/src/acceptanceTest/java/cz/auderis/audatty/app/WindowPlacementAcceptanceTest.java`.

**Interfaces**

- `WindowPlacement(String displayId, int x, int y, int width, int height, boolean maximized)` stores logical coordinates relative to the usable display origin.
- `WindowPlacementSupport.Display(String id, Rectangle workArea)` and `static Rectangle restoreBounds(WindowPlacement saved, List<Display> displays, Dimension minimum)`, with the primary display first.
- `WindowPlacementSupport(Window window)`, `void restore(WindowPlacement placement, Dimension fallbackSize)`, and `Optional<WindowPlacement> snapshot()`.
- `void SessionOverviewWindow.setPlacement(WindowPlacement placement)` stages restore and `Optional<WindowPlacement> placement()` returns the current or last valid placement.
- Nullable `UiLayoutSettings.mainWindowPlacement()` and `UiLayoutSettings.overviewWindowPlacement()` supplement the legacy size fields.
- `UiLayoutSettings withWindowPlacements(WindowPlacement main, WindowPlacement overview)` retains chrome and tree state.

- [ ] **Add geometry tests.** In `shouldRestoreInsideAUsableDisplay`, parameterize same display, negative-coordinate secondary, missing display, smaller work area, and invalid dimensions.
  For a missing secondary and primary work area `Rectangle(0, 0, 1200, 800)`, assert `assertThat(restored).isEqualTo(new Rectangle(140, 100, 920, 600))` for saved size 920 × 600 and minimum 920 × 560.
  For oversized bounds, assert `assertThat(primary.workArea().contains(restored)).isTrue()`.
  In `shouldReadLegacyDimensionsWithoutOptionalPlacement`, assert legacy 1100 × 720 and null placements.
- [ ] **Add restart cases.** In `shouldRememberNormalBoundsFromMaximizedMainAndPlacedOverview`, save main bounds at `(60, 40, 1000, 650)` relative to the display, maximize, and shut down.
  Assert `assertThat(restoredNormalBounds()).isEqualTo(new Rectangle(60, 40, 1000, 650))` after restart and unmaximize.
  Assert the overview’s reopened bounds match its last placement.
  Repeat with iconification before shutdown.
- [ ] **Run the red checks.** Run `:app:test --tests WindowPlacementSupportTest`, `:settings:test --tests UiLayoutSettingsTest`, and `:app:swingAcceptanceTest --tests WindowPlacementAcceptanceTest`. Expect missing geometry behavior.
- [ ] **Implement display-aware restore.** Resolve current work areas from AWT graphics configurations and screen insets.
  Use the saved display when present, center on the primary when it is missing, and cap the effective minimum and window size to the usable area.
  Restore normal bounds before applying maximize.
  Use legacy dimensions and platform placement when the optional placement is absent or has unusable geometry.
- [ ] **Wire geometry capture.** Capture valid normal bounds on the EDT, retain them through maximization and iconification, and save through the existing layout-settings write path.
  Keep overview creation on demand and preserve the last placement on close.
- [ ] **Run the green checks.** Re-run the three checks above and exercise unplugged-monitor and mixed-DPI restore on Windows.
  Expect usable bounds without changing connection settings.
  Verify invalid optional dimensions use legacy size and a safe diagnostic.
- [ ] **Commit** `$ticket Restore workspace window placement across display changes`.

## Task 8 — Move a live terminal into a detachable window

**Files**

- Create `app/src/main/java/cz/auderis/audatty/app/gui/shell/DetachedSessionWindow.java` for the moved view and its session actions.
- Modify `app/src/main/java/cz/auderis/audatty/app/SessionWorkspace.java`, `app/src/main/java/cz/auderis/audatty/app/MainWindowFactory.java`, `app/src/main/java/cz/auderis/audatty/app/gui/shell/MainMenuFactory.java`, and the workspace ADR from Task 2.
- Modify `terminal/swing/src/main/java/cz/auderis/audatty/terminal/swing/TerminalPanel.java` at viewport resize handling.
- Test in `app/src/acceptanceTest/java/cz/auderis/audatty/app/DetachedSessionAcceptanceTest.java`, `terminal/swing/src/test/java/cz/auderis/audatty/terminal/swing/TerminalPanelTest.java`, and `app/src/test/java/cz/auderis/audatty/app/gui/shell/MainMenuFactoryTest.java`.

**Interfaces**

- `boolean MainWindowFactory.detachSession(ActiveSessionNode session, WindowPlacement placement, boolean requestKeyboardFocus)`.
- `boolean MainWindowFactory.reattachSession(ActiveSessionNode session, boolean requestKeyboardFocus)`.
- `DetachedSessionWindow(JFrame owner, SessionTerminalView view, Action returnToMain, Action closeSession)` owns the frame and delegates actions.
- `Optional<WindowPlacement> SessionWorkspace.detachedPlacement(ActiveSessionNode session)` snapshots the live detached window for Task 9.
- `Optional<ActiveSessionNode> SessionWorkspace.committedSession()` and `void commitSession(ActiveSessionNode session)` track the last deliberately activated session across windows.
- `SessionWorkspace.selectedSession()` continues to supply the main window’s displayed editable session.
- `JFrame MainWindowFactory.windowFor(ActiveSessionNode session)` resolves the dialog parent and action context.
- `void TerminalPanel.setViewportResizeSuspended(boolean suspended)` pauses grid changes and notifications during the short reparenting transaction.
- Consume S1’s close and retirement operations and N3’s guarded session actions for both window hosts.

- [ ] **Add handoff and resize checks.** In `shouldMoveTheSameLiveSessionWithoutReconnect`, detach, resize, and reattach during fixture alternate-screen output.
  Assert `assertThat(detached.sessionId()).isEqualTo(originalId)`, `assertThat(detached.terminal()).isSameAs(originalTerminal)`, `assertThat(connectorOpenCount()).isEqualTo(1)`, and `assertThat(connectionCloseCount()).isZero()` after close-to-return.
  In `shouldCoalesceResizeWhileTheViewportMoves`, assert `assertThat(resizeEvents()).isEmpty()` during suspension and `assertThat(resizeEvents()).containsExactly(finalGrid)` after resume when the final grid differs.
- [ ] **Add window action cases.** In `shouldScopeCommandsToTheirOwningWindow`, type `a` in the main window and `b` in the detached window, then assert each fake connector received only its own byte.
  Verify that a main-window action targets the session displayed there and a detached action targets its view.
  Assert `assertThat(closeCount(detachedId)).isZero()` after cancelling Close Session in the detached window and equals 1 after approving it.
  Check clipboard review and the modeless editor retain their reviewed targets after switching windows.
- [ ] **Add lifecycle and recovery cases.** In `shouldRetireDetachedSessionExactlyOnce`, assert `assertThat(connectionCloseCount()).isEqualTo(1)` for both explicit Close Session and application shutdown.
  In `shouldReturnToOriginalHostOnFailedMove`, fail the new host before commit, assert `assertThat(terminalParent()).isSameAs(originalParent)` and `assertThat(connectionCloseCount()).isZero()`, and assert safe recovery text appears in both UI and log.
- [ ] **Run the red checks.** Run `:app:swingAcceptanceTest --tests DetachedSessionAcceptanceTest` and `:terminal:swing:test --tests TerminalPanelTest`. Expect the move action and coalesced resize contract to be absent.
- [ ] **Implement the view transaction.** Keep one editable view per live session and move that same component on the EDT.
  Suspend resize through reparenting and publish only the settled grid through the existing resize path.
  Initialize a detached window from the source view’s usable terminal dimensions if no placement was supplied.
  On error, remount the original view and recover with a safe diagnostic.
- [ ] **Wire view and session actions.** Put Move in Session and the session context menu and Return in the detached frame.
  Return commits the session to the main view for a local action.
  Session retirement or application exit disposes the host directly and bypasses close-to-return.
  Resolve new session dialogs through `windowFor(session)`, keep existing modeless guards, and reject a move while a modal review is open.
  Keep any live view mounted when alternate application dialogs open and use the existing reviewed action paths from the detached menu.
  When the overview activates an already detached session, raise its existing window for a local activation.
  Keep main-window displayed identity and each detached action target distinct.
  If detaching the terminal displayed in the main window, show a placeholder with `Show Session Window` and `Return Session to Main Window`.
  Keep its connection-tree row and overview entry.
  Publish the deliberately committed session, including a click-to-activate in a detached terminal, through the existing app registry.
  Keep passive focus changes and authorized MCP selection from raising windows automatically.
- [ ] **Run the green checks.** Run `:app:swingAcceptanceTest --tests DetachedSessionAcceptanceTest --tests SessionFocusAcceptanceTest --tests SessionOverviewAcceptanceTest --tests SessionRemovalAcceptanceTest --tests SessionToolActionAcceptanceTest`, `:terminal:swing:test --tests TerminalPanelTest`, and `:app:test --tests MainMenuFactoryTest`.
  Run the transport TUI suite.
  On the desktop, detach and reattach a TUI connected to a disposable SSH fixture and verify its PID, alternate-screen content, focus, and final remote grid.
  Require one transport retirement per live session on exit.
- [ ] **Commit** `$ticket Detach and reattach an existing live terminal`.

## Task 9 — Save and reopen named layouts with distinct session roles

**Files**

- Create `app/src/main/java/cz/auderis/audatty/app/WorkspaceLayout.java` and `app/src/main/java/cz/auderis/audatty/app/WorkspaceLayouts.java` for validated layout metadata and its store.
- Create `app/src/main/java/cz/auderis/audatty/app/WorkspaceLayoutDialog.java` as the Swing adapter for naming roles and displaying restore results.
- Modify `app/src/main/java/cz/auderis/audatty/app/MainWindowFactory.java`, `app/src/main/java/cz/auderis/audatty/app/ActiveSessionNode.java`, `app/src/main/java/cz/auderis/audatty/app/gui/shell/MainMenuFactory.java`, and `doc/configuration/options.md`.
- Test in `app/src/test/java/cz/auderis/audatty/app/WorkspaceLayoutsTest.java` and `app/src/acceptanceTest/java/cz/auderis/audatty/app/WorkspaceLayoutRestoreAcceptanceTest.java`.

**Interfaces**

- `WorkspaceLayout(List<Slot> slots, String mainRole, WindowPlacement mainPlacement, WindowPlacement overviewPlacement, UiLayoutSettings.ChromeVisibility chromeVisibility, UiLayoutSettings.ChromeVisibility chromeBeforeCompact, int dividerLocation)`, with nullable `mainRole` pointing to a slot in the main window.
- `WorkspaceLayout.Slot(String role, String profileReference, WindowPlacement detachedPlacement)`, with a null detached placement for a main-window session.
- `WorkspaceLayouts(Path profileDirectory, SettingsJsonMapper mapper)`, `Map<String, WorkspaceLayout> read() throws IOException`, and `void save(String name, WorkspaceLayout layout, Optional<WorkspaceLayout> expected) throws IOException`.
- Consume N1’s `Optional<ActiveSessionNode> MainWindowFactory.reviewConnection(JFrame frame, ConnectionOpenIntent intent, boolean activate)`, using `false` for individual layout slots.
- Consume S6’s reviewed replacement rule with an empty expected value for a new name.
- `void ActiveSessionNode.setRoleLabel(String label)` changes the local visible label while retaining its ordinal and runtime ID.

- [ ] **Add schema and compatibility checks.** In `shouldRoundTripTwoRolesForOneProfileAndPreserveBookmarks`, save roles `logs` and `control` for `server:internal:gateway` with `control` assigned to the main view.
  Assert `assertThat(restored.slots()).extracting(WorkspaceLayout.Slot::role).containsExactly("logs", "control")`, `assertThat(restored.mainRole()).isEqualTo("control")`, and both slots retain the same profile reference and distinct positions.
  In `shouldRejectInvalidLayoutWithoutReplacingTheLastValidFile`, parameterize malformed references, duplicate roles, unknown main role, unsupported schema, and oversized input.
  Assert `assertThatThrownBy(operation).isInstanceOf(IOException.class)` and assert the legacy bookmark bytes and last valid layout bytes remain identical.
  In `shouldPreserveThePreviousLayoutOnCancelledOrStaleReplacement`, assert the accepted bytes are unchanged after declining or supplying an obsolete expected layout.
- [ ] **Add partial-restore checks.** In `shouldReviewEachRoleAndReportPartialRestore`, restore two roles for the same profile and include a missing profile and a declined review.
  Assert `assertThat(connectorOpenCount()).isEqualTo(2)` for two approvals and `assertThat(emptyRoles()).containsExactlyInAnyOrder("missing", "declined")`.
  During review, assert the committed session ID remains the original.
- [ ] **Add the stale-profile case.** In `shouldRejectAPendingSlotWhenItsProfileChangesDuringReview`, change the profile after the confirmation opens and assert `assertThat(connectorOpenCount()).isZero()`.
- [ ] **Run the red checks.** Run `:app:test --tests WorkspaceLayoutsTest --tests WorkspaceBookmarksTest` and `:app:swingAcceptanceTest --tests WorkspaceLayoutRestoreAcceptanceTest`. Expect the new store and restore path to be absent.
- [ ] **Implement the local layout store.** Atomically write `workspace-layouts-v1.json` with a `version` of 1 and a `layouts` map.
  Bound storage to 32 layouts, 1–32 slots per saved layout, and 256 KiB per file.
  Use existing bookmark name rules and validate source-qualified profile references with `ConnectionOpenIntent.parse`.
  Reject unknown versions and duplicate names or roles before opening any connection.
  Read or write on the existing configuration worker pattern and validate the whole document before replacement.
  Keep legacy profile bookmarks and `--workspace` readable through the original review flow.
- [ ] **Wire layout save.** Use the workspace placement and current chrome to capture the selected layout into metadata.
  Propose its existing role label or instance label for each source-qualified session and let the operator edit it.
  Explicitly list live sessions that lack a stable saved-profile reference as unavailable to the layout.
  Preview the replacement or offer a new name before saving over an existing layout, and verify the expected value again at write time.
  Add `Save Workspace Layout…` to View.
- [ ] **Wire layout restore.** Add `Restore Workspace Layout…` to View and show all slots before proceeding.
  After acceptance, apply the selected geometry and chrome and review each slot against its current profile, including stale-inventory checks.
  Attach each approved slot once using the instance returned by admission.
  Use `detachSession(session, placement, false)` for a detached slot.
  Restore names as `profile #N · role` so the operator can distinguish the role from profile identity.
  Apply the chosen main role after the review batch on an empty workspace.
  If live work is already displayed, preserve that context and put approved main-window roles in its session list.
  Keep a missing or declined slot visible in the restore result with a safe reason.
  An approved session whose connection later fails follows its normal reconnect path.
- [ ] **Run the green checks.** Run `:app:test --tests WorkspaceLayoutsTest --tests WorkspaceBookmarksTest` and `:app:swingAcceptanceTest --tests WorkspaceLayoutRestoreAcceptanceTest --tests DetachedSessionAcceptanceTest --tests ProfileDesktopAcceptanceTest`.
  Reopen two roles for one profile after changing the monitor topology.
  Confirm both placements and identities.
  Inspect saved JSON to confirm it contains the layout schema only.
- [ ] **Commit** `$ticket Save and reopen named session layouts`.

## Integrated acceptance

- [ ] Replay every reproduced action-safety case from the complementary audit and retain close, persistence, and transfer evidence.
- [ ] Use the same saved profile from the tree, inventory, and editor; cancel an open and a profile removal, and verify the scope and target at each entry.
- [ ] During live traffic, show SFTP readiness against typed paths, find an earlier retained hit, reveal a command, and hold the Live Communication viewport steady.
- [ ] Follow the keyboard path from an active terminal to tree, overview, another session, detached view, and back at normal and compact widths.
- [ ] With two shells for one profile and a long-route production shell, capture focus and production cues while input is in each terminal, the tree, the overview, and a dialog.
- [ ] With live output running, move one TUI to another display, change its window size, close the view to reattach, and verify the same process and one PTY-size owner.
- [ ] Restart after removing the secondary monitor and check recovered window positions, the expanded divider, compact state, and reviewed restoration of repeat-profile roles.
- [ ] Confirm the broader suite and installed smoke evidence for the integrated revision before handing off.
