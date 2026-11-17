# SFTP Dialog Implementation Plan

> **For agentic workers:** Use `superpowers:executing-plans` for native execution or `superpowers:subagent-driven-development` for delegated execution after the user chooses the method.
> Track implementation with the checkboxes below.

**Goal** — Extend the existing SFTP dialog with sortable file panes, per-pane session-style toolbars, a switchable Local or live-session right pane, and reviewed recursive copies.

**Architecture** — Extract the common Swing pane behavior first.
Keep session admission, copy review, queue state, and diagnostics in `app`.
Keep local and remote filesystem access, traversal, staging, and publication in `ssh`.

**Tech stack** — Java 25, Swing, the existing Corusco 1.4.0 presentation helpers where they simplify bindings, Apache MINA SSHD 2.20.1, Gradle, JUnit Jupiter, and AssertJ.

**Spec** — [Approved SFTP dialog design](../specs/2026-11-17-sftp-dialog-design.md), commit `e8cf172`.

## Global constraints

- From a terminal, pin the left pane to the exact session and connection generation that opened the dialog.
- Use the existing verified direct-session admission rules for both remote panes.
- The choice and arrangement of toolbar buttons are open.
  Preserve existing actions and introduce required controls through accessible commands and a selector so the final toolbar contents can be chosen independently.
- Copy each selected directory by name beneath the destination directory, including empty subdirectories.
- Existing regular files offer **Skip**, **Replace**, or **Keep both**, with Skip as the default.
- Stream cross-session data through bounded buffers on the client with no intermediate local file.
- Keep the destination fixed after a job is enqueued and publish files through owned staging with current endpoint and destination checks.
- Apply the approved access preservation and logging rules to every transfer direction.
- Commit each task separately with the `ATY-25` prefix and stage only its own paths and hunks.
  `MainWindowFactory.java` and `README.md` contain concurrent changes at planning time, so inspect their current diffs before editing and before staging.

## Verification routes

- Refresh AudEnv project context, take the current test recommendation, and use its `project-compact` PowerShell route with the task arguments below in place of the default `test` argument.
  Keep the log redirection and report the retained log path and test outcome.
  Use the current checked-out Gradle wrapper and project Java 25 toolchain.
- `:ssh:test` and `:app:test` run the focused unit and loopback tests.
  `:app:swingAcceptanceTest` runs Swing fixtures on a live desktop.
  Use one `--tests` filter per listed class and inspect XML results when verifying an intentional red test.
- A red test must fail on the named assertion or missing seam.
  Diagnose and record unrelated build failures separately from the targeted red result.
  A green test must appear in the results with an executed test count and zero failures.
- Revert from the newest feature commit back through the task that introduced the issue.
  Task 1 is a behavior-preserving rollback boundary with the original entry points and workflows.
  Stop a publication change if cancellation can expose a partial file, an unreviewed target can be replaced, or a queued copy can change endpoints.

## Review focus

1. Slow results from endpoint A arrive after the pane switches to B, so the pane must keep B's rows (Task 2).
2. A recursive source contains names the destination aliases through case or platform rules, so the review must report the collision (Task 3).
3. A destination appears while Keep both is publishing, so the other writer's file must survive (Task 4).
4. A cancellation happens after one item was published, so that item must survive and later items must stop (Task 4).
5. A configuration file changes without a visible timestamp or size change after a text diff, so a content fingerprint must invalidate the previous approval (Task 4).

### Task 1 — Extract shared pane behavior

**Files** — Create `app/src/main/java/cz/auderis/audatty/app/SftpFilePane.java`.
Modify `app/src/main/java/cz/auderis/audatty/app/SftpTransferDialog.java`.
Reuse `app/src/main/java/cz/auderis/audatty/app/SftpPaneState.java`.
Verify `app/src/acceptanceTest/java/cz/auderis/audatty/app/SftpPaneAcceptanceTest.java` and `app/src/test/java/cz/auderis/audatty/app/SftpTransferDialogTest.java`.

**Interfaces** — `SftpFilePane<P,E>` takes ownership of the current pane's listing state and widgets.
It exposes `long invalidate()`, `boolean complete(long generation, P path, List<E> entries)`, `Optional<SftpPaneState.Listing<P,E>> current()`, and `List<E> selection()`.
`SftpTransferDialog.show` keeps its existing signature during this task.

- [ ] Run `:app:test --tests '*SftpTransferDialogTest' :app:swingAcceptanceTest --tests '*SftpPaneAcceptanceTest'` for a green baseline.
  Confirm that typed but unloaded paths cannot initiate a copy, obsolete results stay out of the visible pane, and the file views resize with the window.
- [ ] Move duplicated listing and navigation widget handling into `SftpFilePane<P,E>` and leave I/O and transfer commands at their existing boundaries.
  Keep the two current path types, list behavior, drop gesture, and review hooks during this refactor.
- [ ] Run the same focused classes and check that both existing SFTP entry points still call the original GUI flow.
- [ ] Commit `ATY-25 Extract common SFTP pane behavior`.

### Task 2 — Bind sortable panes to exact endpoints

**Files** — Create `app/src/main/java/cz/auderis/audatty/app/SftpSessionTarget.java`, `ssh/src/main/java/cz/auderis/audatty/ssh/SftpEndpoint.java`, and `ssh/src/main/java/cz/auderis/audatty/ssh/SftpLocation.java`.
Modify `SftpFilePane.java`, `SftpTransferDialog.java`, `app/src/main/java/cz/auderis/audatty/app/MainWindowFactory.java`, `ssh/src/main/java/cz/auderis/audatty/ssh/SftpFileEntry.java`, `ssh/src/main/java/cz/auderis/audatty/ssh/SftpTransferService.java`, and `ssh/src/main/java/cz/auderis/audatty/ssh/ApacheMinaSftpTransferService.java`.
Extend `app/src/acceptanceTest/java/cz/auderis/audatty/app/SftpPaneAcceptanceTest.java`, `app/src/acceptanceTest/java/cz/auderis/audatty/app/SessionWorkspaceToolsAcceptanceTest.java`, and `ssh/src/test/java/cz/auderis/audatty/ssh/ApacheMinaSftpTransferServiceTest.java`.

**Interfaces** — `SftpEndpoint` has `Local` and `Remote(SshConnectionParameters parameters)` variants.
`SftpLocation(SftpEndpoint endpoint, String path)` uses paths in the endpoint's namespace.
`SftpTransferService.listDirectory(SftpLocation requested)` returns `DirectoryListing(SftpLocation directory, List<SftpFileEntry> entries)`, with a resolved directory for each loaded listing.
`SftpFileEntry` gains a `Kind` with `REGULAR`, `DIRECTORY`, `SYMLINK`, and `OTHER`, plus nullable `Integer permissions`.
Keep its legacy constructor available through migration.
`SftpSessionTarget` carries the exact session ID, display label, current-attempt guard, an EDT resolver for `Optional<SftpEndpoint.Remote>`, and the reviewed terminal-directory supplier.
The resolver reuses existing authentication and session admission and obtains credentials only when needed.

- [ ] Add `keepsTheLatestListingWhenEndpointsSwitch`, `sortsTypedMetadataAndCopiesTheVisibleSelection`, and `identifiesDistinctSessionsFromTheSameProfile`.
  Assert that A's delayed row is absent after selecting B, the sort orders `2` before `10`, and the right picker includes the other session number and excludes the exact opening session.
  Verify that a disconnected right endpoint requires explicit reselection and that the profile action opens with a fixed Local pane.
  Add a loopback listing check for file/directory/link distinctions and optional remote permission and timestamp fields.
- [ ] Run `:app:swingAcceptanceTest --tests '*SftpPaneAcceptanceTest' --tests '*SessionWorkspaceToolsAcceptanceTest'` and `:ssh:test --tests '*ApacheMinaSftpTransferServiceTest'` to observe the missing behavior.
- [ ] Implement typed sortable `JTable` views and view-to-model selection conversion, filename filtering, and independent pane generations.
  Add the compact, accessible toolbar surface to each pane using the existing session toolbar's presentation conventions.
  Keep focus and sorting away from endpoint selection.
- [ ] Implement `listDirectory` using local NIO attributes and remote MINA attributes, keeping path handling endpoint-specific.
  Pass captured session targets into the existing dialog entry points and reuse both the session admission guard and the freshness/confirmation flow from `SftpInitialDirectory`.
  Check session and listing generations before applying asynchronous results.
  Enable the retained transfer actions for the Local and remote pair until Task 5 adds the shared copy path.
  Update the `RecordingSftp` acceptance fixture for each service operation as its corresponding workflow lands.
- [ ] Rerun the focused classes plus `:app:test --tests '*SftpReviewedDirectoryTest' --tests '*SftpTransferDialogTest'`.
  Confirm that Local single-file copies work with the new table selection.
- [ ] Commit `ATY-25 Bind sortable SFTP panes to live endpoints`.

### Task 3 — Prepare recursive copy and bounded comparison

**Files** — Create `ssh/src/main/java/cz/auderis/audatty/ssh/SftpFileSystem.java`, `ssh/src/main/java/cz/auderis/audatty/ssh/SftpCopyPlan.java`, `ssh/src/main/java/cz/auderis/audatty/ssh/SftpCopyPlanner.java`, and `ssh/src/test/java/cz/auderis/audatty/ssh/SftpCopyPlannerTest.java`.
Extend `SftpTransferService.java`, `ApacheMinaSftpTransferService.java`, and `ApacheMinaSftpTransferServiceTest.java`.

**Interfaces** — `SftpFileSystem.Factory.open(SftpEndpoint endpoint)` opens an owned filesystem adapter.
`SftpFileSystem` exposes `list(String directory)`, `stat(String path)` with no-follow semantics, and `openRead(String path)` for validated regular files.
Adapters resolve children and derive their destination name-equivalence key using their own path rules.
`SftpCopyPlan` holds `sourceDirectory()`, `destinationDirectory()`, and `List<Item> items()`; each `Item` has a stable `id()`, relative path, exact source and intended destination, kind, byte count if known, source/destination snapshots, and disposition `CREATE`, `MERGE_DIRECTORY`, `CONFLICT`, or `SKIP`.
`SftpTransferService.prepareCopy(SftpLocation source, List<SftpFileEntry> selected, SftpLocation destination)` builds the immutable plan.
`compareCopyItem(SftpCopyPlan plan, int itemId)` returns `SftpCopyPlan.Comparison` with a text pair and fingerprints, or a typed unavailable reason.
`prepareRetry(SftpCopyPlan plan, Set<Integer> incompleteIds)` refreshes only the referenced items and any required ancestor directories.

- [ ] Add `plansNestedAndEmptyDirectoriesAndPreservesDestinationOnlyEntries`, `skipsUnsafeOrAliasedDestinationNames`, and `boundsComparisonAndIdentifiesUnreadableOrBinaryFiles`.
  Assert that copying `config` includes `config/empty`, walks a shared destination directory without scheduling deletes, and flags a duplicate `APP.ini`/`app.ini` on an insensitive destination.
  Parameterize symlinks, special files, escaping names, same-source copies, and directory-to-descendant copies.
  Assert that an oversized or binary pair never returns text.
- [ ] Run `:ssh:test --tests '*SftpCopyPlannerTest'` for the missing planning and comparison behavior.
- [ ] Implement planning as read-only traversal with no-follow checks, parent-before-child ordering, exact destination scoping, and per-item conflict reasons. A file/directory conflict at a parent skips its subtree.
  Detect underlying identity when adapters can establish a shared filesystem, including when two distinct session IDs share one filesystem.
  Keep unknown sizes distinct from zero.
  Record useful endpoint-provided version fields, including local file identity where available.
- [ ] Implement bounded comparison for existing regular-file pairs.
  Cap reads at 256 KiB per file and return early for unsupported type, unreadable text, or over-limit input.
  Decode UTF-8 with BOM handling and strict validation.
  Return the digests of the bytes actually shown for use at final approval, and keep raw contents out of plans, queue entries, and logs.
- [ ] Rerun the focused class and `:ssh:test --tests '*ApacheMinaSftpTransferServiceTest'`.
  Confirm the adapter can plan against two pinned loopback endpoints and one endpoint's disconnect yields a typed reason.
- [ ] Commit `ATY-25 Plan and compare recursive SFTP copies`.

### Task 4 — Publish destination files safely

**Files** — Create `ssh/src/main/java/cz/auderis/audatty/ssh/SftpCopyEngine.java`, `ssh/src/main/java/cz/auderis/audatty/ssh/SftpCopyJob.java`, and `ssh/src/test/java/cz/auderis/audatty/ssh/SftpCopyEngineTest.java`.
Modify `SftpFileSystem.java`, `SftpCopyPlan.java`, `SftpTransferService.java`, `ApacheMinaSftpTransferService.java`, `ssh/src/main/java/cz/auderis/audatty/ssh/SftpTransferEngine.java`, `ssh/src/main/java/cz/auderis/audatty/ssh/StagedSftpDownload.java`, and `ApacheMinaSftpTransferServiceTest.java` as needed for shared streaming, publication, and lifecycle.

**Interfaces** — `SftpTransferService.startCopy(SftpCopyPlan plan, Map<Integer,SftpCopyJob.Approval> approvals, BooleanSupplier endpointsCurrent, Consumer<SftpCopyJob.Progress> progress)` returns `SftpCopyJob(SftpTransferHandle handle, CompletionStage<Result> result)`.
`Approval` contains `Decision` (`SKIP`, `REPLACE`, `KEEP_BOTH`) and an optional pair of comparison fingerprints, never the compared text.
`Progress` carries current item ID, completed item count, bytes copied, and known total bytes.
`Result` provides ordered item outcomes (`COPIED`, `SKIPPED`, `FAILED`, `CANCELLED`, `REVIEW_REQUIRED`) with typed safe reasons.
`SftpFileSystem.createDirectory` and `stage` validate the resolved parent and expose owned staging operations for write, access verification, publication, and cleanup.
The endpoint guard is safe to query on the worker.

- [ ] Add `publishesWholeFilesInAllEndpointDirections`, `preservesExistingFilesOnWriteOrAccessFailure`, `keepsConcurrentCreationWhenPublishingKeepBoth`, `cancelAfterOneFileLeavesOnlyThatFilePublished`, and `requiresReviewWhenComparedContentChangesAtSameSizeAndTimestamp`.
  Assert old bytes survive write/close/permission failures, a concurrent file is never clobbered, verified access attributes survive replacement, only the first item survives cancellation, and diff fingerprints prevent stale replacement after a same-size edit.
  Assert stage cleanup with injected cancellation and lost-connection cases where the destination is reachable and a typed cleanup failure when it is not.
- [ ] Run `:ssh:test --tests '*SftpCopyEngineTest' --tests '*ApacheMinaSftpTransferServiceTest'` for the missing execution behavior.
- [ ] Implement the copy worker with one authenticated lease per remote endpoint for the batch and shared bounded streaming from `SftpTransferEngine`.
  Use a per-file publication boundary plus job-level cancellation between items.
  Check endpoint and filesystem identities before writes.
  Compare the streamed source fingerprint with the approved source fingerprint if present, recheck the approved destination and access settings before publication, and request review when they have changed.
- [ ] Implement exclusive no-clobber publication and capability-checked atomic replacement for each adapter.
  Create private staging entries, apply and verify the destination's supported mode, owner, group, or access ACL before replacement, and retain private access for newly published files where supported.
  Treat unsupported publication or required access retention as an actionable item failure.
  Use the existing local staged download safety checks and negotiated SFTP operations such as `posix-rename@openssh.com`; verify the operation on the actual filesystem rather than inferring success from the advertised extension alone.
- [ ] Run `:ssh:test --tests '*SftpCopyEngineTest' --tests '*SftpTransferEngineTest' --tests '*ApacheMinaSftpTransferServiceTest'`.
  Verify distinct fixture files in local-to-remote, remote-to-local, and both remote-to-remote directions, plus nested directories, Keep both, exact access metadata where reported, and partial retry.
- [ ] Commit `ATY-25 Publish recursive SFTP copies safely`.

### Task 5 — Expose reviewed copies and the queue in the dialog

**Files** — Create `app/src/main/java/cz/auderis/audatty/app/SftpCopyReview.java` and `app/src/main/java/cz/auderis/audatty/app/SftpCopyQueue.java`.
Modify `SftpTransferDialog.java`, `SftpFilePane.java`, `app/src/main/java/cz/auderis/audatty/app/SftpDownloadDrag.java`, `app/src/main/java/cz/auderis/audatty/app/SftpTransferActivity.java`, `MainWindowFactory.java`, and the SFTP workflow paragraphs in `README.md`.
Extend `SftpPaneAcceptanceTest.java` and create `app/src/test/java/cz/auderis/audatty/app/SftpCopyQueueTest.java`.

**Interfaces** — `SftpCopyReview.show(Window owner, SftpCopyPlan plan)` returns `Optional<Map<Integer,SftpCopyJob.Approval>>`.
Its comparison callback calls `compareCopyItem` off the EDT.
`SftpCopyQueue.enqueue(SftpCopyPlan plan, Map<Integer,SftpCopyJob.Approval> approvals, BooleanSupplier endpointsCurrent)` captures a reviewed job.
The queue exposes `void cancel(long jobId)`, `CompletionStage<SftpCopyPlan> prepareRetry(long jobId)`, `boolean hasPendingWork()`, and `CompletionStage<Void> closeAsync()`.
Feed a retry plan back through the same review before enqueueing it.
`MainWindowFactory` supplies exact-session activity callbacks and includes pending dialogs in existing shutdown coordination.

- [ ] Add `switchingPanesCannotRetargetAQueuedCopy`, `cancelledJobsDrainOnWindowCloseAndShutdown`, and `showsExactDestinationAndDefaultSkipInReview`.
  Assert that a queued `profile #2` job stays pinned when the right pane changes to Local, no queued item starts after close or shutdown, and the existing-file review defaults to Skip while showing both paths.
  Cover a disconnected endpoint, an explicit retry, a drop onto Local, and an allowed post-copy refresh only when the visible destination still matches.
  Assert the dialog and application log share the same safe recovery text and omit raw paths and compared contents from redacted diagnostics.
- [ ] Run `:app:test --tests '*SftpCopyQueueTest'` and `:app:swingAcceptanceTest --tests '*SftpPaneAcceptanceTest'` for the missing queue and review behavior.
- [ ] Connect Copy, F5, and the existing download drop to one capture → prepare → review → enqueue flow.
  Make Tab and Shift+Tab usable with two file tables.
  Use captured endpoint identities and pane generations at review acceptance, allow navigation during active copies, and keep late results from reopening a disposed review.
  Render the bounded comparison as read-only text with differences and report when comparison is unavailable.
- [ ] Implement one active queue item per dialog and progress, cancellation, ordered results, and retry based on current destination information.
  On session loss stop affected items and keep unaffected work usable.
  Route diagnostic codes and recovery text to the existing application logging and redacted session activity paths.
  Include pending and active queues in application shutdown and await cleanup through the dialog and service lifecycles.
  Update the SFTP user workflow and entry point in `README.md`.
- [ ] Run `:ssh:test :app:test` and `:app:swingAcceptanceTest --tests '*SftpPaneAcceptanceTest' --tests '*SessionWorkspaceToolsAcceptanceTest'`.
  Verify the docked and detached entry points, compact resize and toolbar accessibility, both directions, replacement review, cancellation, queue cleanup, and matching user/log diagnostics.
  Record any skipped platform-dependent permission checks and their reason, and run the project's `test` route as the final regression gate.
- [ ] Commit `ATY-25 Add reviewed SFTP copies and a dialog queue`.
