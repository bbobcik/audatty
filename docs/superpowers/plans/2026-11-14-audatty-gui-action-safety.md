# Audatty GUI Action Safety Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make Close, Remove, Transfer, Save, Replay, and Replace act on the target the operator reviewed and preserve their work through cancellation or failure.

**Architecture:** Profile edits produce one validated settings candidate, and existing desktop controllers own publication and transport cleanup.
SFTP and replay keep reviewed operation inputs separate from editable fields and obtain authorization through the existing boundaries.

**Tech Stack:** Java 25, Swing, FlatLaf, MigLayout, current Corusco bindings, Gradle, JUnit Jupiter, AssertJ.

**Spec:** [Workspace delivery plan](2026-11-14-audatty-gui-workspace.md#delivery-order-and-verification), Audit Audatty GUI usability, [configuration tab transaction contract](../../../doc/adr/0019-modular-configuration-sources-and-tabs.md), and [SFTP transport boundary](../../../doc/adr/0012-phase-5-network-power-features.md).

## Global Constraints

- Follow the workspace plan's Global Constraints and verified test routes.
- Keep one local commit per task and use the assigned `ATY-…` ticket prefix.
- Use disposable settings and simulated SSH/SFTP for desktop gates.
- Start with the current production handlers and app tests rather than assuming the audit fixture is a production API.
- Preserve source ownership, authentication and host-key review, runtime target guards, transfer overwrite and cancellation semantics, and supported settings.

## Review Focus

1. S1 tests cancellation, settings write failure, and one transport cleanup when the confirmed profile owns running sessions.
2. S2 tests an old directory load or drag finishing after the displayed path changes.
3. S3 tests a valid Connection draft alongside invalid Authentication or a failed write, with committed state and drafts checked separately.
4. S5 tests cancelling before or after parameter expansion and a reviewed target reconnecting during Replay.
5. S6 tests a bookmark changed between preview and commit, with the newer version still readable.

---

## Delivery

All six tasks are P0.
Land S1 before workspace Task 1, and pair S3 and S4 in the same verified release.
S2 can run independently.
S1, S3, S5, and S6 touch `MainWindowFactory`; integrate those entry-point changes in that order.
The Windows probe reproduced U01, U02, U03, U04, U09, and U16 on `f7b0264`.
Record a passing repro for each before changing menu locations.

### S1 — Close the session and review profile removal once (U01)

**Files**

- Modify `app/src/main/java/cz/auderis/audatty/app/MainWindowFactory.java` at `deleteSelectedNode`, `closeSelectedSession`, `closeSession`, `retireSession`, and session admission.
- Modify `app/src/main/java/cz/auderis/audatty/app/ActiveSessionNode.java`, `app/src/main/java/cz/auderis/audatty/app/ConnectionTreeCellRenderer.java`, and `app/src/main/java/cz/auderis/audatty/app/SwingSessionLifecycleDelegate.java`.
- Modify `app/src/main/java/cz/auderis/audatty/app/gui/shell/ConnectionManagerToolbarPanel.java` for the corrected actions.
- Modify `settings/src/main/java/cz/auderis/audatty/settings/GroupEdits.java` and `settings/src/main/java/cz/auderis/audatty/settings/OrganizationSettings.java`.
- Create `app/src/acceptanceTest/java/cz/auderis/audatty/app/SessionRemovalAcceptanceTest.java`.
- Extend `settings/src/test/java/cz/auderis/audatty/settings/GroupEditsTest.java`.

**Interfaces**

- `boolean MainWindowFactory.requestCloseSession(JFrame frame, ActiveSessionNode session)` owns the local confirmation.
- `CompletionStage<Void> MainWindowFactory.closeSession(ActiveSessionNode session)` starts or returns the existing retirement.
- `boolean ActiveSessionNode.isRetiring()` keeps a closing or failed-retirement row browse-only.
- `static ConfigurationTree GroupEdits.removeProfile(ConfigurationTree tree, ProfileIdentity profile)` builds a candidate and drops only that profile’s memberships.

- [ ] **Add regression cases.** In `shouldRetireAnAcceptedLiveSessionExactlyOnce`, close one of two fixture sessions and assert `assertThat(closeCount(targetId)).isEqualTo(1)` and `assertThat(closeCount(otherId)).isZero()`.
  Assert the closing row is visible while the fake transport is blocked and absent after successful cleanup.
  In `shouldPreserveAProfileAndItsSessionsWhenRemovalCannotCommit`, parameterize Cancel, changed live set during review, and settings write failure.
  Assert `assertThat(closeCalls()).isEmpty()` and `assertThat(savedSettingsBytes()).isEqualTo(originalBytes)`.
  In `shouldReviewAllAffectedSessionsBeforeRemovingAProfile`, assert one confirmation lists both fixture instances and two successful retirements follow a successful write.
- [ ] **Run the red checks.** Run `:app:swingAcceptanceTest --tests SessionRemovalAcceptanceTest` and `:settings:test --tests GroupEditsTest`.
  The audit baseline drops a live row without retirement and can start cleanup before cancellation of profile removal.
- [ ] **Unify session retirement.** Keep `Close Session…` on the existing lifecycle path and disable generic profile removal on live rows.
  Expose Close Session on the toolbar for a live row and label the profile-only action `Remove Profile…`.
  Revoke input and MCP addressability at retirement start, keep the closing session identified, and emit a safe failure and recovery if cleanup fails.
  Keep admission and action resolution from targeting a closing session.
- [ ] **Commit reviewed profile removal once.** Capture the owned profile and its affected live IDs before confirmation, default to Cancel, and revalidate both after the prompt.
  Reject new open or reconnect requests for that profile while its removal write is pending.
  Use `commitConnectionEdit` to persist before retiring captured sessions and publishing the tree change.
  Remove the profile from editable configuration after the write and keep the retiring sessions visible under a runtime-only closing group.
  The closing group participates in neither settings reconstruction nor profile publication.
  Group removal keeps its existing child-move behavior.
- [ ] **Run the green checks.** Run the red-check commands and `:app:test --tests AppMcpLifecycleAuthorityTest --tests TerminalSessionCoordinatorTest`.
  Expect zero failures or skips and verify cleanup failure leaves the instance identifiable and reported in UI and log.
- [ ] **Commit** `$ticket Route closure and profile removal through reviewed lifecycle actions`.

### S2 — Bind SFTP transfer eligibility to the visible directory and row (U04 and SFTP part of U15)

**Files**

- Create `app/src/main/java/cz/auderis/audatty/app/SftpPaneState.java` for directory readiness and list generation.
- Modify `app/src/main/java/cz/auderis/audatty/app/SftpTransferDialog.java`, `app/src/main/java/cz/auderis/audatty/app/SftpDownloadDrag.java`, and `app/src/main/java/cz/auderis/audatty/app/ConnectionInfoPanel.java`.
- Create `app/src/acceptanceTest/java/cz/auderis/audatty/app/SftpPaneAcceptanceTest.java`.
- Extend `app/src/test/java/cz/auderis/audatty/app/SftpTransferDialogTest.java`.

**Interfaces**

- `SftpPaneState<P,E>` provides `long begin(String requestedPath)`, `void invalidate()`, `boolean complete(long generation, P resolvedPath, List<E> entries)`, `boolean fail(long generation)`, and `Optional<Listing<P,E>> current()`.
- `Listing<P,E>(long generation, P resolvedPath, List<E> entries)` uses `Path` for local and `String` for remote.
- `SftpTransferDialog.TransferRequest(Path localFile, String remoteFile, boolean overwrite, long localGeneration, long remoteGeneration)` binds the request before dispatch.

- [ ] **Add a path and target regression.** In `shouldSubmitOnlyFilesFromTheListedDirectories`, load `local-first`, select `audit-local.txt`, and edit the path to `local-second`.
  Assert `assertThat(uploadAction.isEnabled()).isFalse()` and `assertThat(transferCalls()).isEmpty()` before refreshing and selecting in the second directory.
  Afterwards assert the service sees `localSecond.resolve("audit-local.txt")` and `"/incoming/audit-local.txt"`.
- [ ] **Pin stale and keyboard behavior.** In `shouldDiscardObsoleteLoadsAndDrops`, complete two load generations in reverse and attempt a drop after its original directory changes.
  Assert only the current listing is published and `assertThat(transferCalls()).isEmpty()` after the stale drop.
  In `shouldExposeOnlyCurrentRowActions`, exercise empty, invalid, loading, directory, file, and busy states, and verify Enter, double-click, and Open use the same directory action.
- [ ] **Run the red checks.** Run `:app:swingAcceptanceTest --tests SftpPaneAcceptanceTest` and `:app:test --tests SftpTransferDialogTest`.
  Expect the stale transfer or enabled-state regression to fail on the baseline.
- [ ] **Use one eligibility path.** Invalidate the pane and selection on path edits and ignore stale worker completions.
  Enable transfer only when both resolved panes are ready, the selected source is a file from its current listing, and the dialog is idle.
  Use the same eligibility and request snapshot at button activation and drag start/drop, retaining the JVM-local drag token.
  Display the exact source filename and destination, keep overwrite off by default, and bind the visible overwrite decision at dispatch.
  Capture an overwrite confirmation for the exact displayed source and destination and recheck both listing generations after review.
- [ ] **Make pane actions reachable.** Put each growable, labelled path on its own row with nearby navigation controls.
  Add shared Enter, double-click, and local row-menu Open actions for directories and a visible, focusable `Connection Details…` button.
  Escape closes an idle dialog and keeps the existing cancel path for a running transfer.
  Keep SFTP list and transfer work off the EDT.
- [ ] **Run the green checks.** Re-run both checks plus `:app:test --tests SftpReviewedDirectoryTest`.
  Inspect default and narrow sizes at 125% scaling, verify the full path is horizontally navigable, and inspect exact download/upload arguments and overwrite flags.
- [ ] **Commit** `$ticket Bind SFTP actions to the current panes and selected file`.

### S3 — Save or revert the whole profile or group draft (U02)

**Files**

- Modify `app/src/main/java/cz/auderis/audatty/app/config/ConfigurationEditorPanel.java` and `app/src/main/java/cz/auderis/audatty/app/config/ConfigurationTabModel.java`.
- Create `app/src/main/java/cz/auderis/audatty/app/gui/config/ConfigurationDraft.java`.
- Modify `app/src/main/java/cz/auderis/audatty/app/gui/config/SwitchingConfigurationTabModel.java`, `app/src/main/java/cz/auderis/audatty/app/gui/config/MainWindowConfigurationPanelFactory.java`, and `app/src/main/java/cz/auderis/audatty/app/gui/config/MainWindowConfigurationController.java`.
- Modify `app/src/main/java/cz/auderis/audatty/app/MainWindowFactory.java` at editor capture, navigation, and publication.
- Create `app/src/acceptanceTest/java/cz/auderis/audatty/app/ConfigurationDraftAcceptanceTest.java`.
- Update the controller fixture in `app/src/acceptanceTest/java/cz/auderis/audatty/app/gui/config/EffectiveSettingsAcceptanceTest.java`.

**Interfaces**

- `ConfigurationDraft.Profile(SavedServerProfile value)` and `ConfigurationDraft.Group(String name, InheritableAuthenticationSettings authentication, InheritableTerminalPreferences terminal)`.
- `void SwitchingConfigurationTabModel.registerDraft(String tabId, BooleanSupplier dirty, Supplier<UnaryOperator<ConfigurationDraft>> prepare, Runnable revert)`.
- `boolean MainWindowConfigurationController.commitDraft(JFrame frame, ConfigurationTarget target, ConfigurationDraft baseline, ConfigurationDraft candidate)`.
- `boolean ConfigurationEditorPanel.canLeave()` resolves Save All, Discard, or Stay for the current draft.

- [ ] **Add multi-tab regression cases.** In `shouldCommitAndRevertAllEditableTabs`, change Host to `new.example.test` on Connection and authentication to KEYBOARD_INTERACTIVE on Authentication.
  Parameterize Save All from Connection, Authentication, and the read-only Effective Settings tab.
  Assert one write stores both values in each case.
  Change both again and assert Revert All restores both from the one committed baseline.
- [ ] **Pin rejection and navigation.** In `shouldKeepDraftAndPublishedSettingsOnRejectedSave`, parameterize invalid Port, failed write, and a replaced profile.
  Assert `assertThat(hostField.getText()).isEqualTo("new.example.test")` and `assertThat(publishedSettings()).isEqualTo(originalSettings)` for the rejected edit.
  In `shouldProtectDirtyEditorOnNavigationAndExit`, assert Stay keeps the editor and restores its tree selection, Discard leaves disk unchanged, and Save All navigates only after success.
- [ ] **Run the red checks.** Run `:app:swingAcceptanceTest --tests ConfigurationDraftAcceptanceTest --tests TerminalVisualPreferencesAcceptanceTest` and `:app:test --tests ConfigurationPanelAssemblerTest`.
  Expect cross-tab changes to be lost or incompletely saved on the baseline.
- [ ] **Encapsulate tab drafts.** Convert tab-owned Save callbacks to field validation and pure candidate transformations in `SwitchingConfigurationTabModel`.
  Preserve each editable field’s current value and its comparison baseline, including invalid text.
  Apply each transformation to the accumulated candidate, so tabs editing different fields of terminal preferences retain each other’s values.
- [ ] **Write the aggregate once.** Have all applicable editable tabs prepare edits before applying them to a candidate.
  Identify the first invalid tab and field and leave every draft intact.
  Use `commitConnectionEdit` to revalidate the source-qualified target, persist once, then publish and refresh once.
  Keep imported overlays within their current editable capabilities and keep group children and settings outside the target unchanged.
- [ ] **Protect dirty exits.** Mark dirty tabs and make the footer’s two actions apply to the whole editor.
  Route replaced-editor navigation, opening a session from a dirty editor, and application exit through Save All, Discard, or Stay.
  For an explicit profile removal, include discarding any pending draft in the same S1 confirmation and preserve it if removal fails.
  Background inventory refresh may update freshness without rebuilding a dirty editor.
- [ ] **Run the green checks.** Re-run the red-check commands and `:app:swingAcceptanceTest --tests EffectiveSettingsAcceptanceTest --tests ConnectionGroupAcceptanceTest`.
  Expect zero failures or skips and verify one settings publication and unchanged OpenSSH source bytes.
- [ ] **Commit** `$ticket Commit and revert configuration as a single draft`.

### S4 — Keep the editor footer and every tab inside the supported viewport (U16)

**Files**

- Modify `app/src/main/java/cz/auderis/audatty/app/config/ConfigurationEditorPanel.java`, `app/src/main/java/cz/auderis/audatty/app/config/ConfigurationPanelAssembler.java`, and `app/src/main/java/cz/auderis/audatty/app/gui/config/MainWindowConfigurationPanelFactory.java`.
- Create `app/src/acceptanceTest/java/cz/auderis/audatty/app/ConfigurationEditorSizeAcceptanceTest.java`.

**Interfaces**

- Consume S3’s Save All, Revert All, and dirty-state bindings.
- Keep `ConfigurationPanelAssembler.assembleEditor(ConfigurationEditorContext context)` as the owning entry point.

- [ ] **Add geometry regression cases.** In `shouldKeepEveryTabAndCommitActionReachable`, parameterize 920 × 560 and 1100 × 720 logical units and a long endpoint label.
  Assert footer bounds are fully contained in the editor’s visible rectangle and every tab can be reached from the keyboard.
  Check error feedback for an invalid field in a scrolled form.
- [ ] **Run the red checks.** Run `:app:swingAcceptanceTest --tests ConfigurationEditorSizeAcceptanceTest`.
  Expect the footer or the last tab to be clipped on the audit baseline.
- [ ] **Constrain the editor layout.** Keep the footer in a visible fixed row and put only the active form in a scrollable body.
  Use the tab strip’s scrolling layout and shrinkable form columns with access to full values.
  Keep the keyboard focus and selected tab after validation failure.
  Make the editor layout fit independently of the sidebar width improvement in workspace Task 6.
- [ ] **Run the green checks.** Run `:app:swingAcceptanceTest --tests ConfigurationDraftAcceptanceTest --tests ConfigurationEditorSizeAcceptanceTest`.
  Render both windows at 125% Windows scaling and check Save All, Revert All, and the last tab.
- [ ] **Commit** `$ticket Keep profile editor actions and tabs reachable`.

### S5 — Review a Replay draft without writing it (U03)

**Files**

- Modify `app/src/main/java/cz/auderis/audatty/app/InputSequenceDialog.java`, `app/src/main/java/cz/auderis/audatty/app/InputTargetControl.java`, and `app/src/main/java/cz/auderis/audatty/app/MainWindowFactory.java` at input-sequence persistence.
- Create `app/src/acceptanceTest/java/cz/auderis/audatty/app/InputSequenceDraftAcceptanceTest.java`.

**Interfaces**

- `InputSequenceDialog(JFrame owner, List<InputSequence> saved, Predicate<List<InputSequence>> save, InputTargetControl target)` marks the draft saved only when the write succeeds.
- `boolean MainWindowFactory.saveInputSequences(JFrame frame, List<InputSequence> sequences)` publishes only after writing the candidate settings.
- Keep `InputTargetControl.review(BiConsumer<TerminalSessionCoordinator,String> operation)` and the current attempt guard for the final replay.

- [ ] **Add cancellation and targeting checks.** In `shouldReplayADraftWithoutSavingIt`, change `saved fixture text` to `replay draft fixture`, switch rows and return, and assert `assertThat(draftText()).isEqualTo("replay draft fixture")`.
  Parameterize cancellation at a parameter prompt, final review, and reopened/replaced target.
  Assert `assertThat(settingsBytes()).isEqualTo(before)` and `assertThat(fixtureKeyboardWrites()).isEmpty()`.
  An accepted Replay emits the reviewed draft through the existing paste pipeline once and leaves saved bytes intact.
  A failed Save retains the draft and keeps its dirty cue.
- [ ] **Run the red checks.** Run `:app:swingAcceptanceTest --tests InputSequenceDraftAcceptanceTest`.
  Expect a cancelled Replay to have already persisted on the audit baseline.
- [ ] **Separate the draft and save paths.** Key in-memory row edits by sequence ID and capture the selected draft and attempt guard before review.
  Add, Remove, and row edits modify the draft list and explicit Save commits that list.
  Closing a dirty editor asks Save, Discard, or Stay.
  Recheck the reviewed attempt before using the existing replay and paste policy.
- [ ] **Run the green checks.** Re-run the graphical class and `:app:test --tests TerminalSessionCoordinatorTest`.
  Expect preserved file bytes on cancellation, validation failure, and accepted Replay.
- [ ] **Commit** `$ticket Keep replay review independent of saved input sequences`.

### S6 — Require an explicit reviewed replacement for workspace bookmarks (U09)

**Files**

- Modify `app/src/main/java/cz/auderis/audatty/app/WorkspaceBookmarks.java` and `app/src/main/java/cz/auderis/audatty/app/MainWindowFactory.java` at `saveWorkspaceProfiles`.
- Extend `app/src/test/java/cz/auderis/audatty/app/WorkspaceBookmarksTest.java`.
- Create `app/src/acceptanceTest/java/cz/auderis/audatty/app/WorkspaceBookmarkReviewAcceptanceTest.java`.

**Interfaces**

- `void WorkspaceBookmarks.save(String name, List<ConnectionOpenIntent> profiles, Optional<List<ConnectionOpenIntent>> expected) throws IOException`.
- An empty expected value means create a new name, and a present value identifies the exact reviewed previous profile set.
- Keep the file format, source-qualified references, size bounds, and `--workspace` review entry point.

- [ ] **Add preview and conflict checks.** In `shouldPreviewIncludedAndOmittedConnectionsBeforeReplace`, reuse an existing bookmark name with one saved profile and one temporary connection.
  Assert the review lists the new profile and its omitted temporary connection.
  Parameterize Cancel, Save With New Name, and Replace, and assert `assertThat(bookmarks.read().get(originalName)).isEqualTo(originalProfiles)` for the first two.
  In `shouldRejectReplacementWhenReviewedBookmarkChanged`, assert the existing newer version is readable after a rejected write.
- [ ] **Run the red checks.** Run `:app:test --tests WorkspaceBookmarksTest` and `:app:swingAcceptanceTest --tests WorkspaceBookmarkReviewAcceptanceTest`.
  Expect an existing name to be overwritten without a replacement decision on the baseline.
- [ ] **Guard the write with the reviewed preview.** Build a bounded candidate with stable profile references and show included and omitted entries.
  Default to Cancel for collisions and offer `Replace` and `Save With New Name…`.
  Compare the previous entry during the atomic write operation and report a safe conflict if it changed.
  The named-layout task applies the same review rule to its own file.
- [ ] **Run the green checks.** Re-run the red-check commands and `:app:swingAcceptanceTest --tests ProfileDesktopAcceptanceTest`.
  Expect zero failures or skips and byte-identical storage after cancelling replacement.
- [ ] **Commit** `$ticket Review workspace bookmark replacements before writing`.

## Safety release check

- [ ] Reproduce U01, U02, U03, U04, U09, and U16 through the shipped entry points using the isolated desktop fixtures and 125% display scaling.
- [ ] Run `build :app:installDist :app:swingAcceptanceTest` and the installed fresh-profile smoke check with the workspace plan’s verification route.
- [ ] Check exact close, transfer, and write counts, and retain visual evidence that every profile tab and footer action is reachable.
- [ ] If any action-safety case fails, hold menu relocation and dependent integration at the last passing commit.
