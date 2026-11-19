# Foreground snippet installation implementation plan

The Task 1 PTY experiment failed the original ownership gate.
The operator chose terminal confirmation and both launch methods in [ADR 0029](../../../doc/adr/0029-foreground-snippet-installation.md).
Build the observer and operator-started runner in place of the framed GUI-to-PTY transport in Tasks 1, 4 and 7.
Keep content pinning, target revalidation, private progress, per-item results and disposable acceptance coverage.

> Use `superpowers:executing-plans` for native execution in the current checkout.
> Track the steps below and review the evidence after each task.

**Goal** — Install rendered files and two-phase installers in the account that owns the foreground shell, with one combined preview and one local approval.

**Architecture** — An attempt-scoped desktop controller holds an input lease and communicates with one temporary foreground coordinator.
The remote coordinator stages and revalidates changes, while a bounded terminal-core OSC decoder passes observations to the controller.
Swing displays immutable snapshots and forwards user decisions.

**Tech stack** — Java 25, Swing, existing terminal parser and session writer, POSIX sh and standard utilities on the target, JUnit Jupiter, AssertJ and disposable Unix PTYs.

**Spec** — Read the [approved design](../specs/2026-11-19-foreground-snippet-install-design.md) alongside this plan.

## Global constraints

- Use Bash, Zsh, fish, or Generic POSIX sh according to the selected snippet.
  Offer one selectable shell per run plus Generic.
  Persistent setup activates at the next applicable startup.
- Keep manual review, local overrides, existing variable semantics and both local-copy modes.
  The verified SSH login supplies connection variables, while the foreground account supplies effective installation paths.
- Maintain one coordinator from inspection through Back, approval and cancellation.
  Separate SSH exec and SFTP channels have a different foreground identity.
  Use ordinary shell tools for first-time setup and check optional prerequisites per snippet.
- Restrict remote writes during engineering and acceptance to disposable fixtures.
  Keep tests focused and run Swing checks headlessly or on an isolated display.
  Treat the previously built single-file SFTP upload as a superseded working-copy feature and preserve general SFTP and unrelated pending edits.
- Start each task with `git status --short` and inspect the relevant diff against the current baseline.
  The approved spec is at `42306bd`; several implementation files already carry changes outside that commit.
  Record the starting state for the files each task owns, and stage only the intended hunks.
- Use `audenv recommend test --project .` before running the focused Gradle selectors below.
  Use the native wrapper on Windows and a verified disposable Unix PTY runtime for actual shell behavior.
  A skipped shell fixture is an outstanding verification item.

## Review focus

| Failure that matters | Evidence |
| --- | --- |
| A coordinator exits with input queued or a tmux pane changes during Apply. | Tasks 1 and 4 prove that protocol data cannot execute at the next prompt and late events cannot authorize a write. |
| An earlier MCP command, terminal reply, anti-idle tick or Hold Shell dispatch crosses the lease boundary. | Task 4 pauses the writer before its final permission check and verifies ownership on both sides of acquisition and release. |
| A helper or variable changes after review, or the operator edits the destination after Back. | Tasks 2 and 4 apply the captured bytes only under the currently approved revision. |
| Leaf links, aliased parents, ACLs or two installers touching the same startup file change what gets published. | Tasks 5 and 6 exercise target revalidation, metadata preservation and ordered composition. |
| A fragmented OSC payload, echoed input, or installer failure leaks a value into diagnostics. | Tasks 3, 4 and 7 check the parser, capture, logs and UI with a recognizable fixture marker. |

## File map and test convention

Paths below use these repository roots.

| Prefix | Directory |
| --- | --- |
| `app/` in Java file lists | `app/src/main/java/cz/auderis/audatty/app/` |
| `core/` | `terminal/core/src/main/java/cz/auderis/audatty/terminal/core/` |
| `ssh/` | `ssh/src/main/java/cz/auderis/audatty/ssh/` |
| `catalog/` | `app/src/main/resources/cz/auderis/audatty/app/gui/editor/snippets/` |
| `runner/` | New `app/src/main/resources/cz/auderis/audatty/app/snippets/install/` |
| `fixtures/` | `app/src/test/resources/cz/auderis/audatty/app/` |

Put named unit tests under the owning module’s matching `src/test/java` package.
Use the existing `app/src/acceptanceTest/java/cz/auderis/audatty/app/` tree for Swing integration.
In each task, add the named regression cases first, run the stated selector to confirm the missing behavior, implement, and run it again.
Record the command, exit status, counts and log path with the task.
Commit each verified task with the `ATY-25` prefix.
Tasks 1–6 can be verified with the existing user-facing entry points still in place.
Task 7 switches the picker after those contracts pass.

### Task 1 · Prove foreground transport and prompt recovery

**Files** — Create `runner/foreground.sh` and `fixtures/verify-snippet-install-pty.py`.
Reuse the PTY fixture conventions in `fixtures/verify-timeout-draft.py`.
Keep this first slice independent from Swing and product menu actions.

- [ ] Build a deterministic fixture that starts interactive Bash, Zsh and fish with clean homes, launches a foreground child and retains the parent prompt.
  Cover normal completion, interrupt, abrupt child and process-group loss, fragmented or queued input and tmux pane changes.
  Assert on an independent sentinel for shell command execution, restored terminal settings, a usable prompt, and the absence of queued text that a later Enter could execute.
- [ ] Implement the smallest transport experiment that sends fixture data and receives a ready acknowledgement from the intended foreground reader.
  The candidate uses read credit for one bounded frame at a time, disabled echo, saved terminal settings, and a frame alphabet without shell submission keys.
  Keep the supervisor alive to drain and restore the TTY when an installer child exits.
  Test reader loss before, during and after the final write, including an entire supervisor loss.
  The application’s pre-write check and a successful acknowledgement do not establish what receives already in-flight bytes.
- [ ] Validate the bootstrap from an unintegrated prompt, via a disposable service-account transition and inside a multiplexed pane.
  Require operator-started bootstrap when the client lacks positive evidence of a suitable idle prompt.
  Bound discovery time, check that the handshake belongs to the requested run and surface “Return to the intended shell prompt and restart installation” on loss.
  Cancellation must also work when the coordinator is waiting for the next decision.
- [ ] Run `python3 fixtures/verify-snippet-install-pty.py runner/foreground.sh` with the expanded paths.
  Require positive receipt and cleanup in every supported case, plus zero sentinel executions or replayable draft fragments after loss.
  Record the tested frame format, guard, cleanup and platform assumptions in a short installation-protocol ADR under `doc/adr/`, using the next available ADR number.
  **Stop the transport integration if those guarantees cannot be demonstrated.**
  Rework the carrier and rerun the same tests; a timing delay, a run ID, or an alternative SSH login cannot waive this release condition.
- [ ] Commit the successful transport fixture, coordinator foundation and ADR together.

### Task 2 · Separate installation metadata and rendered selections from the UI

**Files** — Modify `app/snippets/SnippetMetadata.java`, `SnippetLibrary.java` in the same package, `app/gui/editor/ServerSnippets.java` and `app/gui/editor/ServerSnippetDialog.java`.
Create `app/snippets/SnippetInstallSpec.java` and `app/snippets/RenderedInstallItem.java`.
Use `SnippetLibraryTest` and `ServerSnippetsTest`.

- [ ] Extract a common source-rendering entry point for manual review and installation before changing behavior.
  Keep Generic command wrapping at the manual-paste boundary.
  Preserve public-key validation, private helper expansion, metadata stripping, local-first lookup and the existing connection-scoped context capture.
- [ ] Define `SnippetInstallSpec(Kind kind, Optional<String> suggestedPath)`, with kinds `MANUAL_ONLY`, `FILE`, and `INSTALLER`, and carry it through catalog entries and templates.
  Default absent `install-type` to manual review, accept exactly `file` and `installer`, and allow `install-path` only on a file.
  Reuse the existing per-entry failure reporting for invalid or conflicting headers.
- [ ] Produce `RenderedInstallItem(SnippetLibrary.Key key, SnippetInstallSpec spec, SnippetLibrary.Source source, String body, Optional<String> destination)` from one selection snapshot.
  Capture the final body after dotenv, scoped variables and selected inputs.
  Store unresolved literal path data until the foreground runner can resolve it.
  Never print a record containing the body or variables through generated diagnostic output.
- [ ] Test a local override with omitted metadata, both new kinds on custom entries, a broken header beside a valid entry, a shebang and CRLF, and a rendered Generic item containing an apostrophe and non-ASCII text.
  Assert that changing `.env` or a helper on disk leaves the captured body intact and that manual review still emits its expected command.
  Run `:app:test --tests '*SnippetLibraryTest' --tests '*ServerSnippetsTest'`.

  In `keepsLegacyOverrideManualWhenBundledVariantGainsInstallerMetadata`, pin both the source and the behavior:

  ```java
  assertThat(entry.source()).isEqualTo(SnippetLibrary.Source.LOCAL);
  assertThat(entry.installSpec().kind()).isEqualTo(SnippetInstallSpec.Kind.MANUAL_ONLY);
  ```

- [ ] Commit the catalog and rendering boundary.

### Task 3 · Decode a bounded private OSC family

**Files** — Modify `core/TerminalOscHandler.java` and `core/TerminalSemanticEventType.java`.
Create `core/SnippetInstallSignal.java` and `SnippetInstallProtocolTest`.
Follow the dispatch pattern in `core/ShellTimeoutSignal.java` and the apply-side ownership rules in ADR 0027.

- [ ] Use the currently free project-local selector `8248` with family `audatty-install` and version `1`.
  Freeze the wire contract in the Task 1 ADR, covering ready/identity, inspection effects, inspection complete, per-item result, failure, cancellation and session end.
  Include a run token, revision, item identifier where applicable and bounded sequence numbers.
  Use the parser’s configured control-string limit (8,192 bytes by default), at most 256 effects and at most 1 MiB of decoded effect metadata per revision.
  Stream exact rendered contents separately from the effect summary and display them from the pinned snapshot.
  Reject excess explicitly before approval; never silently truncate the effects being approved.
- [ ] Add `SnippetInstallSignal.parse(String value, int payloadBytes)` with typed field validation, strict text decoding and a controlled set of actions and outcomes.
  Consume malformed frames in this private namespace without rendering their raw contents.
  Route observations to the attempt’s installer consumer before general semantic history or MCP snapshots.
  GUI strings derived from remote data must be plain text.
- [ ] Feed raw bytes through the parser, including fragmented BEL and ST endings, invalid versions, unexpected kinds, control characters, oversized data and adjacent ordinary output.
  Verify that timeout OSC 8247 still reaches its existing listener and that an installer report alone never authorizes a client write.
  Run `:terminal:core:test --tests '*SnippetInstallProtocolTest' --tests '*ShellTimeoutProtocolTest'`.
- [ ] Commit the protocol slice and its fixtures.

### Task 4 · Give the foreground run exclusive, attempt-scoped input

**Files** — Modify `app/session/SessionInputWriter.java`, `SessionInputDispatch.java`, `TerminalSessionCoordinator.java`, `SessionConnectionAttempt.java`, `SessionSemanticEvents.java`, `SessionCommunicationCapture.java`, `SessionTimeoutController.java` and `ShellTimeoutProtection.java` in the session package.
Create `app/session/ForegroundSnippetInstall.java` and `ForegroundSnippetInstallTest`.

- [ ] Refactor the final serialized writer to admit ordinary writes or writes owned by one attempt-bound lease.
  Use `acquire`, `writeOwned` and `release` operations with token identity and an ownership epoch at both enqueue and dequeue.
  Acquiring the lease waits for any write already inside the transport to finish or fails cleanly before bootstrap.
  Work queued before, during or after a lease must never become eligible merely because the lease subsequently ends.
  Apply the same guard to user input, sensitive input, replay, protocol replies, MCP, anti-idle and shell holds.
  Preserve transport keepalives and independent connections.
- [ ] Implement the state owner with `inspect(List<RenderedInstallItem>)`, `apply(long reviewedRevision)`, `cancel()` and `accept(SnippetInstallSignal)`.
  Bind the state to the original connection attempt and foreground run.
  Sequence discovery, selection, inspecting, reviewed, applying and finished states; Back invalidates the reviewed revision and retains the process.
  A new pane, reconnect, missing acknowledgement or lost process prohibits further sends and records any uncertain outcome.
  Hold the local input lease through confirmed remote release, or provide bounded recovery when confirmation is lost.
  On a lost release acknowledgement show the recovery action and invalidate the run; an expired timer alone cannot prove the prompt is ready for ordinary input.
- [ ] Use the Task 1 carrier only after bootstrap from a suitable prompt.
  Validate the actual foreground identity and show login-shell information only as a suggestion if detection is inconclusive.
  Retain existing paste/sensitive-input checks at bootstrap and at the user-reviewed operation boundary.
  Suppress raw incoming/outgoing installer payload capture for the run, including delayed frames, echoed bootstrap data and failure output.
  Record only a typed reason, bounded counts, run phase and actionable recovery.
- [ ] Test acquisition against an already-entered write, a previously queued command, an anti-idle tick, a shell-hold probe and a delayed old report after reconnect.
  Test Apply without current approval, Back followed by a stale Apply, inspector failure, interruption and diagnostic redaction at both the UI and log sink.
  Run `:app:test --tests '*ForegroundSnippetInstallTest' --tests '*SessionInputWriterTest' --tests '*TerminalSessionCoordinatorTest' --tests '*ShellTimeoutTest'`.
- [ ] Commit the session lifecycle and writer changes.

### Task 5 · Implement publication and the installer-author contract

**Files** — Extend `runner/foreground.sh`; create `runner/install-files.sh`, `runner/installer-api.sh`, `fixtures/verify-snippet-install-files.py` and `doc/components/app/snippet-installer-protocol.md`.
Keep the remote shell implementation independent from Java settings or desktop paths.

- [ ] Define the public child invocation as the category interpreter receiving the rendered script with phase argument `inspect` or `apply`.
  Give each child a private per-item work directory, a separate reporting channel, run/revision/item context, and helper entry points for reporting a planned effect, already-current state, failure and completion.
  Supply a shell-neutral executable helper usable from fish as well as POSIX shells.
  Specify `audatty-install-report effect ID ACTION PATH SUMMARY`, `audatty-install-report result ID OUTCOME`, and `audatty-install-report failure REASON` as literal argument lists.
  The child supplies its item-local effect ID; the coordinator adds the run, revision, item and phase, and translates validated helper records into OSC on behalf of the child.
  Redirect the child’s stdin away from the coordinator’s TTY, and keep its stdout and stderr off the control channel.
  Ordinary output and exit status never create approved effects.
  Document the read-only inspection contract for trusted custom installer authors with an example and exercise it through each interpreter.
- [ ] Freeze the rendered bundle and inspected manifest in a private run workspace.
  Resolve absolute and `~/` paths as literal data under the foreground environment.
  Inspect missing parents, entry type, contents and access settings without changing target configuration.
  Return file create, replace, current or blocked, with the exact final path and bytes under review.
  For a valid final symlink return its resolved path as a new suggestion requiring reinspection; mark dangling links and special files blocked.
- [ ] Stage changes beside their destination, preserve existing access settings on replacement, and create plain files with private, non-executable permissions.
  Compare the original snapshot before publication and implement no-clobber creation.
  Refuse a publication with a typed reason if the platform cannot establish its required access or replacement semantics.
  Review any required directory creation.
  Use stable ordered effect IDs, retain completed outcomes, and stop further publications on cancellation, stale state or failure.
  Clean up only workspace and staging files owned by this run.
- [ ] Test paths with spaces and literal dollar signs, creation and same-content reinspection, symlink reselection, changed parent or file, canceled review, unavailable access preservation and interruption between two files.
  Check that an undeclared effect report fails the current item and cannot enlarge the client-approved manifest.
  State the trust boundary in the author guide: a custom child runs with the account’s permissions and must honor the declared effects, including read-only inspection.
  Verify no Python dependency on the target for bootstrap or plain files; the test driver may use Python outside the target.
  Run `python3 fixtures/verify-snippet-install-files.py runner/` with disposable homes.
- [ ] Commit the runner, public helper contract and publication tests.

### Task 6 · Adapt every bundled installer and compose shared startup edits

**Files** — Update `catalog/catalog.index`; the `integration.*`, `prompt.*`, `timeout.bash`, `sudo.*`, `public-key*`, `tmux-timeout.sh`, `readline-editing.sh`, `tmux-session-defaults.sh` templates and their applicable existing helpers.
Use `catalog/managed-config.sh` as the starting point for managed-block staging.
Create `fixtures/verify-snippet-install-presets.py`; extend `ServerSnippetsTest` and `GenericSnippetPresetsTest`.

- [ ] First separate content generation from publication in the existing managed-config helpers while preserving manual review and standalone behavior.
  Implement wizard entry points for explicitly marked installers.
  Use an invocation-scoped protocol version marker together with the phase argument to select a built-in’s installer behavior; manual review inside a shell with existing positional arguments must still run the ordinary snippet.
  Keep exact source and helper override selection for exported local built-ins.
  Legacy user copies without new metadata continue to support manual review.
- [ ] Compose startup changes targeting one file in memory or a staged copy and publish a single reviewed result.
  Apply color prompt before integration hooks, and Bash timeout after the other prompt hooks.
  Use the effective Bash interactive startup path, Zsh’s applicable `ZDOTDIR` and fish’s applicable configuration directory.
  Inspect custom or login startup chains conservatively and show any additional touched file or prerequisite.
  Surface existing sudo alias/function conflicts and keep runtime credential handling inside the existing Askpass flow.
- [ ] Adapt public-key installation using the existing local `.pub` validation and per-account deduplication.
  Adapt the tmux timeout companion with its existing destination, permissions and per-item Python prerequisite.
  Preserve the Generic presets’ current path selection, hard-link ambiguity and managed-marker checks.
  Accept multiple compatible edits to one startup file only through the shared composer, and block conflicting claims with both snippet names.
- [ ] In disposable homes, install twice through all three shells and Generic, including combined Bash prompt/integration/timeout, malformed markers, pre-existing user hooks, redirected configuration paths and unsupported aliases.
  Inspect the actual next shell startup and confirm the original foreground shell’s settings were not activated during installation.
  Exercise bundled and copied templates, missing optional tools, reviewed public-key inputs, per-item results and the client-supplied hold duration.
  Run `python3 fixtures/verify-snippet-install-presets.py runner/ catalog/` and the two focused app test classes.
- [ ] Commit the verified built-in migration.

### Task 7 · Integrate the Swing wizard and retire the dedicated SFTP upload

**Files** — Modify `app/DesktopOperatorTools.java` and `app/gui/editor/ServerSnippetDialog.java`; create `app/gui/editor/SnippetInstallWizard.java`.
Update `doc/components/app/server-snippets.md` and `doc/configuration/options.md`.
Use `SessionWorkspaceToolsAcceptanceTest` in the existing acceptance source set.
Inspect references to `app/gui/sftp/SftpSnippetUploadDialog.java`, `DesktopTransfers.uploadSnippet`, `ssh/SftpTransferService.java`, `ApacheMinaSftpTransferService.java`, `SftpEndpoint.java` and `SftpFileSystem.java` before removing dedicated upload code.

- [ ] Connect **Install…** to the pinned session and existing settings resolver.
  Show login and effective identity, one selectable shell and Generic, eligible local/built-in sources, editable file paths and required public keys.
  Make rendered custom installer source available before inspection.
  Keep I/O off the EDT and disable actions whose run, revision or selection has gone stale.
- [ ] Implement Choose, Review and Result with Back, Apply and Cancel.
  Group all resolved effects, individual errors, already-current items and exact file content under their snippets.
  Show partial and unconfirmed outcomes and the specific next-startup instructions.
  Treat close as cancellation with appropriate in-progress results.
  Restore focus to the same terminal when available.
- [ ] Switch out **Upload as File…**, remove code and tests used exclusively by that entry point, and keep the ordinary SFTP planner, copy queue, overwrite protections, transfer activity and negotiated protocol diagnostics.
  Retain tests for generic SFTP invariants even if a removed snippet-specific test previously exercised them.
  Keep picker manual review and local copy/replace actions working for legacy entries.
- [ ] Run isolated Swing acceptance for `SessionWorkspaceToolsAcceptanceTest` methods covering a login as `operator` with effective `svc-app`, shell override, mixed file/installer preview, Back with an edited path, Apply, Cancel, disabled stale actions, local copy and manual paste review.
  Use the project’s verified isolated display route with the focused selector `:app:swingAcceptanceTest --tests '*SessionWorkspaceToolsAcceptanceTest.*Snippet*'`.
  Run `:ssh:test --tests '*ApacheMinaSftpTransferServiceTest' --tests '*SftpCopyEngineTest' --tests '*SftpCopyPlannerTest'` and `:app:test --tests '*SftpCopyWorkflowTest' --tests '*SftpCopyQueueTest'` to cover direct host-key, overwrite and progress behavior.
  Record the effective identity and simulated results as typed test assertions, without capturing real terminal data.
- [ ] Commit the UI cutover, removal and user-facing documentation.

## Release evidence and rollback

Retain one evidence index for the implementation listing task commits, exact commands, runtime, counts, explicit skips and diagnostic logs.
Release requires real PTY evidence for the foreground carrier, real changes and repeat installation in disposable homes, and isolated Swing acceptance for the normal entry point.
Record a failing transport or publication invariant as a blocker and keep the working entry point until it is resolved.
Before integration, a rollback removes only the affected task changes in reverse dependency order and preserves the original working-copy changes.
After a remote partial apply, re-inspect the actual target and show managed-block removal guidance where available; completed user-approved effects must remain visible in the result.
