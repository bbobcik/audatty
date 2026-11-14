# Audatty GUI Navigation Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Let a PuTTY and WinSCP user find and activate Audatty commands from the object they affect, and give each tool a clear path to finish, cancel, or recover.

**Architecture:** Existing app actions and reviewed entry points supply menus, context menus, and keyboard bindings.
Dialogs own narrow state models for target eligibility, search results, and viewport behavior.

**Tech Stack:** Java 25, Swing, FlatLaf, MigLayout, existing Corusco bindings, Gradle, JUnit Jupiter, AssertJ.

**Spec:** Audit Audatty GUI usability, [workspace delivery plan](2026-11-14-audatty-gui-workspace.md#delivery-order-and-verification), and [action safety plan](2026-11-14-audatty-gui-action-safety.md).
For intentional terminal input and diagnostic capture, read [the command editor ADR](../../../doc/adr/0007-embedded-command-editor.md) and [Live Communication ADR](../../../doc/adr/0021-live-raw-communication-diagnostics.md).

## Global Constraints

- Follow the workspace plan's Global Constraints and verified test routes.
- Reuse guarded actions across menus, keyboard bindings, and pointer paths.
- Route SSH, SFTP, probes, and reviewed terminal input through the existing app boundaries.
- Use a visible recovery reason and the same safe log reason when an action becomes unavailable.
- Use one local commit per task with the assigned `ATY-…` prefix.

## Review Focus

1. N1 tests a context menu opened on a different row and a profile changed after review.
2. N3 tests a pinned session that reconnects or loses its verified route while a modeless dialog stays open.
3. N4 tests a link under a stale coordinate after scroll, alternate screen, or restart and verifies remote mouse semantics.
4. N5 tests an edited query and a retained match that can be revealed only after mounting its session.
5. N8 tests retention evicting the portion of the diagnostic stream under inspection while traffic continues.

---

## Delivery

Land N1 and N2 after action safety S1 and S3–S4 and workspace Task 2.
Land N3 after N1, S2, S5, and workspace Task 3.
Land N4 after the workspace activation contract, and N5 after workspace Task 5.
Land N6 after N1 and N3, and N7 after workspace Task 6.
N8 can qualify independently.
Sequence shared `MainWindowFactory` and `MainMenuFactory` integration and use one desktop for graphical checks.
Tasks N1–N7 are P1 and N8 is P2.

Use PuTTY’s live-session command placement and saved-session activation, KiTTY’s profile filtering, and WinSCP’s separate current path and file actions as references.
Reuse Audatty’s existing inventory search and touch the dialog conventions through the owning features below. [PuTTY session operations](https://the.earth.li/~sgtatham/putty/0.85/htmldoc/Chapter3.html#using-menu) · [PuTTY saved sessions](https://the.earth.li/~sgtatham/putty/0.85/htmldoc/Chapter4.html#config-saving) · [KiTTY project documentation](https://github.com/cyd01/KiTTY) · [WinSCP file panels](https://winscp.net/eng/docs/ui_file_panel)

### N1 — Put one reviewed Open action on every saved-profile entry path (U06)

**Files**

- Create `app/src/main/java/cz/auderis/audatty/app/gui/connection/ConnectionTreeActions.java`.
- Modify `app/src/main/java/cz/auderis/audatty/app/MainWindowFactory.java`, `app/src/main/java/cz/auderis/audatty/app/ConnectionInventoryDialog.java`, and `app/src/main/java/cz/auderis/audatty/app/gui/config/MainWindowConfigurationPanelFactory.java`.
- Create `app/src/acceptanceTest/java/cz/auderis/audatty/app/ConnectionTreeActionAcceptanceTest.java`.

**Interfaces**

- `void ConnectionTreeActions.install(JTree tree, Consumer<TreePath> activate, Function<TreePath,JPopupMenu> menu)`.
- `Optional<ActiveSessionNode> MainWindowFactory.reviewConnection(JFrame frame, ConnectionOpenIntent intent, boolean activate)` returns the admitted session and is also used by workspace Task 9.
- `Optional<ActiveSessionNode> MainWindowFactory.openSession(JFrame frame, ServerNode server, Optional<SshConnectionParameters> parameters, BooleanSupplier permitted, boolean activate)` returns the instance when registered.
- Consume S1’s `requestCloseSession`, S3’s `canLeave`, and workspace Task 2’s `activateSession`.

- [ ] **Add row and review checks.** In `shouldReviewTheExactProfileFromEveryLaunchSurface`, parameterize Enter, double-click, row popup, profile button, and inventory result.
  Select profile A, invoke the row menu on profile B, and assert `assertThat(reviewedEndpoint()).isEqualTo("operator@b.example.test:22")` and that only B connects after confirmation.
  In `shouldRejectClosedOrChangedRowAfterReview`, remove or replace B while the confirmation is open and assert `assertThat(connectorCalls()).isEmpty()`.
- [ ] **Run the red checks.** Run `:app:swingAcceptanceTest --tests ConnectionTreeActionAcceptanceTest`.
  Expect the missing tree gestures to fail on the baseline.
- [ ] **Wire the shared action.** Route saved-profile Enter and double-click, `Open Session…`, inventory Open, and the profile button through reviewed admission.
  The row popup uses the row under the pointer and the keyboard popup uses the lead row.
  Preserve disclosure and group expansion, use `Edit Profile…` for editing, and use workspace activation for live rows.
  Offer only applicable row actions and re-resolve the logical key before any operation.
  Before replacing an editor or changing a target, follow S3’s navigation guard.
  Return the registered instance from the shared review path and retain the existing `reviewExternalConnection` entry point for launch and bookmarks.
- [ ] **Run the green checks.** Re-run the new graphical class plus `:app:swingAcceptanceTest --tests ConnectionInventoryAcceptanceTest --tests SessionFocusAcceptanceTest --tests ProfileDesktopAcceptanceTest`.
  Verify both `Shift+F10` and pointer popup activation on Windows.
- [ ] **Commit** `$ticket Expose reviewed profile and live session row actions`.

### N2 — Give temporary connections their own identity and Save as Profile (U08)

**Files**

- Create `app/src/main/java/cz/auderis/audatty/app/gui/config/TemporaryConnectionPanel.java`.
- Modify `app/src/main/java/cz/auderis/audatty/app/ServerNode.java`, `app/src/main/java/cz/auderis/audatty/app/MainWindowFactory.java`, and `app/src/main/java/cz/auderis/audatty/app/gui/config/MainWindowConfigurationPanelFactory.java`.
- Create `app/src/acceptanceTest/java/cz/auderis/audatty/app/TemporaryConnectionAcceptanceTest.java`.

**Interfaces**

- `boolean ServerNode.isTemporary()` identifies an ad hoc internal row separately from imported sources.
- `TemporaryConnectionPanel(String endpoint, Action saveAsProfile)` exposes the temporary state and the real action.
- `void MainWindowFactory.saveTemporaryAsProfile(JFrame frame, ServerNode temporary)` uses the reviewed settings write path.

- [ ] **Add the temporary-profile cases.** In `shouldSaveTemporaryEndpointWithoutReopeningItsSession`, assert the temporary panel contains `Temporary` and `Save as Profile…`, with no enabled editor-wide Save.
  Confirm a new local profile and assert `assertThat(savedProfile.host()).isEqualTo("gateway.example.test")`, `assertThat(openCount()).isEqualTo(1)`, and `assertThat(originalSessionId()).isEqualTo(currentSessionId())`.
  Cancel and write-failure cases add no saved row.
- [ ] **Run the red checks.** Run `:app:swingAcceptanceTest --tests TemporaryConnectionAcceptanceTest`.
  Expect the temporary branch to show the virtual OpenSSH editor and lack a working Save as Profile.
- [ ] **Implement explicit save.** Prefill name, host, port, account, and applicable non-secret authentication method or key-file reference in the existing local profile creation flow.
  Save a new source-qualified profile through the reviewed writer.
  Keep the running session attached to its original temporary identity during this release.
  Show the new profile separately and explain its availability for future opens and saved workspaces.
- [ ] **Run the green checks.** Re-run the new class and `:app:swingAcceptanceTest --tests ConnectDialogAcceptanceTest --tests ConnectionGroupAcceptanceTest`.
  Verify a cancelled save preserves the live session and file bytes.
- [ ] **Commit** `$ticket Add a real save path for temporary connections`.

### N3 — Organize menus by task and show current action availability (U07, U11)

**Files**

- Modify `app/src/main/java/cz/auderis/audatty/app/gui/shell/MainMenuFactory.java`, `app/src/main/java/cz/auderis/audatty/app/gui/shell/MainWindowActionSet.java`, and `app/src/main/java/cz/auderis/audatty/app/MainWindowFactory.java`.
- Modify `app/src/main/java/cz/auderis/audatty/app/SessionInspector.java`, `app/src/main/java/cz/auderis/audatty/app/CommandEditorDialog.java`, and `app/src/main/java/cz/auderis/audatty/app/InputTargetControl.java`.
- Extend `app/src/test/java/cz/auderis/audatty/app/gui/shell/MainMenuFactoryTest.java`.
- Create `app/src/acceptanceTest/java/cz/auderis/audatty/app/SessionToolActionAcceptanceTest.java`.
- Update menu-index assumptions in `app/src/acceptanceTest/java/cz/auderis/audatty/app/ConnectionInventoryAcceptanceTest.java`, `app/src/acceptanceTest/java/cz/auderis/audatty/app/LargeInventoryAcceptanceTest.java`, and `app/src/acceptanceTest/java/cz/auderis/audatty/app/InventoryViewsAcceptanceTest.java`.
- Update moved paths in `doc/configuration/options.md` and affected menu entry tests.
- Update the menu path in `doc/adr/0021-live-raw-communication-diagnostics.md`.

**Interfaces**

- `Optional<ServerNode> MainWindowFactory.profileFor(Object target)` resolves an eligible saved profile or a live row’s parent.
- `Optional<UserDiagnostic> MainWindowFactory.sessionSftpBlocker(ActiveSessionNode session)` supplies the same blocker for availability and entry-time recheck.
- `boolean InputTargetControl.isCurrent()` and `void InputTargetControl.refresh()` report the pinned attempt’s current state.

- [ ] **Add menu and context checks.** In `shouldExposeTasksUnderStableMenus`, assert `assertThat(menuNames()).containsExactly("Audatty", "Connections", "Session", "View", "Tools", "Help")`.
  In `shouldRouteSftpAndTunnelsToTheReviewedTarget`, pin the same ID from Session and Inspector, and pin the profile reference for Named Tunnels from a live row.
  Assert a lost target disables SFTP with a recovery reason and sends no service call.
  In `shouldDisableEditorSendAfterAttemptReplacement`, assert Send and Send + Enter are disabled after reconnect until the operator uses `Use Selected Session`.
- [ ] **Run the red checks.** Run `:app:test --tests MainMenuFactoryTest` and `:app:swingAcceptanceTest --tests SessionToolActionAcceptanceTest`.
  Expect old menu groups or stale availability to fail.
- [ ] **Route targets and blockers.** Reuse the guarded SFTP action from Session and Inspector and recheck route and account at use.
  Resolve the same parent profile for Named Tunnels and Connection Probes.
  Refresh modeless input availability on explicit retarget and session status or classification changes.
  Stop updates when the dialog hides and preserve explicit retargeting and submission guards.
- [ ] **Move menus together.** Put Preferences and Exit in Audatty, profiles and profile bookmarks in Connections, and runtime actions including SFTP in Session.
  Put display and navigation in View, operations/diagnostics/trust/AI administration in Tools, and About and shortcut help in Help.
  Keep action names consistent across menu, context menu, and dialog.
  Preserve normal remote key routing and useful current accelerators.
  Test menu grouping by action identity and update existing desktop checks that select by menu index.
- [ ] **Run the green checks.** Re-run the red-check commands and `:app:swingAcceptanceTest --tests SessionFocusAcceptanceTest --tests FileInventoryAcceptanceTest --tests ConnectionTreeActionAcceptanceTest`.
  Run `:app:swingAcceptanceTest --tests ConnectionInventoryAcceptanceTest --tests LargeInventoryAcceptanceTest --tests InventoryViewsAcceptanceTest` with the relocated find action.
  Walk profile Open, live SFTP, probes, tunnels, and trust tools from their new menu locations and assert the same targets as before.
- [ ] **Commit** `$ticket Organize Audatty commands by task and live target`.

### N4 — Make terminal pointer cues and OSC 8 activation agree (U05)

**Files**

- Modify `terminal/core/src/main/java/cz/auderis/audatty/terminal/core/TerminalCell.java`, `terminal/core/src/main/java/cz/auderis/audatty/terminal/core/TerminalScreen.java`, and `terminal/core/src/main/java/cz/auderis/audatty/terminal/core/TerminalParser.java` for hyperlink metadata on the cells that carry it.
- Modify `terminal/swing/src/main/java/cz/auderis/audatty/terminal/swing/TerminalPanel.java` and `terminal/swing/src/main/java/cz/auderis/audatty/terminal/swing/TerminalHyperlinkActivation.java`.
- Remove `terminal/swing/src/main/java/cz/auderis/audatty/terminal/swing/TerminalHyperlinkRange.java` after the new lookup is in use.
- Modify `app/src/main/java/cz/auderis/audatty/app/MainWindowFactory.java` at the existing hyperlink review.
- Extend `terminal/core/src/test/java/cz/auderis/audatty/terminal/core/TerminalParserPluginTest.java` and `terminal/swing/src/test/java/cz/auderis/audatty/terminal/swing/TerminalPanelTest.java`.

**Interfaces**

- `TerminalCell.Hyperlink(String uri, String id)` is optional in the cell; keep the current three-argument cell constructor.
- `TerminalCell.hyperlink()` returns the cell’s nullable metadata.
- `void TerminalScreen.setActiveHyperlink(TerminalCell.Hyperlink link)` controls annotations on subsequent printable output, including wide-cell continuations.
- Extend `TerminalHyperlinkActivation` with `BooleanSupplier stillVisible` and keep a delegating four-argument constructor for existing fixtures.
- Keep `TerminalHyperlinkActivationHandler` as the boundary to app validation and external-link confirmation.

- [ ] **Add link freshness and gesture tests.** In `shouldResolveHyperlinkFromTheVisibleCell`, print a link, scroll it into history, and assert Control-click offers the URI attached to the visible glyph.
  Parameterize overwritten cell, alternate screen, reset, and wide-character continuation.
  Assert zero activation for stale or unrelated cells and one correct activation for a retained link.
  In `shouldPreserveSelectionOnLocalContextMenu`, assert right-click leaves the selected text unchanged when mouse reporting is disabled, and the existing right-button report is emitted when remote mouse reporting owns the gesture.
- [ ] **Run the red checks.** Run `:terminal:core:test --tests TerminalParserPluginTest` and `:terminal:swing:test --tests TerminalPanelTest`.
  Expect incorrect activation after viewport or screen changes and selection loss on a local secondary click.
- [ ] **Bind links to the rendered cells.** Reuse the parser’s existing string-control limit and share one OSC 8 metadata instance across the glyphs in that span.
  Keep metadata through scrollback and cell moves, clear it when a cell is erased or overwritten, and clear the parser’s active link on reset.
  Use the viewport’s actual cell lookup and preserve OSC semantic events.
- [ ] **Wire local popup and review.** Show the hand with Control held over a current link and offer `Open Link…` in the local popup.
  Keep Copy/Paste on existing terminal actions and take the native popup trigger on both press and release without moving the selection.
  Route remote mouse events normally when mouse reporting owns the gesture.
  Recheck the viewed cell and current attempt after confirmation before opening the allowlisted URI.
  Keep raw URIs in the review UI and log typed allowlisted outcomes.
- [ ] **Run the green checks.** Re-run the red checks and `:terminal:swing:test --tests TerminalPanelHostIntegrationTest --tests TerminalPanelScrollbackTest`.
  Inspect right-click and Control-click on Windows with mouse reporting enabled and disabled.
  Use a fake browser opener and assert cancellation and stale review open zero URLs.
- [ ] **Commit** `$ticket Tie terminal context actions and links to visible output`.

### N5 — Show search coverage and reveal a retained location (U10, U12)

**Files**

- Modify `app/src/main/java/cz/auderis/audatty/app/SessionSearchDialog.java`, `app/src/main/java/cz/auderis/audatty/app/CommandNavigationDialog.java`, and their activation callbacks in `app/src/main/java/cz/auderis/audatty/app/MainWindowFactory.java`.
- Extend `app/src/test/java/cz/auderis/audatty/app/SessionSearchDialogTest.java`.
- Create `app/src/acceptanceTest/java/cz/auderis/audatty/app/SessionNavigationAcceptanceTest.java`.

**Interfaces**

- `SessionSearchDialog.Query(String text, boolean commands, boolean failures)` captures submitted criteria.
- `SessionSearchDialog.Coverage(int eligibleSessions, int searchedSessions, int textLinesScanned, int textSessionsSkipped, boolean limitReached)` supplies one short scope line and a full accessible description.
- `void SessionSearchDialog.show(JFrame owner, Supplier<Collection<ActiveSessionNode>> visibleSessions, Predicate<ActiveSessionNode> activate)` can detect refused or expired activation.
- Keep `void CommandNavigationDialog.show(Component owner, ActiveSessionNode session)`.
- Reuse workspace `activateSession`, current capture epoch, `TerminalPanel.revealTextMatch`, and `CommandRanges.Block.completedAt()`.

- [ ] **Add search and history cases.** In `shouldShowSearchCoverageAndInvalidateEditedQuery`, use 33 sessions, including an alternate-screen session and a test that reaches the match cap.
  Assert no more than 32 searched sessions, 1,000 text lines, or 200 matches, and visible reporting of exclusions and caps.
  After editing the query or mode assert `assertThat(showLocation.isEnabled()).isFalse()`.
  In `shouldRevealARetainedHitAfterChangingSession`, assert the correct session becomes visible and retains the requested selection after activation.
  The evicted or replaced-attempt variant shows the expiration reason without changing the current session.
  In `shouldRevealCommandAndDismissItsCoveringDialog`, assert a retained command’s completion time is visible and successful reveal closes the modal.
- [ ] **Run the red checks.** Run `:app:test --tests SessionSearchDialogTest` and `:app:swingAcceptanceTest --tests SessionNavigationAcceptanceTest`.
  Expect old-query activation or incomplete scope feedback and hidden command reveal.
- [ ] **Bind results to one submitted query.** Clear active results when criteria change and derive explicit counts from existing search bounds.
  Validate retention and attempt identity before switching; complete the normal mount/layout before revealing the retained match and check the result.
  Expose a safe message for an expired location.
- [ ] **Finish command-history navigation.** Use the existing completion timestamp, close the modal only after a successful reveal, and leave capture preview and explanatory empty states available.
- [ ] **Run the green checks.** Re-run the red-check commands and `:app:swingAcceptanceTest --tests TerminalFindDialogAcceptanceTest --tests SessionOverviewAcceptanceTest`.
  Verify real desktop visibility by pointer and keyboard for search and command history.
- [ ] **Commit** `$ticket Make search scope and command reveal explicit`.

### N6 — Put usable recovery beside an unavailable inventory source (U14)

**Files**

- Modify `app/src/main/java/cz/auderis/audatty/app/FileInventoryPanel.java`, `app/src/main/java/cz/auderis/audatty/app/MainWindowFactory.java`, and `app/src/main/java/cz/auderis/audatty/app/ConnectionInventoryDialog.java`.
- Extend `app/src/acceptanceTest/java/cz/auderis/audatty/app/FileInventoryAcceptanceTest.java`.

**Interfaces**

- `FileInventoryPanel.overview(FileInventorySources.View view, Action refresh, Action chooseFile)`.
- `void MainWindowFactory.chooseFileInventory(JFrame frame)` opens the same resizable validating picker from the source overview and Connections menu.
- Consume N1’s shared Open action and N3’s unavailable-action convention.

- [ ] **Add recovery cases.** In `shouldKeepInvalidInventoryPathEditable`, submit a relative or unavailable path and assert `assertThat(pathField.getText()).isEqualTo(enteredPath)` with the dialog still open and settings unchanged.
  In `shouldOfferLocalRecoveryAndBlockStaleOpening`, assert the stale or unavailable overview offers `Choose File…`, a cached row remains readable, its Open action is disabled with a reason, and `assertThat(connectorCalls()).isEmpty()`.
  A successful refresh re-enables reviewed opening.
- [ ] **Run the red checks.** Run `:app:swingAcceptanceTest --tests FileInventoryAcceptanceTest`.
  Expect invalid entry to dismiss the old picker or a stale row to offer Open.
- [ ] **Wire recoverable validation.** Keep the typed value and labelled field through validation, let Escape cancel, and validate readability through the existing worker.
  Use the normal source commit and refresh path only after validation.
  Keep row availability current with source generation and preserve the admission guard against state changes between click and connect.
- [ ] **Run the green checks.** Re-run the graphical class and `:app:test --tests FileInventorySourcesTest`.
  Verify readable cached content, cancellation, fresh recovery, and existing sessions through source replacement.
- [ ] **Commit** `$ticket Put file inventory recovery next to the stale source`.

### N7 — Make Connect and Presentation keyboard-complete (remaining U15)

**Files**

- Modify `app/src/main/java/cz/auderis/audatty/app/ConnectDialog.java`, `app/src/main/java/cz/auderis/audatty/app/gui/presentation/PresentationPalettePanel.java`, `app/src/main/java/cz/auderis/audatty/app/gui/shell/MainMenuFactory.java`, and `app/src/main/java/cz/auderis/audatty/app/MainWindowFactory.java`.
- Extend `app/src/acceptanceTest/java/cz/auderis/audatty/app/ConnectDialogAcceptanceTest.java`.
- Create `app/src/acceptanceTest/java/cz/auderis/audatty/app/PresentationControlsAcceptanceTest.java`.

**Interfaces**

- Keep `Optional<SshConnectionParameters> ConnectDialog.show(Frame owner, ApplicationSettings settings)`.
- Share the same three `PresentationKeystrokeMode` actions between the palette and View.
- Consume workspace Task 6’s palette recovery path when the connection manager is hidden.

- [ ] **Add keyboard and accessibility cases.** In `shouldUseExplicitAuthenticationAndLocalCancellation`, assert Host, Port, Username, and Private key each have a `labelFor` association, Password is visibly selected by default, and Escape yields no connection result.
  In `shouldReachPresentationModesWithSidebarHidden`, assert each visible toggle has an accessible name and that keyboard selection updates the same mode from View in compact mode.
- [ ] **Run the red checks.** Run `:app:swingAcceptanceTest --tests ConnectDialogAcceptanceTest --tests PresentationControlsAcceptanceTest`.
  Expect missing label, Escape, or keyboard mode activation on the baseline.
- [ ] **Apply the local dialog pattern.** Use explicit mutually exclusive Password, Private key, and Keyboard-interactive choices, keep existing auth behavior, and associate labels with their fields.
  Scope Enter and Escape to Connect while preserving its existing validation and default action.
  Give presentation controls standard focus, real pressed state, and keyboard reachability.
  Keep common fields visible and existing route review reachable at narrow widths. [WinSCP Login dialog](https://winscp.net/eng/docs/ui_login)
- [ ] **Run the green checks.** Re-run the named graphical classes and `:app:swingAcceptanceTest --tests ReviewedSshRouteAcceptanceTest --tests CompactWorkspaceAcceptanceTest`.
  Walk the dialogs at 125% scaling with keyboard only and one screen-reader pass.
- [ ] **Commit** `$ticket Make connection and presentation controls keyboard-complete`.

### N8 — Preserve the reading position in Live Communication (U13)

**Files**

- Modify `app/src/main/java/cz/auderis/audatty/app/gui/diagnostics/LiveCommunicationDialog.java`.
- Extend `app/src/acceptanceTest/java/cz/auderis/audatty/app/SustainedOutputAcceptanceTest.java`.
- Create `app/src/acceptanceTest/java/cz/auderis/audatty/app/LiveCommunicationReadingAcceptanceTest.java`.

**Interfaces**

- `void LiveCommunicationDialog.resumeLive()` restores tail following until the operator scrolls away or selects text.
- Keep `RawCommunicationCaptureBuffer` retention, listener lifetime, and rendered-output limits.

- [ ] **Add append and eviction cases.** In `shouldKeepReadingPositionAndSelectionWhileFollowingIsPaused`, scroll away from the tail, select text, append packets, and assert the same visible anchor and selected text.
  After Resume Live assert the last rendered packet is visible.
  In `shouldExplainWhenTheReadPositionWasEvicted`, exceed existing retention and assert `assertThat(statusText()).contains("Earlier output is no longer retained")` and the viewport settles on the oldest retained content.
- [ ] **Run the red checks.** Run `:app:swingAcceptanceTest --tests LiveCommunicationReadingAcceptanceTest`.
  Expect current caret-to-end behavior to move the viewport during append.
- [ ] **Implement explicit following.** Track whether the viewport is at the bottom and whether the operator is selecting text.
  Update the document under its existing budget and preserve the retained reading position when paused.
  Add a visible `Resume Live` action and a concise eviction state.
  Keep Clear View and capture lifecycle semantics.
- [ ] **Run the green checks.** Re-run the new class and `:app:swingAcceptanceTest --tests SustainedOutputAcceptanceTest`.
  Verify sustained output stays within the existing render budget and hidden or closed dialogs release listeners.
- [ ] **Commit** `$ticket Preserve the reading position in Live Communication`.
