# Foreground Snippet Wizard Revision Implementation Plan

> **For agentic workers:** Use `superpowers:executing-plans` to implement this plan task by task in the current checkout, or `superpowers:subagent-driven-development` if the user explicitly chooses delegated execution.
> Track completion with the checkboxes and retain the evidence for each task.

**Goal:** Install snippets through a session-modal wizard that launches foreground inspection and Apply, migrates recognized legacy snippets, and supports Bash, Zsh, fish, and Generic configuration.

**Architecture:** The app owns prepared selections, review state, approval, and an attempt-scoped session capability.
Terminal core decodes bounded observations, and the existing session writer commits authorized commands to SSH.
The remote runner stages an immutable review, exits inspection, and verifies the one-use plan before publishing a later Apply.

**Tech Stack:** Java 25, Swing, existing SSH/session and paste infrastructure, POSIX sh with the existing GNU utility prerequisites, JUnit Jupiter, AssertJ, and disposable Unix PTY fixtures.

**Spec:** Read the [closed design](../specs/2026-11-19-foreground-snippet-wizard-revision-design.md), [ADR 0029](../../../doc/adr/0029-foreground-snippet-installation.md), and [current component guide](../../../doc/components/app/server-snippets.md).
The closed revision design governs the changed workflow.

## Global Constraints

- Use the current checkout and preserve its existing changes.
  Starting state is local `main` at `02615f79`, with pending picker layout code, its acceptance test, the component guide, and the revised design.
  Review those diffs before changing the same files and stage only the task's intended hunks.
- Refactor ownership before changing behavior.
  Keep shell rendering and install models in `app.snippets`, workflow ownership in `app.session`, widgets in `app.gui.editor`, and framing in terminal core.
  Follow ADR 0028's module boundaries.
- Opening the wizard locks only its target attempt until close or attempt loss.
  Keep output and other sessions usable, indicate the lock, reject competing input, and discard blocked input.
- Discovery, Inspect, and Apply are user-requested command sends to the selected foreground shell.
  Preserve paste inspection, sensitive-input policy, MCP authorization, host verification, and connection-attempt guards.
  An OSC observation cannot authorize a send.
- Use a new wizard observation version while preserving `AUDATTY_INSTALL_PROTOCOL=1` and the existing custom helper vocabulary.
  Retain the saved-script path with manual terminal confirmation.
- Preserve the frame limit of 8,192 bytes, 256 effects, and 1 MiB of decoded effect metadata.
  Bound all decoded phase data to 1 MiB and 2,048 records before retention or canonicalization.
- Warn after 60 seconds without a valid report during an active command.
  The approval window and incomplete inspection limit are each 10 minutes.
  Stage at most 64 MiB per revision and four unreclaimed revisions per account scratch root.
  Wait at most 10 seconds for publication locks.
- Stage by client-generated run and revision, bind the reviewed inputs and baselines, and consume a plan once.
  Recheck effective host, user, home, working directory, invoking shell identity, pane/TTY context, and startup roots before Apply.
- Limit Move and Rename to the source filesystem.
  Preserve verified recovery copies outside supported include patterns and never overwrite them.
- Use one sentence per line in Markdown and `ATY-25` commit messages.
  Record significant failures through allowlisted diagnostics with the same recovery in the UI and log.
  Keep rendered code, values, capability identifiers, raw parser output, and transcripts out of application logs.

## Review Focus

| Input or failure | Owning task and assertion |
| --- | --- |
| A local helper uses a bundled ID and the nested account changes before Inspect. | Tasks 2 and 8 require discovery based on resolved provenance and refuse custom execution in the changed context. |
| Back revokes Apply while its writer is paused. | Task 4 proves zero bytes if revocation wins and one in-flight outcome if commit wins. |
| Two dialogs or a saved script use different scratch roots for the same target. | Task 6 shares publication coordination and serializes before final revalidation, including directory overlap. |
| Comment succeeds but migration relocation fails, or a backup still matches the startup glob. | Task 7 leaves the commented source at its original path and places the verified original outside the include set. |
| A small effect list carries an oversized manifest or a stale revision completes late. | Tasks 3 and 5 reject the review before enabling Apply and never replace the current stage. |

## Source Map and Dependency Order

The paths below expand the following repository-relative roots.

| Prefix | Directory |
| --- | --- |
| `snippets/` | `app/src/main/java/cz/auderis/audatty/app/snippets/` |
| `session/` | `app/src/main/java/cz/auderis/audatty/app/session/` |
| `editor/` | `app/src/main/java/cz/auderis/audatty/app/gui/editor/` |
| `desktop/` | `app/src/main/java/cz/auderis/audatty/app/` |
| `gui/` | `app/src/main/java/cz/auderis/audatty/app/gui/` |
| `core/` | `terminal/core/src/main/java/cz/auderis/audatty/terminal/core/` |
| `swing/` | `terminal/swing/src/main/java/cz/auderis/audatty/terminal/swing/` |
| `runner/` | `app/src/main/resources/cz/auderis/audatty/app/snippets/install/` |
| `catalog/` | `app/src/main/resources/cz/auderis/audatty/app/gui/editor/snippets/` |
| `fixtures/` | `app/src/test/resources/cz/auderis/audatty/app/` |

Unit tests belong under their module's matching `src/test/java` package.
GUI tests belong under `app/src/acceptanceTest/java/cz/auderis/audatty/app/`.
Task 1 extracts existing responsibilities before behavior changes.
Then execute Tasks 2–10 in order.
The existing wizard entry point stays on its current behavior until Task 9 switches it to the completed contracts.

## Verification and Evidence

Before each test batch, refresh `audenv recommend test --project .` and use its configured compact route with the task's selectors.
The selectors below are Gradle task arguments for that route.
Refresh AudEnv for shell, runtime, and path boundaries before Unix or isolated display operations.
Keep machine-specific launchers and logs under `.machine_env`.

Extend the existing Java fixture generator and Python PTY checks rather than introducing another shell test framework.
Task 5 adds a reproducible fixture export task, `:app:exportSnippetInstallFixtures -PsnippetFixtureDir=<absolute-output-directory>`.
The new entry point `python3 app/src/test/resources/cz/auderis/audatty/app/verify-snippet-wizard.py <generated-directory> --group <group>` runs each named group on a verified disposable Unix runtime.
Run all three supported interpreters there, and treat a missing interpreter or skipped case as an outstanding gate.
Use a fixture-owned `noexec` mount for the actual mount case and explicit fault injection for publication races.
Container or WSL setup uses the configured AudEnv routes at execution time.

For every task, write the regression cases first, confirm the missing behavior, implement, run its focused checks, and record the command, counts, exit status, and log path.
Use parameterized tests for behavior matrices and controlled clocks, latches, and barriers for race cases.
Run GUI checks headlessly or on an isolated display.
Compile the acceptance sources freely, but never run `swingAcceptanceTest` on the user's desktop by default.
Complete the final focused GUI batch once on the isolated display.

### Task 1 · Extract Install Preparation and Observation from the Dialog

**Files:** Modify `editor/SnippetInstallWizard.java` and `snippets/SnippetInstallBundle.java`.
Create `snippets/SnippetInstallPreparation.java` and `snippets/SnippetInstallRequest.java`.
Tests are `SnippetInstallBundleTest`, `SnippetInstallReviewTest`, and new `SnippetInstallPreparationTest`.

**Interfaces:**

- `SnippetInstallRequest(List<RenderedInstallItem> items)` holds the immutable captured selection and redacts its `toString()`.
- `SnippetInstallPreparation.capture(SnippetLibrary library, List<Selection> selections, Path publicKey, ServerSnippets.Context context) -> SnippetInstallRequest`, with nested `Selection(SnippetLibrary.Entry expected, Optional<String> destination)`.
- Continue using `SnippetInstallReview.accept(SnippetInstallSignal)` and the existing `SnippetInstallBundle.prepare(UUID, List<RenderedInstallItem>)` during the extraction.

- [ ] Add `capturesRenderedBytesAndRejectsChangedMetadata` with two changed-source cases, one public-key case, and one edited destination.
  Assert the returned request cannot change with subsequent library edits and sensitive data is absent from `toString()`.
- [ ] Run `:app:test --tests '*SnippetInstallPreparationTest' --tests '*SnippetInstallBundleTest' --tests '*SnippetInstallReviewTest'` and record the failing new cases.
- [ ] Move source loading, metadata checks, public-key handling, and request assembly out of the Swing worker into `SnippetInstallPreparation`.
  Keep the dialog responsible for collecting inputs and displaying results.
- [ ] Rerun the selectors and compile `:app:compileAcceptanceTestJava`.
  Preserve the existing command and saved-script behavior in the bundle tests.
- [ ] Commit the extraction as `ATY-25 Extract snippet installation preparation`.

### Task 2 · Capture Provenance and Define the Review Model

**Files:** Modify `snippets/SnippetLibrary.java`, `snippets/RenderedInstallItem.java`, and `editor/ServerSnippets.java`.
Create `snippets/SnippetInstallPlan.java`, `snippets/SnippetInstallManifest.java`, and `snippets/SnippetMigrationChoice.java`.
Extend `SnippetLibraryTest`, `ServerSnippetsTest`, and add `SnippetInstallManifestTest`.

**Interfaces:**

- Add provenance to the prepared item for the exact executable source and each resolved helper, with SHA-256 identities and `requiresForegroundDiscovery()`.
  Update all constructor callers, including the fixture generator.
- `SnippetInstallPlan.Key(UUID run, int revision)` and `Phase { DISCOVERY, INSPECT, APPLY }` identify an operation.
- Nested `Context` contains reported display identity and the opaque Linux foreground fingerprint used by the runner, including shell process start identity and boot identity.
- `SnippetInstallPlan(Key key, Context context, Instant deadline, Manifest manifest, String digest)` is the finalized review.
  Nested `Manifest(List<ManifestRecord> records)` contains immutable records, and `ManifestRecord(RecordKind kind, String id, SortedMap<String,String> fields)` preserves a deterministic field order.
  `RecordKind` covers `CONTEXT`, `INPUT`, `BASELINE`, `EFFECT`, `STATE`, `VALIDATION`, `MIGRATION`, and `DEADLINE` with validated per-kind field schemas.
- `SnippetInstallManifest.canonicalBytes(Manifest manifest) -> byte[]`, `parse(byte[] canonical) -> Manifest`, and `sha256(Manifest manifest) -> String` provide the single canonical representation.
- `SnippetMigrationChoice(String candidateId, boolean move, boolean rename, boolean commentOut, Optional<String> directory, Optional<String> basename)` models the independent selections.

- [ ] Add `requiresDiscoveryForLocalExecutableDependency`, `bindsEveryRevalidationInput`, and `canonicalReviewHasStableDigest`.
  Compare fixed Java/POSIX golden bytes for Unicode paths, quoting, context, deadline, source/helper digests, original file and parent identities, absent targets, final contents, and custom state.
  Assert each altered field changes the digest, and metadata matching a bundled ID grants no provenance exemption.
- [ ] Run the four affected app test selectors to confirm failures.
- [ ] Resolve provenance from the actual library reads and retain the reviewed bytes in the request.
  Use a versioned UTF-8/LF manifest with ordered record types, ordinal IDs, and hex-encoded UTF-8 variable fields, and hash that exact byte stream.
  Keep timestamps and fingerprints explicit, supplied values.
- [ ] Rerun the focused selectors with golden digest equality and the unresolved required `@@DIRECTORY_HOOK@@` regression.
  Preserve intentional literal escapes.
- [ ] Commit as `ATY-25 Bind snippet reviews to inputs and file baselines`.

### Task 3 · Add Version 2 Observations and the Pure Review State Machine

**Files:** Modify `core/SnippetInstallSignal.java`, `core/TerminalOscHandler.java`, and `snippets/SnippetInstallReview.java`.
Keep `swing/TerminalPanel.java` as a typed observation bridge.
Extend `SnippetInstallProtocolTest` and `SnippetInstallReviewTest`.

**Interfaces:**

- Parse v2 as `8248;audatty-install;2;RUN;REVISION;PHASE;SEQUENCE;ITEM;KIND[;FIELDS]` with lowercase `discovery`, `inspect`, or `apply`.
- Extend the typed signal with version and phase, preserving v1 parse behavior for the saved-script observer.
- V2 kinds are `context`, `effect`, `manifest-chunk`, `inspection-end`, `effect-result`, `result`, `end`, and allowlisted `failure`.
  Chunks carry a bounded offset and hex data, and `inspection-end` carries record counts, manifest size, deadline, and digest.
- `SnippetInstallReview.begin(Key key, Phase phase)`, `accept(SnippetInstallSignal) -> boolean`, `snapshot() -> Snapshot`, and `invalidate()` govern the state without sending input.
  Nested `Snapshot` exposes state, optional finalized plan, outcomes, warning status, and an optional `SnippetFailure`.
  All `Key`, `Phase`, `Context`, and `Manifest` references in later tasks use the nested types in `SnippetInstallPlan`.
- `tick(Instant now)` handles the deadline and warning with an injected clock.

- [ ] Add protocol matrices for BEL/ST, split input, invalid UTF-8, control text, v1 coexistence, unsupported versions, wrong phase, duplicate or reordered records, and unrelated runs.
  Add `rejectsManifestBeyondPhaseBudget` for 1 MiB plus one decoded byte and `rejectsRecord2049` with an otherwise small effect set.
- [ ] Run `:terminal:core:test --tests '*SnippetInstallProtocolTest'` and `:app:test --tests '*SnippetInstallReviewTest'`.
- [ ] Implement bounded parsing and aggregation before allocation, validate the full manifest digest and expected item coverage, and enable approval only on a complete current inspection.
  Reset sequence per user-started phase and keep old revisions unable to complete the new one.
- [ ] Test warning at 60 seconds, valid late progress, idle approval expiry at 10 minutes, and the separation between a definitive failure and an unconfirmed outcome.
  Require zero command submissions from all report handlers.
- [ ] Rerun the selectors and commit as `ATY-25 Observe bounded staged installation reviews`.

### Task 4 · Own Session Modality and Atomic Command Admission

**Files:** Modify `session/SessionInputWriter.java`, `session/SessionInputDispatch.java`, `session/TerminalSessionCoordinator.java`, and `session/SessionConnectionAttempt.java`.
Create `session/SessionSnippetController.java` and `session/SnippetInstallSession.java`.
Extend `SessionInputWriterTest`, add `SessionSnippetControllerTest`, and extend selected `TerminalSessionCoordinatorTest` cases.

**Interfaces:**

- `TerminalSessionCoordinator.beginSnippetInstallation(BooleanSupplier current, Consumer<SnippetInstallSignal> reports, Runnable changed) -> Optional<SnippetInstallSession>` acquires the target attempt's exclusive capability.
- `SnippetInstallSession.submit(Key key, Phase phase, String command, boolean unknownPromptAcknowledged) -> CompletionStage<CommandReceipt.WriteDisposition>`.
- `SnippetInstallSession.invalidate()`, `isCurrent()`, and `close()` revoke authority, expose attempt validity, and release only the owned lock.
- `SessionInputWriter` adds a private-identity snippet lease and per-action permit whose `commit` and `revoke` share one synchronization boundary.
  Only that lease admits wizard writes, and the blocking SSH write runs outside the admission lock.
- `TerminalSessionCoordinator.snippetInstallationActive() -> boolean` supplies presentation state.
  The capability's current-target check is tied to the original attempt and environment, independent of which session is selected in the workspace.

- [ ] Parameterize rejection for keyboard, mouse, paste, command editor, replay, MCP, parser-generated responses, sudo, automatic hold, and anti-idle, with zero delayed replay after release.
  Cover a conflicting lease and already queued input at acquisition.
- [ ] Add `revocationAndCommitHaveOneWinner` using barriers for Back, Edit, Cancel, close, and attempt replacement.
  Assert zero bytes if revoked first and one in-flight disposition if committed first.
- [ ] Run the writer, controller, and selected coordinator test methods to observe the failures.
- [ ] Implement the capability before routing the wizard through it.
  Reuse paste encoding and review with an owner-specific writer, preserve user input-mode settings, and distinguish unknown prompt acknowledgment from known unsuitable prompt evidence.
  Reuse timeout suspension on entry and keep detached hold and sudo conflicts explicit.
- [ ] Verify target output and another session remain active, old owners cannot unlock new owners, raw capture is ended as in the existing installer path, and disconnect closes the capability.
- [ ] Commit as `ATY-25 Add session-modal snippet command ownership`.

### Task 5 · Stage and Finalize Separate Foreground Commands

**Files:** Modify `snippets/SnippetInstallBundle.java`, `runner/common.sh`, `runner/coordinator.sh`, `runner/discover.sh`, and `app/build.gradle`.
Create `runner/stage.sh`, `runner/manifest.sh`, and `runner/context.sh`.
Create `app/src/test/java/cz/auderis/audatty/app/SnippetInstallFixtureExporter.java`, consolidate generation there, retain `fixtures/SnippetInstallFixture.java` as its source-launch delegate, and create `fixtures/verify-snippet-wizard.py`.
Tests include `SnippetInstallBundleTest` and the PTY fixture groups `stage`, `context`, and `reports`.

**Interfaces:**

- Keep `SnippetInstallBundle.prepare(UUID, List<RenderedInstallItem>)` for the saved script.
- Add `prepare(Key key, SnippetInstallRequest request, Optional<Context> acknowledgedContext) -> SnippetInstallBundle`.
- Add `discoveryCommand(Key key) -> String`, `inspectCommand() -> String`, `applyCommand(SnippetInstallPlan plan) -> String`, and retain `script()` for manual delivery.
- The self-contained launchers locate a per-account private registry within the effective scratch root by run and revision, invoke the runner through `sh`, and use the shared manifest grammar from Task 2.
- Preflight `flock` for descriptor-held stage ownership and allocation guards, and report an unavailable prerequisite before staging.
- The Gradle fixture export task writes deterministic launch files and golden expectations from the compiled test generator.

- [ ] Generate and exercise first-time inspection on an account with no installed helper, `/tmp` mounted `noexec`, a nondefault scratch root, and a scratch root changed before Apply.
  Assert inspection returns to the prompt with no target publication and a complete v2 review.
- [ ] Run bundle tests and the `stage`, `context`, and `reports` fixture groups, first with the unimplemented phase split to confirm regression coverage.
- [ ] Separate preparation, read-only discovery, inspection finalization, and Apply entry points from the current two-phase loop.
  Capture the actual invoking shell before known bootstrap wrappers obscure it.
  On Linux, use the boot identifier, invoking shell PID/start identity, effective numeric UID, home, physical cwd, and TTY/pane data for the opaque foreground fingerprint.
  Use a shell-specific capture envelope where non-exported startup variables such as Zsh `ZDOTDIR` require it.
  Report unavailable context explicitly and exercise manual shell selection and the saved-script recovery.
- [ ] Enforce stage size, incomplete lifetime, four-stage allocation, verified cleanup, revision isolation, and full report budgets.
  Keep the plan deadline in the bound manifest and use a host-side clock for enforcement.
  Emit no protocol response request to the client.
- [ ] Verify locally overridden executable sources require acknowledged discovery, a changed account prevents custom Inspect before execution, and an older inspection cannot replace or clean up a newer stage.
  Run the three fixture groups across Bash, Zsh, and fish.
- [ ] Commit as `ATY-25 Stage foreground installation plans between commands`.

### Task 6 · Verify and Publish One Approved Plan Safely

**Files:** Modify `runner/stage.sh`, `runner/manifest.sh`, `runner/files.sh`, `runner/preset.sh`, and `runner/coordinator.sh`.
Create `runner/publication.sh`.
Extend `fixtures/verify-snippet-wizard.py` with `apply`, `concurrency`, `custom`, and `lifecycle` groups.

**Interfaces:**

- `apply_plan RUN REVISION EXPECTED_DIGEST EXPECTED_RUNNER_DIGEST` is the fixed runner entry point after the launcher pins the verified interpreter input.
- Stage states are `INSPECTING`, `REVIEWED`, `CLAIMED`, and terminal completion or abandonment.
  Liveness ownership and the one-use claim are separate from the approval eligibility deadline.
- Use one account-wide publication gate shared by wizard and saved-script runners in a fixed host-local registry such as `/tmp/.audatty-install-UID`, independent of `TMPDIR`, `HOME`, run, or revision.
  Verify the registry's owner, type, and private mode before use and reject a conflicting registry.
  Preflight `flock` and use descriptor-held locks for publication, staging allocation, and active-stage ownership.
  This deliberately serializes all cooperating publications for that account and host, covering multi-target and ancestor overlap without a multi-lock graph.
  Bound acquisition to 10 seconds and diagnose an unavailable common gate.
- Preserve the existing custom v1 API, invoking custom Apply while holding the gate over its declared write set.

- [ ] Add failure cases for changed context, original snapshots, parent identities, alias target, digest, script, helper, deadline, and duplicate Apply.
  Swap paths after verification and assert execution and publication use the pinned verified copies.
- [ ] Run `apply` and `custom` groups to demonstrate the failing new cases.
- [ ] Implement stage liveness acquisition, private pinning, review verification, shared publication admission, final revalidation, expiry recheck, atomic one-use claim, and existing per-file publication.
  Require final original state to match under the gate, and preserve existing metadata and symlink rules.
  Classify uncertain command delivery and partial publication using confirmed per-effect outcomes.
- [ ] Exercise two runs with distinct scratch roots, reversed target orders, overlapping directories, missing destinations, the saved script, and a compliant custom installer.
  Verify the second writer either observes a changed target or reports busy and never silently overwrites the first result.
- [ ] Test reclamation racing Apply, expiry during a lock wait, on-time publication completing after expiry, forced exit, later cleanup, and preservation of another active stage.
  Verify unchanged v1 custom scripts on both paths and reject unrepresentable effects such as standalone deletion before publication.
- [ ] Run all four groups and commit as `ATY-25 Revalidate and publish single-use snippet plans`.

### Task 7 · Discover and Migrate Recognized Legacy Snippets

**Files:** Create `runner/legacy.sh` and `snippets/SnippetLegacyCatalog.java`.
Modify `runner/preset.sh`, the bundle manifest assembly, and `snippets/SnippetMigrationChoice.java` where validation belongs.
Extend `fixtures/verify-snippet-wizard.py` with `migration` and add `SnippetLegacyCatalogTest`.

**Interfaces:**

- `SnippetLegacyCatalog.signatures() -> List<Signature>` exports bounded known markers and historical fingerprints, with shell, snippet ID, recognized boundaries, and a recognition version.
- Migration observations identify candidates by stable review-local IDs with path, original fingerprint, recognized region, and supported actions.
- Final migration choices are immutable manifest inputs keyed to those IDs and require a new inspection revision.

- [ ] Cover the lab-host `.bashrc.d/*` pattern, `.bashrc` and login include chain, Zsh effective `ZDOTDIR`, fish configuration roots and `conf.d`, mixed files, uncertain matches, symlinks, and backups.
  Assert recognition reads files without sourcing them and filenames alone never authorize edits.
- [ ] Run the catalog test and `migration` fixture group before implementation.
- [ ] Implement bounded discovery in the selected common locations and compose recognized in-place edits with the final startup file update.
  Keep Move, Rename, and Comment out independent and default unselected.
  Show whether the resulting path would still load.
  Reject mixed-file relocation, existing destinations, unsafe aliases, and a cross-filesystem move before mutation.
- [ ] Verify the recovery copy outside all supported include patterns before changing the source.
  Publish the new replacement before disabling a separate old file.
  For a combined action, comment the source in place then perform a same-filesystem no-clobber relocation.
  If relocation fails, retain the commented source and expose the completed comment and pending move with recovery instructions.
- [ ] Inject backup, replacement, comment, and relocation failures, changed sources and destinations, and a changed filesystem boundary.
  Inspect startup after each failure and assert the exact remaining paths and per-effect outcomes.
- [ ] Run the group across the supported shell layouts and commit as `ATY-25 Migrate reviewed legacy server snippets`.

### Task 8 · Validate Staged Startup and Restore Built-in Portability

**Files:** Create `runner/validate.sh`.
Modify `runner/preset.sh`, `runner/common.sh`, `catalog/tmux-session-defaults.sh`, `editor/ServerSnippets.java`, and the existing renderer tests.
Extend `fixtures/verify-snippet-wizard.py` with `validation` and `presets`, reusing existing `verify-snippet-install-presets.py` assertions for the saved script.

**Interfaces:**

- Validation manifest entries carry `PASSED`, `FAILED`, or `NOT_CHECKED`, the checked target, and an allowlisted reason.
- Built-in preset operations execute interpreter-loaded bundled functions rather than temporary executable helpers.
- Custom helpers retain their existing `PATH` contract and undergo executable-location preflight with explicit recovery.

- [ ] Add cases for valid and invalid staged Bash/Zsh/fish code, unavailable parsers, inherited startup variables, mandatory system hooks, unmodeled parser modes, required private markers, and literal escapes.
  Confirm `.tmux.conf` and `.inputrc` are never parsed as shell source.
- [ ] Run `ServerSnippetsTest`, `GenericSnippetPresetsTest`, and the `validation` fixture group to observe the missing outcomes.
- [ ] Implement the safe parser launch profiles from the design, separate invocation failures from syntax failures, and bind the final validation result to the review.
  Use `Not checked` where safe parsing cannot be established.
  Test the actual `@@DIRECTORY_HOOK@@` expansion and the presence of `__audatty_report_directory` in a fresh fixture shell.
- [ ] Make the real built-in integration, timeout, and tmux defaults work with `noexec` staging.
  Preserve all other catalog entries and existing startup ordering and repeat-install behavior.
  Detect passthrough capability using a disposable tmux server, keep existing servers untouched, and include `allow-passthrough on` only when supported.
- [ ] Verify supported, unsupported, and inconclusive tmux versions, missing optional prerequisites, effective configuration roots, and fresh startup in each shell.
  Run `presets`, the existing catalog tests, and the saved-script preset regression group.
- [ ] Commit as `ATY-25 Validate staged startup and support noexec installation`.

### Task 9 · Connect the Session-Modal Wizard and Lock Presentation

**Files:** Modify `editor/SnippetInstallWizard.java`, `desktop/DesktopOperatorTools.java`, `gui/session/ActiveSessionNode.java`, `gui/session/SessionTreePresentation.java`, and `gui/shell/SessionTerminalView.java`.
Add the lock glyph to `gui/WorkspaceIcon.java` and compose it with the existing connection and attention indicators.
Use `gui/connection/ConnectionTreeCellRenderer.java` only if its existing session-row presentation contract needs extension.
Create `session/SnippetInstallWorkflow.java` for GUI-independent transitions.
Add `SnippetInstallWorkflowTest` and `SnippetInstallWizardAcceptanceTest`, and extend the pending `ServerSnippetDialogAcceptanceTest` where its current checks apply.

**Interfaces:**

- `SnippetInstallWorkflow(SnippetInstallSession session, Clock clock, Consumer<Snapshot> changed)` owns the prepared request and current review.
  Its nested `Snapshot` combines the optional prepared request, `SnippetInstallReview.Snapshot`, and action availability for the view.
- Actions are `detect()`, `prepare(SnippetInstallRequest request)`, `inspect(boolean promptAcknowledged)`, `apply(boolean promptAcknowledged)`, `edit()`, `saveScript(Path path)`, and `close()`.
  Actions return or complete with a `SnippetFailure` through the existing diagnostic callback.
- Pass the acquired session capability to the wizard at creation and close it through the window lifecycle, including failed construction and disconnect.
- `ActiveSessionNode` reads the coordinator's lock state, and the tree and terminal view display **Input blocked by the snippet wizard** with a lock indicator.

- [ ] Unit-test workflow transitions with a fake session and fixed clock for discovery, mixed preparation, edits, ready review, Apply, stale completion, expiry, late progress, save fallback, close, and reconnect.
  Assert only explicit user actions submit commands.
- [ ] Run `:app:test --tests '*SnippetInstallWorkflowTest'` and observe the failures before wiring production controls.
- [ ] Replace clipboard-driven controls with Detect, Inspect, and Apply backed by the capability.
  Present originating SSH identity and reported foreground identity separately, show exact rendered source and grouped target changes, and expose independent migration choices with paths and validation status.
  Preserve saved-script delivery and public-key input.
- [ ] Give selection and destination columns useful widths, keep controls visible when resized, open at preferred dimensions without persisting dialog size, and replace stale status from current workflow state.
  Disable target actions through the same authoritative capability and update the lock icon, tooltip, and accessible name on acquisition and release.
- [ ] Add isolated acceptance scenarios through **Session → Shell and Input → Target Server Snippets → Install…** with two sessions.
  Verify the selected session rejects all interaction while the other accepts it, output continues, reports do not retarget after switching sessions, and close or attempt loss clears the lock.
  Cover warning recovery, grouped preview, each migration choice, and saved-script handoff.
- [ ] Compile acceptance sources, run workflow and relevant tree presentation tests, then perform the focused isolated GUI batch with `:app:swingAcceptanceTest --tests '*SnippetInstallWizardAcceptanceTest' --tests '*ServerSnippetDialogAcceptanceTest'`.
- [ ] Commit as `ATY-25 Launch reviewed installations from the session-modal wizard`.

### Task 10 · Complete Compatibility, Diagnostics, and Integration Evidence

**Files:** Update `doc/adr/0029-foreground-snippet-installation.md`, `doc/components/app/server-snippets.md`, and relevant package README files.
Extend `SnippetInstallWizardAcceptanceTest`, `SessionSnippetControllerTest`, and the PTY groups only for cross-boundary gaps found in this gate.

**Interfaces:** Existing production entry points and the tests introduced above constitute the final interface.

- [ ] Update ADR 0029 with the v2 envelope, canonical manifest, phase transitions, limits, one-use claim, lock and cleanup scope, and the acknowledged after-SSH delivery limit.
  Document the preserved v1 custom API, complete effect declaration requirement, and unsupported removal recovery.
- [ ] Update the operator guide with automatic foreground launch, session lock and icon, prompt readiness recovery, migration combinations and backups, `Not checked`, expiry, partial outcomes, tmux activation, and saved-script history implications.
  Verify the picker preview documentation already pending in the checkout remains accurate.
- [ ] Run the focused native module checks for changed protocol, manifest, rendering, state, writer, controller, and presentation tests.
  Run every new Unix group and the existing saved-script launch, account, and preset fixtures.
  Record every shell and optional capability case as passed, failed, or outstanding.
- [ ] Verify safe reason and recovery parity through the real log sink and GUI callback for helper preflight, report timeout, expired review, busy publication, unsafe migration, invalid source, and unconfirmed send.
  Use synthetic private markers and assert they are absent from logs and `toString()` results.
- [ ] Review the full diff against the closed spec and the coverage map below.
  Use verified semantic callers or the current AudEnv-supported change analysis for the touched symbols.
  Reuse Task 9's isolated GUI evidence unless a later production change invalidates it.
- [ ] Commit the integration documentation and final regressions as `ATY-25 Document and verify foreground wizard installation`.

## Spec Coverage and Acceptance Record

| Design responsibility | Tasks |
| --- | --- |
| Provenance, source review, library overrides and complete prepared inputs | 1–2, 8 |
| Bounded v2 reports, digests, state, expiry, and stale-warning recovery | 2–3, 5, 9 |
| Session modality, per-attempt lifecycle, other sessions and icon | 4, 9 |
| Unknown prompt acknowledgment and atomic action revocation | 4, 9 |
| First-time foreground discovery, nested hosts and switched users | 5, 8–9 |
| Staging, pinned verification, cleanup and resource bounds | 5–6 |
| Shared publication, baseline checks, custom v1 compatibility and partial outcomes | 6, 10 |
| Legacy recognition, move/rename/comment combinations and backups | 7, 9 |
| Bash/Zsh/fish parsers, private marker regression, Generic and tmux | 8 |
| Normal menu path, saved script, diagnostics, documentation | 9–10 |

For each task record its commit, selected commands, result counts, relevant fixture groups, and log locations in the execution handoff.
Do not mark acceptance complete while a required shell, `noexec` case, concurrency case, or session-modal GUI case is skipped.

## Stop Conditions and Rollback

- Stop the affected slice if its manifest grammar differs between Java and shell, foreground identity cannot be established where required, or Apply can publish against a different review.
  Resolve the contract and rerun its focused tests before connecting the UI.
- Treat an SSH handoff without trusted completion as unconfirmed and require prompt checking and fresh inspection.
- Keep each task in a separate logical commit.
  Before the Task 9 switch, the current wizard remains usable while the new implementation is exercised through fixtures.
  After integration, rollback means reverting the affected logical commits and retaining legacy saved-script compatibility, with the user's existing remote files handled through reviewed recovery copies.
- This plan's acceptance writes use disposable homes and fixtures.
  Production-host installation is a separate user-requested acceptance action after the implementation evidence is ready.

## Execution Record

Implemented natively in the authorized current `main` checkout, starting at `02615f79`.
The checklists above retain the original requested cases; the evidence below records the checks actually run.

| Task | Commit | Evidence |
| --- | --- | --- |
| Preparation extraction | `2d421d03` | Focused preparation, bundle, and review tests; acceptance compilation. |
| Provenance and manifest | `a475bf43` | Source/helper provenance, canonical bytes, metadata, and rendering tests. |
| Staged observations | `f22b199e` | v1/v2 protocol, ordered reports, budget, digest, and expiry tests. |
| Session ownership | `e87cf7e4` | Writer lease, prompt guards, controller and coordinator tests. |
| Inspect/Apply carrier | `21c78516` | Real Bash/Zsh/fish staging, noexec, changed target and staged-data rejection. |
| Migration | `01807ff8` | Native startup layouts, independent and combined choices, backup and relocation fault injection. |
| Native validation and portability | `a4890d7a` | Native parser modes, noexec built-ins, fresh shell startup and tmux capability checks. |
| Session-modal UI | `50d8f1a4` | Normal menu path, target lock and icon, other-session input, automatic launch, close and disconnect on an isolated display. |
| Documentation and compatibility | `b87e494c` | Saved-script publication, three interactive shell launchers, switched account and tmux, all four catalog categories installed and repeated. |

The single fresh whole-change review identified one critical and seven important findings.
Its fix pass adds verified cleanup identity, normalized custom and migration claims, complete approved-result coverage, local input matching and record schemas, independent foreground root and executable identity, per-action prompt acknowledgment, saved-script validation, and a bounded foreground carrier.
A further startup-hook regression proved that the tmux probe needed a private home and inert command; that check is included in the final evidence.
Final evidence is retained locally at `.machine_env/snippet-wizard-final-evidence.md` with native logs and AudEnv attempt/run identifiers.

Deferred minor: group repeated target paths and show their contributing snippet names in the review.
The existing review shows every effect and its target, and installation behavior is covered independently.
