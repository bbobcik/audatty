# Per-Display Terminal Appearance Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal** — Save terminal Appearance snapshots per physical Windows display and apply the effective snapshot when a live terminal changes displays.

**Architecture** — Settings own the persisted snapshots and scope-first lookup. The desktop layer identifies and selects the display for a terminal pane, applies only the visual preferences, and supplies the same reference-display information to the existing Appearance editors.

**Tech Stack** — Java 25, Swing, existing JNA, Jackson settings JSON, Gradle, JUnit Jupiter, AssertJ.

**Spec** — [Per-display terminal appearance](../specs/2026-11-18-per-display-appearance-design.md), approved at `9ea058c`.

## Global Constraints

- The first release supports per-display terminal Appearance on Windows at the existing application, group, saved connection, and imported connection scopes.
- Other platforms continue to use ordinary Appearance settings and preserve any saved display profiles when writing settings.
- At a scope with a matching display snapshot, use its captured visual values for that scope.
- At scopes without a match, use their ordinary explicit values and inherit blanks as usual.
- Measure the visible terminal pane in Swing's logical desktop coordinates and select the display with the greatest intersection area in that coordinate space.
- The same session, transport, and terminal buffers remain in use.
- Presentation Mode and auxiliary windows keep their own appearance rules.
- Source-owned configuration stays read-only and imported-connection entries use Audatty's local overlay.
- Use headless tests or isolated displays for automated checks.
- Work in the current checkout and scope every commit to its task.
  Check for overlapping changes before editing `DesktopConnectionBindings.java` or `doc/configuration/options.md`.
  The unrelated tag changes in the checkout at planning time belong to their own work.
- Retrieve project context and route recommendations through AudEnv before development commands.
  In the commands below, use the recommended compact wrapper to retain full output.
  Use the configured isolated Windows desktop runner for `swingAcceptanceTest`.
  The task and test filters below are the selection contract regardless of runner.

## Review Focus

1. Reconnecting the same monitor with a changed display number or primary designation keeps the same profile when identity is verifiable (Task 3).
2. Two identical models or a mirrored output do not borrow each other's profiles (Task 3).
3. A saved no-tint value stays clear after an ancestor adds a tint (Tasks 1–2).
4. An open editor keeps its candidate attached to the original display during a move and rejects a stale settings save (Task 5).
5. A hidden or retired terminal with a queued move cannot apply stale geometry, and a Presentation mirror retains its ordinary appearance when its source moves (Task 4).

## Files and Ownership

Paths below use these repository-relative directories.

| Directory | Responsibility |
| --- | --- |
| `settings/src/main/java/cz/auderis/audatty/settings` | Local data, scope identity, and scope-first resolution |
| `settings/src/test/java/cz/auderis/audatty/settings` | JSON compatibility and pure resolver tests |
| `app/src/main/java/cz/auderis/audatty/app/gui/shell` | Windows display inventory and logical overlap selection |
| `app/src/main/java/cz/auderis/audatty/app/gui/config` | Shared dialog, Appearance controls, and parent drafts |
| `app/src/main/java/cz/auderis/audatty/app` | Composition, settings publication, and live session observation |
| `app/src/test/java/cz/auderis/audatty/app` | Headless desktop logic tests |
| `app/src/acceptanceTest/java/cz/auderis/audatty/app` | Isolated Windows acceptance through the application |

Tasks 1 and 2 form the data path.
Task 3 can be reviewed independently once `DisplayAppearanceProfile.DisplayId` exists.
Task 4 joins resolution and display observation before Task 5 exposes editing.

---

### Task 1 — Store complete visual snapshots at stable scopes

**Files.** Create `settings/.../DisplayAppearanceSnapshot.java` and `DisplayAppearanceProfile.java`.
Modify `ConfigurationTree.java`, `VirtualServerOverlay.java`, `GroupEdits.java`, and `app/.../gui/connection/ConnectionTreeSnapshot.java`.
Add `DisplayAppearanceProfilesTest.java` to the settings tests and `gui/connection/DisplayAppearanceOverlayTest.java` to the app tests.

**Interfaces.**

- `static DisplayAppearanceSnapshot capture(TerminalPreferences effective, boolean applicationScope)` on `DisplayAppearanceSnapshot(TerminalVisualPreferences visual, Integer padding)`.
- `TerminalPreferences DisplayAppearanceSnapshot.applyTo(TerminalPreferences base)`
- `DisplayAppearanceProfile(DisplayId display, String label, DisplayAppearanceSnapshot appearance)` with nested `DisplayId(String value)`.
- `DisplayAppearanceProfile.Scope(Kind kind, String sourceId, String targetId)` with factories `application()`, `group(GroupIdentity)`, `connection(EffectiveConnectionExplanation.ProfileIdentity)` and `imported(String sourceId, String overlayKey)`, each returning `Scope`.
- `DisplayAppearanceProfile.Scoped(Scope scope, List<DisplayAppearanceProfile> profiles)` for the `ConfigurationTree` list.
- `List<DisplayAppearanceProfile> ConfigurationTree.displayAppearanceProfiles(Scope scope)` and `ConfigurationTree withDisplayAppearanceProfiles(Scope scope, List<DisplayAppearanceProfile> profiles)`.

- [ ] Add baseline tests `visualEditKeepsInputAndTimeout` in `TerminalPreferencesTest` and `rebuildingOverlayKeepsInputSequences` in `DisplayAppearanceOverlayTest`.
  Assert equality with the original paste policy, shell timeout, and overlay sequence entries.
- [ ] Extract the visual copy into `DisplayAppearanceSnapshot` and update imported-overlay rebuilding to carry local metadata through one path.
  Run the baseline tests before enabling storage.
- [ ] Add `roundTripsOldAndNewSettings`, `preservesExplicitNoTintAndFontFace`, and `retainsSnapshotsThroughUnrelatedEdits`.
  Assert that old JSON yields empty rows, two displays and two scopes survive JSON save/reload, and a snapshot with no tint clears a tinted base.
  Assert that a captured regular face clears an inherited face where appropriate and that only an application snapshot captures padding.
  Exercise import-overlay replacement, ordinary profile edits, and group moves.
  Deleting a local profile or group removes its own rows and leaves all surviving scopes intact.
- [ ] Run `gradlew.bat :settings:test --tests '*DisplayAppearanceProfilesTest' :app:test --tests '*DisplayAppearanceOverlayTest'`.
  Expect compile failure for the new types or assertions failing against the old representation.
- [ ] Implement the storage and copy rules.
  Store application and internal-scope rows in `List<Scoped> displayAppearances` on `ConfigurationTree` and imported rows in `List<DisplayAppearanceProfile> displayAppearances` on the matching `VirtualServerOverlay`.
  Reuse the canonical overlay source and host-pattern key from `ConnectionTreeSnapshot`, including aliases sharing that overlay.
  Backfill absent fields with empty lists, carry the lists through every constructor/copy path, and keep the existing settings format readable.
  Validate one row per display and scope.
  Capture font family, face and size, theme, cursor style, rendering, border and tint values, plus padding at application scope.
  Keep nullable colors in a complete snapshot and use explicit application-scope presence for padding.
  Reuse the current `TerminalPreferences` validation for visual values.
- [ ] Run `gradlew.bat :settings:test :app:test --tests '*DisplayAppearanceOverlayTest' --tests '*FileInventorySourcesTest'`.
  Expect the new JSON, configuration editing, and overlay tests to pass.
- [ ] Commit as `ATY-25 Persist per-display appearance snapshots`.

### Task 2 — Resolve terminal appearance scope first

**Files.** Create `settings/.../DisplayAppearanceResolver.java` and `DisplayAppearanceResolverTest.java`.
Reuse `InheritableTerminalPreferences.applyTo` and its field provenance callback.
Keep `EffectiveConnectionSettings` as the existing connection-policy entry point.

**Interfaces.**

- `DisplayAppearanceResolver.Layer(Scope scope, InheritableTerminalPreferences regular)`
- `DisplayAppearanceResolver.Result(TerminalPreferences preferences, List<Scope> contributingDisplayScopes)`
- `Result resolve(TerminalPreferences application, ConfigurationTree tree, List<Layer> layers, Optional<DisplayId> display)`.
  Layers are ordered from root group to the edited group or connection.
  Pass an empty list to resolve at application scope.

- [ ] Add `usesScopeFirst`, `keepsCompleteSnapshot`, `resolvesThroughEditedGroup`, and `fallsBackToOrdinarySettings` in `DisplayAppearanceResolverTest`.
  Assert that application monitor size 22 produces 22 for an inheriting connection and 16 for a connection with ordinary size 16.
  Assert that a matching 24 pt connection snapshot wins over both and removal returns 16.
  Include two ancestor groups, explicit family with no face, application padding, a frozen descendant snapshot after an ancestor change, and an explicit no-tint snapshot after an ancestor adds a tint.
  Assert that a snapshot at a group excludes connection values and that absent identity produces the same preferences as ordinary inheritance.
  Assert display provenance vanishes for fields overridden by a later ordinary layer.
  Use `assertThat(result.preferences().fontSize()).isEqualTo(expectedSize)` and compare the full fallback preferences with ordinary inheritance.
- [ ] Run `gradlew.bat :settings:test --tests '*DisplayAppearanceResolverTest'` and confirm the intended red result.
- [ ] Implement `resolve`.
  Apply the ordinary application values and any matching application snapshot, then each ordinary layer and its matching snapshot.
  Reuse inherited font-family/face behavior and the ordinary callback to remove superseded contributing display fields.
  Keep results for paste policy, scrollback, parser, shell timeout, and other nonvisual values identical to the ordinary path.
- [ ] Run `gradlew.bat :settings:test --tests '*DisplayAppearanceResolverTest' --tests '*EffectiveConnectionSettingsTest' --tests '*TerminalPreferencesTest'`.
  Expect all inheritance and fallback assertions to pass.
- [ ] Commit as `ATY-25 Resolve terminal appearance per display and scope`.

### Task 3 — Identify and select individual Windows displays

**Files.** Create `app/.../gui/shell/WindowsDisplayInventory.java`, `DisplayObservation.java`, and `DisplaySelection.java`.
Add `app/src/test/.../gui/shell/WindowsDisplayInventoryTest.java` and `DisplaySelectionTest.java`.
Use the existing `DisplaySetup` solely as a geometry source or change signal.

**Interfaces.**

- `DisplayObservation(String screenKey, Rectangle logicalBounds, String label, int pixelWidth, int pixelHeight, double scaleX, double scaleY, Optional<Dimension> physicalMillimetres, Optional<DisplayId> identity)`.
  Copy mutable geometry values defensively.
  `screenKey` is a temporary key for overlap ties only.
- `List<DisplayObservation> WindowsDisplayInventory.sample()` with an injectable native inventory boundary for tests.
- `Optional<DisplayObservation> DisplaySelection.select(Rectangle visiblePane, List<DisplayObservation> displays, Optional<String> previousScreenKey)`.

- [ ] Add parameterized `selectsGreatestLogicalOverlap` cases for negative monitor origins, equal logical overlap with retained previous display, three displays with a 40/35/25 percent split, and a window outside all screens.
  Use a 60/40 logical split at 100/150 percent and assert the 60 percent display wins.
  An identifiable neighbor must never replace an unidentifiable geometric winner.
- [ ] Add `keepsVerifiedIdentityAcrossRenumbering`, `distinguishesIdenticalMonitorModels`, `leavesAmbiguousOrUnavailableIdentityEmpty`, and `retriesInsufficientBuffer` at the native boundary.
  Assert a verified device identity keeps its key across renumbering, distinct device instances never share a key, and ambiguous matches leave identity empty.
- [ ] Run `gradlew.bat :app:test --tests '*WindowsDisplayInventoryTest' --tests '*DisplaySelectionTest'` and confirm the intended red result.
- [ ] Implement selection by logical intersection area with a `long` area comparison and a deterministic tie break.
  Implement read-only inventory using the existing JNA dependency.
  Query active Windows paths, get source GDI names and target monitor device paths with `DisplayConfigGetDeviceInfo`, and correlate the current sources to AWT screens through the verified geometry and display mode.
  Validate that the shipped Windows JDK computes origins and dimensions as expected on the target hardware.
  Reject joins with multiple candidates, cloned targets, or inconsistent snapshots.
  Retry an insufficient buffer within a bounded native query and emit a typed, recoverable reason on degradation.
  Use an opaque key derived from the verified Windows target identity.
  Validate persistence across docks and connector changes before treating a monitor path as a stable identity in those cases.
  A unique verified physical identifier can recover a changed device path; name, geometry and a product code alone cannot.
  Leave physical dimensions absent when the provider cannot verify them.
  Run native sampling away from the EDT and keep the selection logic pure.
  [Windows active display paths](https://learn.microsoft.com/en-us/windows/win32/api/winuser/nf-winuser-querydisplayconfig), [Windows source names](https://learn.microsoft.com/en-us/windows/win32/api/wingdi/ns-wingdi-displayconfig_source_device_name), [Windows target names](https://learn.microsoft.com/en-us/windows/win32/api/wingdi/ns-wingdi-displayconfig_target_device_name), [OpenJDK Windows bounds](https://github.com/openjdk/jdk25u/blob/master/src/java.desktop/windows/native/libawt/windows/awt_Win32GraphicsConfig.cpp)
- [ ] Rerun both headless suites and record a read-only Windows inventory check using the bundled JDK.
  Confirm the provider does not load on another platform and delivers a usable ordinary fallback for an unavailable Windows inventory.
  Leave multi-monitor hardware evidence for the final gate.
- [ ] Commit as `ATY-25 Identify individual Windows displays for terminal appearance`.

### Task 4 — Apply appearance when the terminal changes hosts or displays

**Files.** Create `app/.../DesktopTerminalDisplayAppearance.java`; modify `MainWindowFactory.java`, `DesktopSessionControls.java`, `DesktopSessionLifecycle.java`, `gui/session/ConnectionTreeLookup.java`, `gui/config/TerminalPreferenceMapper.java`, and `gui/presentation/PresentationWindow.java`.
Add `app/src/test/.../DesktopTerminalDisplayAppearanceTest.java` and `app/src/acceptanceTest/.../DisplayAppearanceMoveAcceptanceTest.java`.
Keep observation out of `TerminalPanel` and the SSH layer.

**Interfaces.**

- `List<DisplayAppearanceResolver.Layer> ConnectionTreeLookup.appearanceLayers(ServerNode server)` and `List<DisplayAppearanceResolver.Layer> ConnectionTreeLookup.appearanceLayers(GroupNode group)` through that group.
- `void DesktopTerminalDisplayAppearance.track(ActiveSessionNode session)`, `void untrack(ActiveSessionNode session)`, and `void refresh()`.
- `AutoCloseable DesktopTerminalDisplayAppearance.watchDisplay(Component reference, Consumer<Optional<DisplayObservation>> changed)`.
  Deliver the current observation on registration and subsequent changes on the EDT.
  Closing the returned registration ends callbacks.
- `TerminalPanelPreferences TerminalPreferenceMapper.visuals(TerminalPreferences source, TerminalPanelPreferences current)`.
  Preserve the current paste policy and any nonvisual state when applying visuals.

- [ ] Test the existing visual-only application behavior and Presentation mirror preferences before adding the monitor change callback.
  Extract the visual mapper, leave attention and shell-timeout refresh on the ordinary settings-save path, and verify the ordinary behavior still passes.
- [ ] Add `rechecksOnHostChangeAndIgnoresRetiredSession` with an injected inventory and controlled event queue.
  Assert repeated events for the same effective display induce one application, a hidden or retired pane discards a stale callback, and showing it again starts a fresh measurement if still live.
  In the Swing fixture give two logical display regions 14 and 22 pt, move the workspace window, detach, dock, enter full screen and exit.
  Assert each visible pane follows its own region, the same SSH transport and screen remain mounted, the PTY uses the resized viewport, and the Presentation mirror keeps its pre-feature styling.
- [ ] Run `gradlew.bat :app:test --tests '*DesktopTerminalDisplayAppearanceTest'` and `:app:swingAcceptanceTest --tests '*DisplayAppearanceMoveAcceptanceTest'` on an isolated Windows display.
  Expect failures in the monitor-driven cases before wiring the feature.
- [ ] Implement launch and reparent observation using session registration and retirement with Swing hierarchy, visibility and bounds events.
  Measure the pane's visible rectangle in logical screen coordinates on the EDT, observe new display inventories independently of topology-dependent placement, and coalesce pending events.
  Apply only newer results to a showing pane in its current host.
  Use ordinary resolved appearance for Presentation Mode even when opening the mirror after the source switches displays.
  Keep the existing viewport resize and SSH size-notification path.
  Reuse the same display observer for the editor's terminal-pane or workspace reference.
- [ ] Rerun the focused unit and Swing suites, with `SessionAppearanceAcceptanceTest` and `MainWindowDisplaySetupAcceptanceTest` in the same isolated run.
  Expect all results to pass and the session to stay connected across display and host changes.
- [ ] Commit as `ATY-25 Follow the terminal display for live appearance`.

### Task 5 — Edit snapshots from each Appearance scope

**Files.** Create `app/.../gui/config/DisplayAppearanceDialog.java` and `DisplayAppearanceDraft.java`.
Modify `ApplicationPreferencesView.java`, `ApplicationPreferencesSession.java`, `PreferencesDialog.java`, `TerminalVisualConfigurationTab.java`, `MainWindowConfigurationPanelFactory.java`, `MainWindowConfigurationController.java`, `SwitchingConfigurationTabModel.java`, and `ConfigurationDraft.java` in that package.
Wire `DesktopSettings.java`, `ConnectionConfigurationDesktop.java`, `DesktopConnectionBindings.java` and `MainWindowFactory.java` as needed for the existing save and reference-pane paths.
Add `app/src/test/.../gui/config/DisplayAppearanceDraftTest.java` and `app/src/acceptanceTest/.../DisplayAppearanceDialogAcceptanceTest.java`.
Update `doc/configuration/options.md` in the same task.

**Interfaces.**

- `DisplayAppearanceDraft(List<DisplayAppearanceProfile> profiles)`, `List<DisplayAppearanceProfile> profiles()`, `void saveCurrent(DisplayId editingDisplay, DisplayId currentDisplay, String label, DisplayAppearanceSnapshot snapshot)`, and `void remove(DisplayId selected)`.
  Reject a mismatched display identity before mutating the draft.
- `DisplayAppearanceDialog.ReferenceDisplay` is a callback with `AutoCloseable watch(Consumer<Optional<DisplayObservation>> changed)`.
- `void DisplayAppearanceDialog.show(Window owner, DisplayAppearanceDraft draft, ReferenceDisplay referenceDisplay, Function<DisplayId, DisplayAppearanceResolver.Result> seed)`.
  Stage updates in the parent draft.
  On close, dispose the observer and keep the persisted settings untouched until the parent save.

- [ ] Add parameterized draft tests for create, replace, multiple displays, removal, invalid values, and switching displays with a candidate already edited.
  Assert a draft started for display A cannot be written to display B just because the pane moved.
  Add Swing acceptance cases for application, nested group, saved profile, and imported overlay.
  Assert the current marker follows reference geometry independently of selection, the display summary remains with no row, unknown identity prevents capture, offline rows can be removed, and Cancel discards staged changes.
  Simulate a concurrent settings edit between opening and committing and assert the ordinary stale-edit diagnostic and unchanged persisted rows.
- [ ] Run `gradlew.bat :app:test --tests '*DisplayAppearanceDraftTest'` and the isolated Windows `:app:swingAcceptanceTest --tests '*DisplayAppearanceDialogAcceptanceTest'`.
  Expect absent dialog/draft behavior before implementation.
- [ ] Extract the reusable visual controls from the existing Appearance forms before adding the dialog.
  Preserve the current validation and styling of the ordinary editors.
  Reuse the controls for a display-only candidate from the scope-specific resolver.
- [ ] Add **Display Appearance…** on Windows, with the scoped table, prominent **Current display** icon and accessible label, read-only reference-display details, and the approved actions.
  Keep temporary changes associated with the starting display and reflect the live reference separately.
  Show the contributing ancestor scopes or ordinary appearance when there is no local row.
  Permit offline removal and let the parent own persistence, rollback, and stale-edit handling.
  Track display rows in draft dirtiness and avoid a second persistence path from the child dialog.
  In `DesktopSettings.savePreferences`, merge just the application-scope rows into the latest candidate tree so the existing `currentTree` replacement preserves them and unrelated accepted changes.
  Compare the scoped row baseline on group/profile/overlay commit, then write those rows to the same tree transaction as ordinary fields.
  On successful publication, refresh live visuals from the committed settings.
- [ ] Document scope-first examples, **Save current**, display selection, and recovery when identity is unavailable.
- [ ] Rerun both targeted suites with `TerminalVisualPreferencesAcceptanceTest`, `ConfigurationDraftAcceptanceTest` and `PreferencesDialogTest` selected through their appropriate runners.
  Verify the display-provider degradation reason is available in the dialog and app log.
- [ ] Commit as `ATY-25 Add Windows display appearance editors`.

### Final verification and rollback boundary

- [ ] Run `gradlew.bat :settings:test :app:test :support:test-utils:architectureTest`.
  Run the named affected Swing suites on an isolated Windows desktop and verify the relevant diagnostics.
- [ ] Run a focused hardware session on Windows with two displays at different scales.
  Move a live docked or detached terminal across the boundary in both directions.
  Disconnect and reconnect the external display, change its primary designation, and check the same saved profile follows when identity verifies.
  Confirm two identical models receive distinct entries, or correctly fall back if their identity is ambiguous.
  Verify normal/maximized and full-screen terminal hosts and record the screenshot or observed size, selected display, and surviving transport.
  If the hardware cannot exercise a case, record it as unverified and carry it into acceptance.
- [ ] Inspect each commit and `git diff --check`.
  Record the configuration round-trip results and the exact hardware cases checked.
  The rollback unit is the five feature commits, preserving unrelated checkout work.
  Before launching an older build on settings that contain display rows, back up the settings file because an older writer may drop a field it does not know.
