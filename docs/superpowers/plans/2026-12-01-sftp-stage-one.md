# Audatty SFTP Stage One Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add session-hosted and separate-window SFTP, faster directory navigation, reviewed remote file commands, read-only remote viewing, and long-operation completion notifications.

**Architecture:** Keep one Swing workspace with one queue and move it between two presentation hosts. Keep navigation, presentation, and notification policy in `app`, directory preferences in `settings`, and guarded file operations and bounded reads in `ssh`.

**Tech Stack:** Java 25, Swing, MigLayout, Apache MINA SSHD, Jackson, JUnit Jupiter, AssertJ, and Gradle.

**Spec:** [Audatty SFTP Stage One Design](../specs/2026-12-01-sftp-stage-one-design.md).

## Global Constraints

- Java 25, Swing, Apache MINA SSHD, and the existing dependency set.
- The overlay is local to the session viewport and keeps the terminal viewport size unchanged when shown or hidden.
- One workspace owns one queue for each live opening session and connection attempt.
- SFTP operations reuse existing host verification, authentication, and attempt guards and use their own SSH transports.
- Blocking filesystem and transport operations run off the EDT and component changes run on the EDT.
- No file bytes, credentials, or raw exception payloads enter logs or settings.
- The preview limit is 256 KiB of UTF-8 text.
- The completion threshold is 10 seconds of execution time.
- Run GUI validation exclusively in headless mode or on a verified isolated display.
- Keep test windows, focus changes, keyboard and mouse input, and clipboard activity away from the user's desktop across all runs, retries, and agents.
- If isolation is unavailable, complete the headless checks and leave the display-dependent checks pending.

## Review Focus

- An SFTP mode switch or terminal detach during a running copy preserves the same job and captured destination, and SFTP keys and pasted text stay out of shell input (Tasks 1 and 2).
- A same-profile second session, stale listing, or missing linked directory leaves the other workspace and its last successful location intact (Tasks 2 and 3).
- An existing destination, a substituted symlink, or an unexpected child observed before a mutating request stays untouched (Task 4).
- A stale view result, including a result arriving after the active terminal changes, stays bound to the workspace that requested it (Task 5).
- Queue wait, EDT delay, cancellation, and repeated delivery callbacks cannot accidentally generate threshold notifications (Task 6).

---

## Execution and file ownership

Work in the current checkout and account for concurrent edits to app wiring, display placement, and related tests.
Read `AGENTS.md`, the `audatty-swing-gui` and `java-unit-test` repository skills, and the linked design and ADRs first.
Use the current ticket prefix and stage only each task's owned hunks when committing.
Use the repository's SFTP copies, session toolbars, notification effects, diagnostics, and settings save path as the extension points.

Paths below are repository-relative.
`APP`, `APP_TEST`, and `APP_GUI_TEST` mean `app/src/main/java/cz/auderis/audatty/app`, `app/src/test/java/cz/auderis/audatty/app`, and `app/src/acceptanceTest/java/cz/auderis/audatty/app`.
`SSH` and `SSH_TEST` mean `ssh/src/main/java/cz/auderis/audatty/ssh` and `ssh/src/test/java/cz/auderis/audatty/ssh`.
`SETTINGS` and `SETTINGS_TEST` mean `settings/src/main/java/cz/auderis/audatty/settings` and `settings/src/test/java/cz/auderis/audatty/settings`.

Refresh AudEnv project context and the test recommendation before the first check.
The focused commands below use the repository's current PowerShell compact runner and retain the full log.
Expected pass evidence is `ok task=<name> log=<path>` and a successful matching Gradle run in that log.
For a red step, confirm the first failure is the expected missing behavior or interface.
Use injected clocks, explicit endpoint attempts, and controlled completion latches throughout.

| Change area | Owner | Boundary |
|---|---|---|
| Browser lifetime | `APP/gui/sftp/SftpWorkspace.java` | Owns one component tree, worker, timers, pane state, and queue. |
| Presentation and admission | `APP/gui/sftp/DesktopTransfers.java`, `SessionSftpPresentation.java`, `SftpTransferDialog.java`, `APP/gui/shell/SessionTerminalView.java` | Owns exact-session lookup, window and overlay hosts, active state, and focus. |
| Navigation | `APP/gui/sftp/SftpNavigation.java`, `SETTINGS/SftpNavigationPreferences.java` | Tracks committed directories, paired navigation, and credential-free location persistence. |
| Reviewed commands | `SSH/SftpFileOperation.java`, `SSH/SftpFileOperations.java`, `APP/gui/sftp/SftpFileActions.java` | Pins and verifies review targets in `ssh`, presents reviews and results in `app`. |
| Read-only view | `SSH/SftpTextPreview.java`, `APP/gui/sftp/SftpFileViewer.java` | Reads bounded text through the verified transport and presents it in its owning workspace. |
| Completion feedback | `APP/gui/sftp/SftpCompletionNotice.java`, `SftpCopyQueue.java`, `SftpFileActions.java` | Measures work time and publishes one sanitized terminal result. |

## Task 1 — Extract the existing SFTP workspace

**Files:** Create `APP/gui/sftp/SftpWorkspace.java` and `APP_TEST/gui/sftp/SftpWorkspaceTest.java`.
Modify `APP/gui/sftp/SftpTransferDialog.java`, `SftpBrowser.java`, and `SftpQueueView.java` in the same directory.
Exercise existing `APP_TEST/gui/sftp/SftpTransferDialogTest.java`, `SftpCopyQueueTest.java`, `SftpCopyWorkflowTest.java`, and `SftpFilePaneTest.java`.

**Interfaces:** `SftpWorkspace(Opening opening, SftpTransferService service)` owns `JComponent component()`, `SftpCopyQueue queue()`, `void start()`, `void focusFiles()`, `boolean hasPendingWork()`, `boolean interactionOpen()`, `void requestClose()`, and `CompletionStage<Void> closeAsync()`.
`Opening` carries the existing origin identity, owner fallback, remote endpoint, initial and reviewed directory suppliers, session list, appearance, and activity callbacks currently passed to `SftpTransferDialog.show(...)`.
`SftpTransferDialog.attach(SftpWorkspace workspace)` and `detach()` move content without stopping work, and the existing `show` and `showProfile` entry points use the extracted workspace.

- [ ] Add `shouldKeepQueueAndRequestAcrossHosts` and `shouldCloseOnceAndWaitForQueueCleanup` using two plain Swing parents and a controllable job completion.

  ```java
  assertThat(workspace.component().getParent()).isSameAs(secondHost);
  assertThat(workspace.queue()).isSameAs(originalQueue);
  assertThat(startedCopies.get()).isEqualTo(1);
  assertThat(firstClose).isSameAs(secondClose);
  assertThat(firstClose.toCompletableFuture()).isNotDone();
  ```

- [ ] Run `& .\.machine_env\run-compact.ps1 sftp-workspace-red .\gradlew.bat :app:test --tests '*SftpWorkspaceTest'` and confirm the workspace lifecycle seam is missing.
- [ ] Move composition, one-time startup, actions, and timers out of the dialog, preserving copy behavior.
  Resolve each review and child dialog owner from the workspace's mounted component when shown.
  Stop timers, reject callbacks after close, cancel work, and complete cleanup once on the EDT.
  Keep the shell dialog's saved placement and close confirmation through the extracted workspace.
- [ ] Run `& .\.machine_env\run-compact.ps1 sftp-workspace .\gradlew.bat :app:test --tests '*SftpWorkspaceTest' --tests '*SftpTransferDialogTest' --tests '*SftpCopyQueueTest' --tests '*SftpCopyWorkflowTest' --tests '*SftpFilePaneTest'` and check for the same copy direction, retry, and close behavior.
- [ ] Commit `Extract host-independent SFTP workspace` with the current ticket prefix.

## Task 2 — Mount the same workspace as an overlay or a window

**Files:** Create `APP/gui/sftp/SessionSftpPresentation.java` and `APP_TEST/gui/sftp/SessionSftpPresentationTest.java`.
Modify `APP/gui/sftp/DesktopTransfers.java`, `APP/gui/sftp/SftpWorkspace.java`, `APP/gui/sftp/SftpTransferDialog.java`, `APP/gui/shell/SessionTerminalView.java`, `APP/DesktopSessionControls.java`, `APP/DesktopMenuActions.java`, `APP/DesktopSessionInteraction.java`, `APP/DesktopSessionLifecycle.java`, and `APP/MainWindowFactory.java`.
Extend `APP/gui/session/TerminalFullScreen.java` only if its existing parent-restore contract cannot be preserved by a dedicated terminal holder.

**Interfaces:** `SessionSftpPresentation.Mode { WINDOW, OVERLAY }` and `SessionSftpPresentation.State { CLOSED, WINDOW, OVERLAY }`.
`DesktopTransfers.toggleSessionSftp(Window owner, ActiveSessionNode session)`, `sftpState(ActiveSessionNode session)`, `separateForFullScreen(ActiveSessionNode session)`, and `CompletionStage<Void> closeSessionSftp(ActiveSessionNode session)` are the shell-facing entry points.
`SessionTerminalView.mountSftpOverlay(JComponent content)` and `unmountSftpOverlay(JComponent content)` affect the body layer only.
`openInspectorSftp(...)` continues to provide reviewed entry and reveals the current workspace without switching mode.

- [ ] Add `shouldToggleOneWorkspaceForItsExactSession`, `shouldKeepOverlayWithItsView`, and `shouldDetachForFullScreenWithoutClosing` with fake presentation hosts and two sessions from one profile.

  ```java
  assertThat(states).containsExactly(CLOSED, WINDOW, OVERLAY, WINDOW);
  assertThat(overlay.content()).isSameAs(originalWorkspace.component());
  assertThat(otherSessionState).isEqualTo(CLOSED);
  assertThat(overlayTerminalBounds).isEqualTo(originalTerminalBounds);
  assertThat(closeCalls.get()).isZero();
  ```

- [ ] Run `& .\.machine_env\run-compact.ps1 sftp-hosts-red .\gradlew.bat :app:test --tests '*SessionSftpPresentationTest'` and verify the host-switch seam is missing.
- [ ] Keep the session workspace registry in `DesktopTransfers` keyed by live session ID and retain the opening guard.
  A stale workspace stays unavailable and can close through its own controls.
  A fresh verified open retires the stale workspace before creating its successor.
  Integrate retirement in the existing asynchronous cleanup path and preserve the dirty-check and cancellation behavior on the EDT.
- [ ] Mount the terminal in a dedicated `BorderLayout` holder inside a session-local `JLayeredPane`, retaining the parent contract used by `TerminalFullScreen`.
  Put a translucent, input-owning overlay above it and keep the header outside that layer.
  Use the main frame as stable owner for the SFTP window and route normal menu, toolbar, and detached shortcuts through the same toggle.
  Refresh mode and active state immediately, and use an accessible tooltip/name per mode.
  Avoid the toolbar's unconditional terminal focus request for the SFTP tool, and only return terminal focus on explicit workspace close when its owning view is visible.
  Scope Escape to SFTP focus and ensure retargeting is blocked while a modal SFTP interaction is active.
- [ ] Run `& .\.machine_env\run-compact.ps1 sftp-hosts .\gradlew.bat :app:test --tests '*SessionSftpPresentationTest' --tests '*SessionWorkspaceTest' --tests '*SftpWorkspaceTest'`.
  Record the focus and translucency scenarios for the isolated-display check in Task 7.
- [ ] Commit `Add overlay and window presentation for session SFTP` with the current ticket prefix.

## Task 3 — Add history, bookmarks, remembered locations, and linked browsing

**Files:** Create `SETTINGS/SftpNavigationPreferences.java`, `SETTINGS_TEST/SftpNavigationPreferencesTest.java`, `APP/gui/sftp/SftpNavigation.java`, and `APP_TEST/gui/sftp/SftpNavigationTest.java`.
Modify `SETTINGS/SystemPreferences.java`, `APP/DesktopSettings.java`, `APP/gui/config/ApplicationPreferencesSession.java`, `APP/MainWindowFactory.java`, `APP/gui/sftp/DesktopTransfers.java`, `APP/gui/sftp/SftpSessionTarget.java`, `APP/gui/sftp/SftpWorkspace.java`, `APP/gui/sftp/SftpBrowser.java`, and `APP/gui/sftp/SftpFilePane.java`.
Add the stale-draft case in `APP_TEST/DesktopSftpNavigationSettingsTest.java`.
Update `doc/configuration/options.md` in its SFTP section.

**Interfaces:** `SftpNavigationPreferences` owns `EndpointKey`, `Location(EndpointKey endpoint, String path)`, and `Bookmark(String name, Location first, Location second)` where a single bookmark leaves `second` absent.
Use `Optional<Location> last(EndpointKey endpoint)`, `SftpNavigationPreferences remember(Location location)`, and `withBookmarks(List<Bookmark> bookmarks)`.
Add `SystemPreferences.withSftpNavigation(SftpNavigationPreferences preferences)` and route edits through `DesktopSettings.updateSftpNavigation(UnaryOperator<SftpNavigationPreferences> change, boolean persistNow)` using the current settings baseline.
`SftpNavigation` consumes successful listings via `committed(Side side, SftpLocation location, NavigationCause cause)`, and owns `back(Side)`, `forward(Side)`, `setLinked(boolean)`, and `endpointChanged(Side)`.
Each decision uses the browser's current verified endpoint and newest committed listing.

- [ ] Add `shouldIgnoreFailedAndSupersededListings`, `shouldPauseLinkAndKeepLastGoodOppositeListing`, `shouldRequireMatchingSelectedEndpointsForPair`, `shouldPreserveNavigationAcrossSettingsSaves`, and `shouldAllowOpenPreferencesToSaveAfterNavigationOnlyChange`.

  ```java
  assertThat(leftHistory).containsExactly("/etc", "/etc/service");
  assertThat(rightCommittedPath).isEqualTo(rightLastGoodPath);
  assertThat(linked).isFalse();
  assertThat(unmatchedPairListings.get()).isZero();
  assertThat(reloaded.systemPreferences().sftpNavigation()).isEqualTo(savedNavigation);
  assertThat(navigationOnlyChangeRejectedPreferences).isFalse();
  ```

- [ ] Run `& .\.machine_env\run-compact.ps1 sftp-nav-red .\gradlew.bat :settings:test --tests '*SftpNavigationPreferencesTest' :app:test --tests '*SftpNavigationTest' --tests '*DesktopSftpNavigationSettingsTest'` and verify missing navigation behavior.
- [ ] Add stable Local and saved profile/host/port/account keys and one optional `SystemPreferences.sftpNavigation` field with an empty default for old settings.
  Merge live navigation when applying an open Preferences draft, while retaining stale-edit rejection for any other changed setting.
  Preserve navigation when writing connection edits and window placement.
  Persist explicit bookmark edits immediately and coalesce remembered-directory writes with the next settings save or normal shutdown.
  Use the existing settings store and report a safe recovery message for a failed bookmark save.
  Remember successful locations only and keep back/forward history session-local.
- [ ] Wire Back, Forward, bookmark add/open/remove, and **Link browsing** into the pane controls.
  Use accepted canonical paths and endpoint-specific segment resolution for linked relative paths.
  Prevent a linked navigation from triggering a second linked request.
  A stale or missing linked result restores the opposite listing only if that pane still owns the navigation request.
  A remembered path fallback tries the existing default once and preserves the reason in the status and diagnostics.
- [ ] Run `& .\.machine_env\run-compact.ps1 sftp-nav .\gradlew.bat :settings:test --tests '*SftpNavigationPreferencesTest' --tests '*ApplicationSettingsStoreTest' :app:test --tests '*SftpNavigationTest' --tests '*DesktopSftpNavigationSettingsTest' --tests '*SftpFilePaneTest' --tests '*SftpReviewedDirectoryTest'`.
- [ ] Commit `Add SFTP directory navigation and bookmarks` with the current ticket prefix.

## Task 4 — Add reviewed remote file management

**Files:** Create `SSH/SftpFileOperation.java`, `SSH/SftpFileOperations.java`, `SSH_TEST/SftpFileOperationsTest.java`, `APP/gui/sftp/SftpFileActions.java`, and `APP_TEST/gui/sftp/SftpFileActionsTest.java`.
Modify `SSH/SftpTransferService.java`, `SSH/ApacheMinaSftpTransferService.java`, `SSH/SftpFileSystem.java`, `APP/gui/sftp/SftpBrowser.java`, `APP/gui/sftp/SftpWorkspace.java`, and `APP/gui/sftp/SftpFilePane.java`.
Add wire-level scenarios to `SSH_TEST/ApacheMinaSftpTransferServiceTest.java` using its disposable embedded-server fixture.
Create `ssh/src/integrationTest/java/cz/auderis/audatty/ssh/SftpFileOperationsOpenSshIT.java` using `ApacheMinaSshShellSessionConnectorIT.sshServerImage()` and register `sftpFileOperationsIntegrationTest` in `ssh/build.gradle` with two required cases.

**Interfaces:** `SftpFileOperation` owns `Kind { CREATE_DIRECTORY, RENAME, MOVE, DELETE }`, `Request(Kind kind, SftpLocation directory, List<SftpFileEntry> selection, String argument, boolean recursive)`, `Plan`, and `Result`.
`Plan` is an immutable plan issued by the SSH service and carries ordered entries, captured versions, and the pinned endpoint.
`Result` exposes a terminal outcome and each reviewed item's typed status, including `UNKNOWN` for an ambiguous change and `UNATTEMPTED` for later items.
Add `Plan prepareFileOperation(Request request, BooleanSupplier current) throws IOException` and `Result performFileOperation(Plan plan, BooleanSupplier current) throws IOException` to `SftpTransferService` with unsupported defaults for existing test doubles.
`SftpFileActions` owns `void invoke(SftpBrowser browser, SftpFileOperation.Kind kind)` and the worker/review/refresh sequence.

- [ ] Add parameterized `shouldRefuseUnreviewedMutation` for a stale attempt, swapped symlink, occupied destination, unsupported rename guarantee, and introduced directory child.
  Add `shouldReportUnknownWithoutRetryAfterLostAcknowledgement` and `shouldApplyReviewedActionsThroughRemotePane`.

  ```java
  assertThat(destinationBytes).isEqualTo(preexistingBytes);
  assertThat(unreviewedChildStillExists).isTrue();
  assertThat(escapedTargetExists).isTrue();
  assertThat(uncertainItem.status()).isEqualTo(UNKNOWN);
  assertThat(serverMutationRequests.get()).isEqualTo(1);
  assertThat(laterItem.status()).isEqualTo(UNATTEMPTED);
  ```

- [ ] Run `& .\.machine_env\run-compact.ps1 sftp-file-actions-red .\gradlew.bat :ssh:test --tests '*SftpFileOperationsTest' :app:test --tests '*SftpFileActionsTest'` and verify the reviewed operation contract is missing.
- [ ] Build read-only plans through the existing verified-filesystem factory and operation tracking in `ApacheMinaSftpTransferService`.
  Validate leaf names, canonical parents, same-endpoint destinations, and all reviewed entries.
  For recursive delete, review a no-follow walk and execute leaf-first using explicit removes and empty-directory removal.
  Recheck the reviewed tree before its first mutation, and recheck each leaf and canonical parent before acting.
  Treat a symlink as an entry and verify an unexpected child is never passed to remove.
  Use the no-replace request for the negotiated protocol and recheck absence immediately before sending it.
  Qualify SFTP v3 on a disposable OpenSSH server alongside the embedded server cases, including a populated directory rename and refusal of an occupied destination.
  Record the negotiated versions, and keep the OpenSSH server-side race described in the spec visible in user documentation.
  Stop on failure or cancellation, preserve earlier completed changes, and use typed reasons for UI recovery and logs.
- [ ] Add the four commands to the remote pane's Actions menu and implement the review with `ResizableOptionPane`.
  Snapshot the loaded directory, entries, and endpoint guard before opening review.
  Disable file changes on a stale listing or unavailable endpoint and refresh the original pane after execution only if it still shows that context.
- [ ] Run `& .\.machine_env\run-compact.ps1 sftp-file-actions .\gradlew.bat :ssh:test --tests '*SftpFileOperationsTest' --tests '*ApacheMinaSftpTransferServiceTest' :app:test --tests '*SftpFileActionsTest'`.
  Verify safe reason and recovery text match between each recoverable diagnostic and its log event.
- [ ] Run `& .\.machine_env\run-compact.ps1 sftp-openssh .\gradlew.bat :ssh:sftpFileOperationsIntegrationTest` with the AudEnv-verified disposable container runtime.
  Assert two executed cases, with the directory and its child available after rename and both original files intact after an occupied-destination refusal.
  Verify cleanup against that same runtime and record the SFTP version from the listing.
- [ ] Commit `Add reviewed SFTP remote file commands` with the current ticket prefix.

## Task 5 — Add bounded read-only remote viewing

**Files:** Create `SSH/SftpTextPreview.java`, `SSH_TEST/SftpTextPreviewTest.java`, `APP/gui/sftp/SftpFileViewer.java`, and `APP_TEST/gui/sftp/SftpFileViewerTest.java`.
Modify `SSH/SftpTransferService.java`, `SSH/ApacheMinaSftpTransferService.java`, `SSH/SftpContentFingerprint.java`, `SSH/SftpCopyPlanner.java`, `APP/gui/sftp/SftpWorkspace.java`, and `APP/gui/sftp/SftpBrowser.java`.
Retest `SSH_TEST/SftpReadHandleTest.java` and `SSH_TEST/SftpCopyPlannerTest.java`.

**Interfaces:** Add `SftpTextPreview.Result previewText(SftpLocation file, SftpFileEntry expected, BooleanSupplier current) throws IOException` to `SftpTransferService`.
`SftpTextPreview.Result` contains either displayable UTF-8 text or a typed unavailable reason.
`SftpFileViewer.view(SftpBrowser browser)` binds one request to its captured listing and endpoint.
Reuse the current bounded byte reader and extract the existing UTF-8 decoder without changing conflict-view behavior.

- [ ] Add `shouldApplyExistingTextLimits` for an empty file, BOM, exactly 262144 bytes, 262145 bytes, invalid UTF-8, and a symlink.
  Add `shouldDiscardStaleReadAndKeepBackgroundResultWithOpeningWorkspace` using an off-EDT latch.

  ```java
  assertThat(oversize.reason()).isEqualTo(FILE_TOO_LARGE);
  assertThat(binary.reason()).isEqualTo(BINARY_FILE);
  assertThat(previewComponent.isEditable()).isFalse();
  assertThat(activeOtherWorkspaceShowsResult).isFalse();
  assertThat(sameWorkspaceAfterReturn).contains(expectedText);
  ```

- [ ] Run `& .\.machine_env\run-compact.ps1 sftp-view-red .\gradlew.bat :ssh:test --tests '*SftpTextPreviewTest' :app:test --tests '*SftpFileViewerTest'` and verify the preview path is missing.
- [ ] Read through `SftpReadHandle` with the existing bounded read and verify the selected remote entry before and after the read.
  Track and cancel reads with the workspace worker and service shutdown.
  Map typed unavailable outcomes to the existing download action and submit safe diagnostics without raw remote data.
- [ ] Bind F3 and **View** for a single eligible remote selection, using a plain `JTextArea` with copy and selection enabled.
  Keep the result inside the requesting workspace, suppress stale results, and show ready content when that workspace is foreground again.
  Offer dismiss/cancel during a pending read and clear retained text when the viewer or workspace closes.
- [ ] Run `& .\.machine_env\run-compact.ps1 sftp-view .\gradlew.bat :ssh:test --tests '*SftpTextPreviewTest' --tests '*SftpReadHandleTest' --tests '*SftpCopyPlannerTest' :app:test --tests '*SftpFileViewerTest' --tests '*SftpWorkspaceTest'`.
- [ ] Commit `Add a bounded remote text viewer to SFTP` with the current ticket prefix.

## Task 6 — Notify on long operation completion

**Files:** Create `APP/gui/sftp/SftpCompletionNotice.java` and `APP_TEST/gui/sftp/SftpCompletionNoticeTest.java`.
Modify `APP/gui/sftp/SftpCopyQueue.java`, `APP/gui/sftp/SftpFileActions.java`, `APP/gui/sftp/SftpWorkspace.java`, `APP/gui/sftp/DesktopTransfers.java`, `APP/DesktopSessionControls.java`, `APP/MainWindowFactory.java`, and `APP_TEST/gui/sftp/SftpCopyQueueTest.java`.
Update `doc/configuration/options.md` where it describes notification effects and SFTP.

**Interfaces:** `SftpCompletionNotice(LongSupplier monotonicNanos, Consumer<Event> deliver)` owns `Ticket started(Operation operation)`.
`Ticket.finish(Outcome outcome, int completed, int remaining)` is idempotent and captures elapsed time before EDT delivery.
`Outcome` distinguishes `SUCCEEDED`, `PARTIAL`, `FAILED`, and `CANCELLED`.
`Event` carries operation type, outcome, and counts, while the workspace supplies presentation identity.
The delivery sink adapts `WindowsTaskbarAttention.pulse(Window)` and current flash policy on Windows.

- [ ] Add `shouldNotifyOnceAtThreshold` for 9999 ms, 10000 ms, success, partial failure, failure, deliberate cancellation, and two finishes.
  Add `shouldExcludeQueueWaitAndEdtDelay` in the queue tests and `shouldNotActivateWindowOnCompletion` with a fake presentation sink.

  ```java
  assertThat(shortJobNotices).isEmpty();
  assertThat(atThresholdNotices).hasSize(1);
  assertThat(cancelledJobNotices).isEmpty();
  assertThat(queuedThenShortJobNotices).isEmpty();
  assertThat(windowActivationCalls.get()).isZero();
  ```

- [ ] Run `& .\.machine_env\run-compact.ps1 sftp-notify-red .\gradlew.bat :app:test --tests '*SftpCompletionNoticeTest' --tests '*SftpCopyQueueTest'` and verify the notification seam is missing.
- [ ] Start timing queued copies upon dispatch and confirmed file commands at worker execution.
  Record the finish when the result becomes available, and deliver that event on the EDT after the in-workspace result update.
  Distinguish deliberate cancellation from a failed job or an unavailable endpoint reached during execution.
  Mark only the originating workspace, show the redacted summary, and clear the marker when the summary is visited.
  Pulse the taskbar only when the app is in the background and the resolved flash setting enables it.
  Catch platform pulse failure and retain the in-app notice with one matching safe log and recovery message.
- [ ] Run `& .\.machine_env\run-compact.ps1 sftp-notify .\gradlew.bat :app:test --tests '*SftpCompletionNoticeTest' --tests '*SftpCopyQueueTest' --tests '*SftpFileActionsTest' --tests '*SessionAttentionWatchTest'`.
- [ ] Commit `Notify when long SFTP operations finish` with the current ticket prefix.

## Task 7 — Qualify the combined operator workflow

**Files:** Create `APP_GUI_TEST/SftpStageOneAcceptanceTest.java` using `APP_GUI_TEST/GuiWorkspaceFixture.java`.
Run it alongside `APP_GUI_TEST/SftpPaneAcceptanceTest.java`, `APP_GUI_TEST/SessionWorkspaceToolsAcceptanceTest.java`, `APP_GUI_TEST/DetachedSessionAcceptanceTest.java`, and `APP_GUI_TEST/SessionAttentionAcceptanceTest.java`.
Update `README.md` and the SFTP windowing section in `doc/adr/0026-session-workspace-and-windowing.md` after the behavior is verified.

- [ ] Add one focused acceptance scenario `shouldKeepCopyAndFocusWhileSwitchingSftpPresentation` and a second `shouldApplyReviewedCommandsAndViewInOwningWorkspace`.
  Pin the acceptance assertions to one transfer, the original target, zero leaked shell input, the same pane paths and selection after each switch, and one result marker on the originating workspace.
  Cover both docked and detached views, Compact Mode via the menu/shortcut, the initial window, overlay painting in light and dark themes, and returning from full screen.
  Ensure the preview stays plain read-only text, a remote command reaches its reviewed destination, and a paired bookmark cannot implicitly switch endpoints.
- [ ] Run the touched headless suites from Tasks 1–6, then run `& .\.machine_env\run-compact.ps1 sftp-stage-build .\gradlew.bat assemble` for cross-module assembly using the build runtime from AudEnv.
- [ ] Before launching any display-dependent check, verify the project's offscreen runner for this checkout, including the display used by the launcher and Gradle test JVMs.
  Verify that focus, input, and clipboard effects stay inside the test environment.
  If this preflight fails, record the blocker and finish the headless checks.
- [ ] Build the smoke distribution with `& .\.machine_env\run-compact.ps1 sftp-stage-install .\gradlew.bat :app:installDist`.
  Inside the verified isolated runner, run `& .\.machine_env\run-compact.ps1 sftp-stage-smoke .\app\build\install\app\bin\app.bat --smoke-test` with `JAVA_OPTS` set to a fresh `user.home` for that invocation.
  Confirm `Audatty launch smoke test completed` and exit 0.
- [ ] Inside the same verified isolated runner, run `& .\.machine_env\run-compact.ps1 sftp-stage-ui .\gradlew.bat --no-daemon :app:swingAcceptanceTest --tests '*SftpStageOneAcceptanceTest' --tests '*SftpPaneAcceptanceTest' --tests '*SessionWorkspaceToolsAcceptanceTest' --tests '*DetachedSessionAcceptanceTest' --tests '*SessionAttentionAcceptanceTest'`.
  Use the isolated runner for visual checks, screenshots, and any reruns.
- [ ] Stop on duplicate transfers, focus or paste leakage, wrong-owner results, unintended remote mutations, or unfinished transport cleanup.
  Record the focused log paths, accepted server versions, the verified isolated runner, and any display-dependent checks still pending.
  Revert the affected logical commit and its dependents if a release-blocking regression cannot be corrected during qualification.
  The new settings field defaults to an empty model, and a release rollback may discard new bookmark metadata when the older version rewrites settings.
- [ ] Document the toolbar behavior, bookmark persistence, preview limit, notification threshold, and verified support in the README and ADR.
  Commit `Qualify and document SFTP stage one` with the current ticket prefix.
