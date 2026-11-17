# Audatty Workspace Profiles and Window Placement Implementation Plan

> **For agentic workers** — Use `superpowers:executing-plans` for inline execution, or `superpowers:subagent-driven-development` if the user chooses delegation.
> Track implementation with the checkboxes below and keep each task in its own logical commit.

**Goal** — Unify workspace saves, restore the anonymous layout at startup, retain arrangements across monitor changes, and fix sizing and recovery for major dialogs.

**Architecture** — Keep workspace records and reviewed persistence in `app`.
Keep display sampling and window geometry in the Swing shell, and use a workspace controller to select arrangements without performing SSH operations.
Keep major dialog placement in its own store.

**Tech stack** — Java 25, Swing, MigLayout, Jackson through `SettingsJsonMapper`, Gradle, JUnit Jupiter, AssertJ, and the existing Swing acceptance fixtures.

**Spec** — The agreed behavior is captured below.
[ADR 0026](../../../doc/adr/0026-session-workspace-and-windowing.md) governs the existing session ownership, focus, and reviewed opening paths.

## Behavior contract

- A workspace profile has a stable ID, a name, an ordered list of source-qualified session slots, and an optional set of arrangements keyed by monitor setup.
  Two slots may reference the same connection and retain distinct role labels and placements.
- An arrangement contains the main window and session overview placements, chrome and divider state, the main terminal slot, and each slot's docked or detached state and detached bounds.
  Match runtime sessions by their explicit slot binding, including when multiple terminals use the same connection.
- On explicit profile restore, enter named mode after accepting the restore review and admitting at least one slot through the existing guarded flow.
  A cancelled review or a restore with zero admitted slots preserves the prior mode, arrangement cache, and recency.
  A profile with admitted connections and no saved layout enters anonymous mode.
- On entry to named mode, prefer a saved arrangement matching the current monitor setup.
  Otherwise adapt the arrangement active at the last explicit save.
  A monitor switch first caches the last valid outgoing arrangement, then selects the destination's cached arrangement, its saved arrangement, or the outgoing arrangement fitted to the destination, in that order.
- **Save Workspace** commits the active arrangement and all cached arrangements for that profile together.
  The active arrangement wins for its setup and existing saved setups outside the update carry forward.
  Failed writes retain the working copy, and successful workspace switches, confirmed deletion of the active profile, and app exit end the old working copy's lifetime.
- Anonymous mode automatically saves the shell arrangement per setup and retains placements of live terminals for monitor switches in the running app.
  Startup applies the exact anonymous shell arrangement, then the most recent anonymous arrangement fitted to the current setup, then the existing settings defaults where no anonymous arrangement exists.
  Startup opens zero SSH connections and shows the overview with the existing three buttons and up to five workspace profiles.
- Recent profiles rank by the last explicit open that admitted at least one slot, even if some slots were skipped or the transport completes later.
  Fill spare slots with never-opened profiles in display-name order, with stable ID as a final tie-breaker.
- Major dialogs have per-dialog-type, per-setup position and size independent of workspace saves.
  **View → Reset Window Positions** recovers currently open app windows, keeps sessions running, and follows the save rules of each window's owner.

## Execution and evidence

- Use the project instructions and `audenv recommend test --project .` before tests.
  Run the task arguments below through the current `project-compact` route, retaining its log redirection and reporting the log path and executed test counts.
  Use `:app:swingAcceptanceTest` on a live desktop and keep a separate record of physical monitor acceptance.
- Reuse reviewed session admission, viewport resize suspension, and window ownership from `MainWindowFactory` and `SessionWorkspace`.
  Geometry code receives the live session bindings from the app and has no connector or MCP dependency.
- Keep file I/O off the EDT after startup initialization and keep Swing reads and mutations on the EDT.
  Use immutable snapshots across that boundary and discard late completions from a prior workspace or display generation.
- Keep persisted data limited to workspace metadata, source-qualified references in named profiles, and geometry.
  Route failures through `OperationDiagnostics` or the existing `configurationProblem` path so the user and application log get the same safe reason and recovery guidance.
- Verify the original entry points, add focused coverage for new behavior, and stage only task-owned files or hunks.
  Use the current ticket prefix at execution time.

## File map and order

In the task file lists, `app` means `app/src/main/java/cz/auderis/audatty/app`, `unit` means `app/src/test/java/cz/auderis/audatty/app`, and `swing` means `app/src/acceptanceTest/java/cz/auderis/audatty/app`.

| Task | Primary files | Depends on |
| --- | --- | --- |
| 1. Capture sizing | `app/TerminalCaptureDialog.java` | — |
| 2. Monitor setup and placement | `app/gui/shell/DisplaySetup.java`, `DisplaySetupMonitor.java`, `WindowPlacementSupport.java` | — |
| 3. Profile store and migration | `app/WorkspaceProfile.java`, `WorkspaceArrangement.java`, `WorkspaceProfiles.java`, `WorkspaceProfileMigration.java`, `ReviewedWorkspaceFile.java` | 2 |
| 4. Named mode and manager | `app/WorkspaceArrangementController.java`, `WorkspaceProfileManagerDialog.java`, `WorkspaceLayoutDialog.java`, `MainWindowFactory.java`, `SessionWorkspace.java`, `gui/shell/MainMenuFactory.java` | 2–3 |
| 5. Anonymous mode and startup | `app/AnonymousWorkspaceLayouts.java`, `WorkspaceArrangementController.java`, `MainWindowFactory.java`, `gui/shell/ApplicationOverviewPanel.java` | 3–4 |
| 6. Dialog placement and recovery | `app/DialogPlacementPreferences.java`, `SftpTransferDialog.java`, `TerminalCaptureDialog.java`, `MainWindowFactory.java`, `gui/shell/MainMenuFactory.java`, `gui/shell/MainWindowKeyBindings.java` | 1–2, 4–5 |
| 7. Integrated verification and documentation | `doc/adr/0026-session-workspace-and-windowing.md`, `doc/configuration/options.md`, Swing acceptance fixtures | 1–6 |

## Review focus

1. Windows moves a detached terminal during an unplug before the display settles, and the old setup must retain its pre-unplug bounds (Tasks 2 and 4).
2. A legacy layout has two roles for one connection and its name collides with a bookmark, and migration must preserve every role and any distinct workspace (Task 3).
3. An ordinary settings edit or shutdown happens in named mode, and the next launch must still restore the last anonymous layout and open zero SSH connections (Task 5).
4. A save is in progress during another monitor switch or a profile is removed by another instance, and later changes must remain pending without resurrecting the removed profile (Tasks 3 and 4).
5. A modal Capture dialog is off-screen and owns focus, and recovery must work without operating the main menu or sending a key to the terminal (Task 6).

### Task 1 — Fix Terminal Capture vertical resizing

**Files** — Modify `app/TerminalCaptureDialog.java` and `swing/TerminalCaptureAcceptanceTest.java`.
Keep `unit/TerminalCaptureOutputTest.java` as the output regression suite.

**Interface** — Preserve both existing `TerminalCaptureDialog.show` entry points, including the map-based capture entry point.

- [ ] Add `resizesThePreviewWithoutStretchingControls` in `TerminalCaptureAcceptanceTest` with cases for selection controls and warning rows present and absent.
  Increase the window height by 180 pixels and assert that the preview absorbs the increase within layout tolerance and the control, warning, and button strips retain their preferred heights.
  Shrink toward the minimum and assert that buttons and warnings remain reachable.
- [ ] Run `:app:swingAcceptanceTest --tests '*TerminalCaptureAcceptanceTest'` and confirm the new regression fails on layout geometry.
- [ ] Give Capture its own modal `JDialog` with compact controls and warnings, one expanding scroll pane, and a compact button bar.
  Preserve preview contents, selection modes, clipboard handling, export, and Cancel, Escape, and window close behavior.
  Set a usable minimum with the existing preferred preview size as the initial size.
- [ ] Run `:app:test --tests '*TerminalCaptureOutputTest'` and `:app:swingAcceptanceTest --tests '*TerminalCaptureAcceptanceTest'` from the docked and detached entry points.
- [ ] Commit the Capture fix independently.

### Task 2 — Establish monitor setup identity and reusable placement

**Files** — Add `app/gui/shell/DisplaySetup.java` and `DisplaySetupMonitor.java`.
Extend `app/gui/shell/WindowPlacementSupport.java` and `unit/gui/shell/WindowPlacementSupportTest.java`.
Add `unit/gui/shell/DisplaySetupMonitorTest.java`.

**Interfaces** — `DisplaySetup` is a value containing a canonical list of screen descriptors with logical bounds, pixel dimensions, scale, and primary flag.
`DisplaySetupMonitor` exposes `Optional<DisplaySetup> stableSetup()` and emits a previous/current pair for each accepted transition.
`WindowPlacementSupport` gains capture and restore entry points that receive the same screen snapshot, so outgoing bounds never get translated using incoming screen origins.
Keep its legacy entry points during this refactor.

- [ ] Add deterministic tests for device enumeration reorder, equally sized layouts with different monitor positions, primary and scale changes, negative origins, and unchanged setup while a window moves.
  Feed transient A → empty → B → B and A → B → A samples and verify that only a stable new setup emits a switch.
  Include an OS-driven window move during unstable sampling and assert that the previously accepted bounds remain available.
- [ ] Run `:app:test --tests '*DisplaySetupMonitorTest' --tests '*WindowPlacementSupportTest'` against the new expectations.
- [ ] Sample the screen list using public AWT APIs on a bounded Swing timer, with an extra sample on foreground or window-configuration changes.
  Start with a 250 ms sample interval and keep the clock and screen source injectable for tests.
  Build the key from the canonical screen descriptors and use current work areas for fitting, excluding transient taskbar insets and device enumeration order from the key.
  Keep device IDs out of the setup key and use stable screen descriptors to resolve the display inside an exact match.
- [ ] Accept a changed setup after two consecutive valid samples separated by a settling interval.
  Stage move and resize events until the next stable sample confirms that the window geometry still belongs to the outgoing setup.
  Suspend outgoing bounds updates while a different or incomplete sample is pending and suppress update callbacks during programmatic placement.
  Resume normal capture only after the restore settles.
  Preserve a recovery path for a transition that returns to the outgoing setup after the OS has already moved windows.
- [ ] Keep the monitor stopped after main-window disposal and leave the separate display-sleep and SSH wake lifecycles intact.
- [ ] Rerun the unit filters and `:app:swingAcceptanceTest --tests '*WindowPlacementAcceptanceTest'`.
  Confirm normal bounds survive maximize and restore on the existing path.
- [ ] Commit display sampling and placement support independently of the new workspace persistence.

### Task 3 — Persist unified profiles and migrate both legacy formats

**Files** — Add `app/WorkspaceProfile.java`, `WorkspaceArrangement.java`, `WorkspaceProfiles.java`, and `WorkspaceProfileMigration.java`.
Reuse `app/ReviewedWorkspaceFile.java`, `WorkspaceBookmarks.java`, `WorkspaceLayouts.java`, and `WorkspaceLayout.java`.
Add `unit/WorkspaceProfilesTest.java` and `unit/WorkspaceProfileMigrationTest.java`.

**Interfaces** — `WorkspaceProfile` owns ID, name, ordered `Slot` records with stable IDs, and optional arrangements with a last-saved fallback.
`WorkspaceArrangement` owns shell geometry and per-slot placement, with an independent shell value for anonymous startup.
`WorkspaceProfiles` provides `read()`, a review-checked `replace(expected, replacement)` and `delete(expected)`, plus `markOpened(UUID profileId)`.
Record recency separately from the revision checked by Save, Rename, and Delete so an MRU update cannot invalidate a geometry save.

- [ ] Test migration of bookmark-only and layout-only data, matching names with the same distinct source-qualified reference set, and matching names with different sets.
  Assert that two legacy roles on one connection survive, conflicting entries receive distinct visible names, and legacy files remain byte-for-byte unchanged.
  Test two instances, invalid legacy input, a failed atomic write, a second launch, and deletion of a migrated profile followed by another launch.
- [ ] Establish the new tests against the missing migration and store behavior using `:app:test --tests '*WorkspaceProfileMigrationTest' --tests '*WorkspaceProfilesTest'`.
- [ ] Create `workspace-profiles-v1.json` in the selected Audatty profile directory.
  Use strict, versioned, size-bounded JSON and encode the arrangement entries as records with explicit setup values.
  Preserve the existing slot bound of 32 and allow migration of up to 32 plus 32 legacy entries.
  Size the new document for migrated data and multiple setups, and report a storage-limit failure without evicting arrangements silently.
- [ ] On first use, migrate both sources under the new store lock and publish the whole document atomically.
  A same-name match with equal distinct connection sets becomes one profile with the layout's ordered slots.
  A name collision with different connection sets retains both profiles under distinct names.
  Treat the legacy arrangement as the initial fallback until a setup-specific save exists, since legacy files lack a setup descriptor.
  Treat an existing valid new document, including an empty one, as the migration completion marker.
- [ ] Check reviewed versions inside the lock before replacement or deletion, preserve unrelated profiles and MRU data, and reject attempts to update a concurrently removed entry.
  On unreadable data, report a safe recovery reason and preserve the source files and any prior valid new document.
- [ ] Rerun the new filters and `:app:test --tests '*WorkspaceBookmarksTest' --tests '*WorkspaceLayoutsTest'` to qualify rollback readers.
- [ ] Commit the store and migration without switching the existing menus yet.

### Task 4 — Wire named layouts and the Workspace Profiles manager

**Files** — Add `app/WorkspaceArrangementController.java` and `WorkspaceProfileManagerDialog.java`.
Modify `app/MainWindowFactory.java`, `SessionWorkspace.java`, `WorkspaceLayoutDialog.java`, and `gui/shell/MainMenuFactory.java`.
Add `unit/WorkspaceArrangementControllerTest.java` and `swing/WorkspaceProfileManagerAcceptanceTest.java`.
Update `swing/WorkspaceLayoutRestoreAcceptanceTest.java` and `swing/WorkspaceBookmarkReviewAcceptanceTest.java` for the unified flow.

**Interfaces** — The controller exposes `activate(WorkspaceProfile profile, DisplaySetup setup)`, `transition(DisplaySetup previous, DisplaySetup current)`, and `prepareSave()` returning an immutable save request with profile identity, reviewed revision and arrangement snapshots.
`finishSave(request, result)` acknowledges only the state represented by the request.
The manager invokes the same explicit open flow as every workspace entry point.

- [ ] Add controller tests for exact versus fallback selection on initial load, A → B → A with distinct edits, saving from B and reopening on A, and retaining a third saved setup.
  Assert that current bounds beat an older cached record for the active setup, failed writes preserve the cache, and a late save leaves newer edits pending.
  Verify that profile switch, reload, and active-profile deletion end the previous workspace's cache lifetime.
- [ ] Add Swing tests for save with and without a layout, reviewed open, rename preserving the stable ID, and confirmed deletion leaving live terminals and SSH profiles intact.
  Cover a cancelled or all-skipped open, and retain the existing tests for stale source references and live focus through partial restore.
  Use fake connectors to count connector admissions and confirm monitor-only transitions reuse exactly the admitted live sessions.
- [ ] Run `:app:test --tests '*WorkspaceArrangementControllerTest'` and `:app:swingAcceptanceTest --tests '*Workspace*AcceptanceTest'` to establish the regression expectations.
- [ ] Extract geometry capture and application from the current combined layout restore before wiring monitor transitions.
  Build the slot-to-live-session mapping from admitted sessions, keep draft, full-screen, and focus guards for reparenting, and keep live sessions with no matching slot accessible.
  Use the last stable outgoing snapshot during a monitor transition and preserve viewport resize suspension throughout each reparent operation.
- [ ] Replace the separate workspace commands under **View → Workspaces** with **Open Workspace…**, **Save Workspace…**, and **Manage Workspace Profiles…**.
  Let a new profile be saved with or without its current layout.
  For a loaded named layout, Save targets that profile and merges the active arrangement and cache into the reviewed revision.
  If a display transition is pending when Save is requested, wait for the stable setup and capture the applied destination geometry before preparing the write.
  Keep stored slots that were skipped or unavailable during restore when saving the arrangement.
- [ ] Run the focused unit and Swing filters again and verify the user-facing and log messages for a store failure and a concurrent change.
- [ ] Commit the unified named workspace workflow.

### Task 5 — Restore and autosave the anonymous layout and show recent profiles

**Files** — Add `app/AnonymousWorkspaceLayouts.java`.
Modify `app/WorkspaceArrangementController.java`, `MainWindowFactory.java`, and `gui/shell/ApplicationOverviewPanel.java`.
Extend `unit/WorkspaceArrangementControllerTest.java` and `swing/WindowPlacementAcceptanceTest.java`.
Add `unit/AnonymousWorkspaceLayoutsTest.java` and `swing/WorkspaceStartupAcceptanceTest.java`.

**Interfaces** — `AnonymousWorkspaceLayouts` provides `read()` and `save(DisplaySetup setup, WorkspaceArrangement.Shell arrangement)`.
`ApplicationOverviewPanel` accepts recent entries with stable profile IDs and an open callback.
The startup restore consumes the shell value and has no route to SSH admission.

- [ ] Add restart tests with exact and fallback anonymous setups, a fixture connection in the last named workspace, and an injected connector counter.
  Assert the restored geometry and chrome, zero SSH connection attempts, and an overview pane with its original three actions.
  Test zero, fewer than five, and more than five profiles, cancelled review, opening a recent entry, rename, and deletion.
- [ ] Add regression cases for app exit and a general settings write after moving a named workspace's windows.
  Assert that neither action updates the anonymous file or changes the anonymous arrangement used by the next process.
  Add an anonymous shutdown test that takes the last stable snapshot before window and session teardown.
- [ ] Run `:app:test --tests '*AnonymousWorkspaceLayoutsTest' --tests '*WorkspaceArrangementControllerTest'` and `:app:swingAcceptanceTest --tests '*WorkspaceStartupAcceptanceTest' --tests '*WindowPlacementAcceptanceTest'` to establish the regressions.
- [ ] Persist anonymous shell arrangements in a versioned `anonymous-workspace-layouts-v1.json` document, including the key of the most recent arrangement.
  Use the same monitor selection and window fitting rules as named layouts.
  Coalesce writes after stable geometry changes, flush the outgoing setup on switch, and flush the latest valid anonymous snapshot before shutdown destroys live windows.
  Keep live terminal placements in memory for the current run.
- [ ] Apply startup geometry after packing the main frame and before first display.
  Initialize the overview window's saved bounds for its next show.
  Seed missing anonymous data from existing `UiLayoutSettings` geometry and prevent subsequent general settings writes from copying named-mode geometry back to that startup fallback.
  Preserve unrelated connection-tree preferences and current settings read compatibility.
- [ ] Populate the recent list from explicit open outcomes and refresh it after a profile save, rename, or deletion.
  Route selections to the same reviewed open action as the manager.
- [ ] Rerun the focused filters and verify an anonymous storage failure leaves the application usable with readable placement and a safe diagnostic.
- [ ] Commit anonymous persistence and the startup list.

### Task 6 — Persist major dialog bounds and add Reset Window Positions

**Files** — Add `app/DialogPlacementPreferences.java`.
Modify `app/SftpTransferDialog.java`, `TerminalCaptureDialog.java`, `MainWindowFactory.java`, `gui/shell/MainMenuFactory.java`, and `gui/shell/MainWindowKeyBindings.java`.
Extend `unit/gui/shell/WindowPlacementSupportTest.java` and add `unit/DialogPlacementPreferencesTest.java` and `swing/WindowPositionRecoveryAcceptanceTest.java`.

**Interfaces** — Register a dialog with a stable type key and its owner before first display.
Use `SFTP` and `TERMINAL_CAPTURE` as the initial keys regardless of display title, connection, or workspace.
Use one reset action for the View menu and an app-scoped keyboard binding.

- [ ] Test exact per-type and per-setup restoration, no entry for the current setup, off-screen bounds on a known setup, and writes retaining entries for other setups.
  For concurrent SFTP dialogs on one setup, use the last completed user move or resize and verify that closing an untouched instance cannot overwrite it.
- [ ] Add a Swing acceptance test that deliberately moves the main frame, a detached terminal, and a modal Capture dialog off-screen.
  Trigger recovery via the menu with a visible frame and via the shortcut while the modal dialog owns focus.
  Verify reachable title bars, preserved sizes where possible, no terminal key transmission, and unchanged session and SFTP activity identity.
- [ ] Run `:app:test --tests '*DialogPlacementPreferencesTest' --tests '*WindowPlacementSupportTest'` and `:app:swingAcceptanceTest --tests '*WindowPositionRecoveryAcceptanceTest'` to establish the regressions.
- [ ] Use a separate versioned `dialog-placement-v1.json` store for the two managed dialog types.
  Restore fitted saved bounds after packing, or use the dialog's preferred size on the owner's display when the setup has no entry.
  Attach the SFTP hook around the existing pack/show/close lifecycle and leave transfer admission, queue ownership, and cleanup paths in place.
- [ ] Recover the main frame, detached terminal windows, open session overview, and managed visible dialogs.
  Exit terminal full screen through its existing path before recovering the source window.
  Restore normal bounds to a visible work area, shrink oversized windows, and keep dialogs reachable relative to their owners.
  Bind the shortcut once for Audatty-owned focused windows, including modal children and explicitly registered detached frames, using an unused chord verified against Swing and terminal shortcuts.
  Remove the binding when the owning app window is disposed.
- [ ] Record the recovered geometry using normal anonymous and dialog storage rules, and keep named recovery changes in memory until explicit Save.
  Assert other setup entries are untouched.
- [ ] Rerun the focused filters plus `:app:swingAcceptanceTest --tests '*TerminalCaptureAcceptanceTest' --tests '*SftpPaneAcceptanceTest'`.
- [ ] Commit dialog placement and recovery.

### Task 7 — Confirm desktop behavior, rollback boundaries, and documentation

**Files** — Update `doc/adr/0026-session-workspace-and-windowing.md` and `doc/configuration/options.md`.
Use the migrated-profile, startup, workspace restore, dialog, and window placement acceptance fixtures above.

- [ ] Run `:app:test :settings:test` and run the workspace, window placement, window recovery, Terminal Capture, and SFTP Swing acceptance classes on a real desktop.
  Inspect XML results for executed cases and retain the reports.
- [ ] Perform A → B → A with a real dock or equivalent display change and a mixed-DPI setup.
  Adjust main and detached windows docked, undock, adjust the laptop arrangement, and redock to verify the original edited geometry returns from memory.
  Press **Save**, restart, and explicitly open the profile on both setups to verify both arrangements.
  Repeat without saving and confirm the durable named records remain unchanged.
- [ ] Start with saved anonymous geometry and a pre-existing connection profile, verify automatic layout restore and zero connector attempts, and exercise reset with an off-screen modal dialog.
  Reopen SFTP and Terminal Capture on both setups and confirm each remembers its own bounds.
- [ ] Document profile management, startup behavior, explicit versus anonymous saves, monitor switch precedence, dialog scope, and the recovery command.
  Record the tested monitor configurations, test counts, and any unverified platform behavior with the delivery evidence.
- [ ] Stop before release if docking corrupts the outgoing arrangement, startup can initiate a connection, migration loses a slot, or the reset shortcut fails while a modal owns focus.
  Task 1 can ship on its own, and Task 2 leaves the legacy UI functional.
  For rollback of the unified workflow, use the retained legacy files with the old build and keep the new store available for recovery of edits made after migration.
  The old build reads its original stores, so newer workspace edits remain in the new store until the unified workflow is available again.
- [ ] Commit the documentation and any task-owned acceptance adjustments.
