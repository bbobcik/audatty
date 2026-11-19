# Foreground snippet wizard revision

Design review closed on 2026-11-19 after four EGM rounds.
This design proposes a revision to the interactive wizard in [ADR 0029](../../../doc/adr/0029-foreground-snippet-installation.md).

## Intent

Use **Install…** to inspect and apply server snippets from the wizard, without a clipboard step.
Operate on the effective user and host at the chosen foreground prompt, including a nested SSH session or switched account.
Support Bash, Zsh, fish, and the Generic snippet category.
Show the original SSH connection and the separately reported foreground account, host, home, and shell.
Make the wizard modal for its target session while keeping other sessions available.

On lab-host, the installer stopped with `io` until it used executable scratch space.
The old `.bashrc.d` snippets still loaded before the new managed blocks, and the old integration contained a literal `@@DIRECTORY_HOOK@@`.
The wizard also clipped snippet names, reported the shell as `unknown`, and left a stale timeout warning visible after receiving further reports.
The built-in tmux defaults loaded but left passthrough off.
The `TMOUT` and `PATH` messages observed in a new child Bash require separate diagnosis and do not establish a defect in the installed timeout snippet.
The wizard covers the [interactive path](#operator-flow) and retains a saved-script fallback for operator-managed execution.
The [custom installer contract](#binding-between-inspect-and-apply) permits reviewed code to run under the foreground account, so it relies on that code obeying the inspection rules.

## Approaches

| Approach | Consequence | Decision |
| --- | --- | --- |
| Two foreground commands with a staged plan | Preserves the effective foreground context and works through nested sessions without a separate network route. Each command needs a ready prompt. | Selected |
| One waiting installer with approval on a private channel | Delivers approval to the waiting process without terminal input. A route to that process needs to work across supported nested contexts. | Deferred |
| One foreground process with manual terminal confirmation | Preserves the installer process across inspection and apply. The operator confirms in the terminal. | Retained for the saved-script fallback |

The PTY queue experiment in ADR 0029 rules out sending an automatic reply to a process waiting on the terminal.
OSC reports carry observations for an existing run and never cause the wizard to send terminal input.
Update ADR 0029 and the [server snippet component guide](../../../doc/components/app/server-snippets.md) with the revised launch, report, operator, and custom-installer contracts when implementing the design.

## Session modality

Opening the wizard acquires an exclusive interaction lock on the target session and its current SSH attempt for the lifetime of the wizard.
The target stays visible and continues to receive output.
The session icon shows a lock with the accessible text and tooltip **Input blocked by the snippet wizard**.
Selecting another session leaves the wizard attached to its original target and permits ordinary interaction with the other session.
Disable target controls and reject all competing terminal input at the session writer, including keyboard, mouse, paste, command sends, replay, MCP, and anti-idle traffic.
Do not queue input for delivery after the wizard closes.
Only the wizard's explicitly requested, guarded commands may use this lock to send session input, subject to existing paste and sensitive-input policy.
If the session already has an incompatible workflow or input lock, explain the conflict and allow opening the wizard again after it clears.
Keep the lock through discovery, review, application, and the result display.
Release it and clear the icon when the wizard closes or the target attempt ends.
An ended or replaced attempt leaves the wizard unable to send and must not transfer its lock or approval to a new attempt.
Only the owner can release its lock.
If the target prompt needs keyboard or mouse input, instruct the operator to close the wizard, ready the prompt, and reopen it for a fresh run.

## Operator flow

1. From **Install…**, select a shell and the eligible snippets, including Generic entries.
   **Detect foreground shell** uses the same prompt check and reviewed command path as inspection.
   Determine the invoking shell at the launch boundary, accounting for wrapper processes.
   Keep the detected foreground shell separate from the selected snippet shell and any login-shell hint.
   Offer manual selection when detection is inconclusive.
   Give the snippet names and destinations room to display at the preferred window size and when resized.
2. Review the prepared contents, including rendered custom installers that will run during inspection.
   Before Inspect can execute custom code, use read-only discovery to establish and show the effective foreground context.
   Clicking Inspect acknowledges that context, and the remote launcher verifies it before invoking the reviewed custom code or helper.
   Offer the saved-script fallback if the context cannot be established or verified.
   Built-in read-only inspection can start without that preceding discovery step only when the exact resolved executable snippet sources and helpers are verified as bundled.
   Treat a locally resolved executable source or helper as custom even if its ID and metadata match a built-in.
   **Inspect** starts the prepared command on the pinned connection attempt through the existing guarded terminal input path.
   If Audatty knows the terminal is busy, at a password prompt, in an alternate-screen application, or contains a draft, disable the action and explain how to make the prompt ready.
   If readiness is unknown, the operator confirms the intended shell is at an empty prompt.
   Submit one guarded command per click and check the complete encoded input against the existing terminal-input limit before enqueueing it.
   Route an oversized launch to **Save script file…** without sending a prefix.
   At the writer, recheck the wizard lock owner, attempt, action, run, revision, operator approval and available prompt evidence.
   Revocation by Back, Edit, Cancel, or close and the writer's commit to SSH must be mutually exclusive decisions.
   If revocation wins or a guard becomes invalid before commit, send zero bytes.
   If the prompt guard became invalid, ask the operator to check the prompt again.
   If the writer commits first, treat the operation as in flight and show its confirmed or unconfirmed outcome.
   These checks cannot recall bytes already handed to SSH or guarantee that the remote foreground reader stays the same.
   The apply runner independently verifies the intended context before publishing changes.
3. Show the account, host, shell, reviewed file effects, migration candidates, and activation instructions.
   Group changes to the same file together so the user can distinguish its final update from each contributing snippet.
   Editing the prepared selection, migration actions, or destinations immediately disables Apply and invalidates the old review in the wizard.
   The operator starts another inspection to stage and check the changed plan on the remote host.
   Apply becomes available only after the wizard accepts the new finalized review.
   A late completion for the old revision cannot enable it.
4. Inspection completes and returns control to the shell.
   **Apply** starts a short command for the exact reviewed plan.
   Require the same prompt checks as **Inspect** and an operator check when readiness is unknown.
   Display per-item outcomes, including already current, skipped, and unconfirmed effects, and how to activate the settings.
5. Before Apply is dispatched, **Cancel** or **Back** invalidates the review locally and prevents publication of runner-managed changes.
   A closed, expired, or disconnected run cannot be resumed by the wizard.
   After dispatch, keep the progress visible and allow closing with an explanation that application may still finish.
   Closing observation does not send a terminal interrupt or roll back published effects.
   Keep **Save script file…** as the operator-managed fallback for large selections, values the operator wants to keep out of shell history, or sites where the wizard cannot receive reports.
   The saved script retains manual foreground approval and shares the installer validation and publication logic.
   Close the wizard to release the target before starting the saved script manually.
   Explain that a launch command can appear in shell history, including expanded variable values.

## Binding between Inspect and Apply

Inspection stages the rendered inputs, exact effects, snapshots, and custom installer state in a private, short-lived directory owned by the effective account.
Built-in staging must accept ordinary data storage on a `noexec` filesystem.
The client allocates the run and revision identifiers.
Each run and revision pair gets a new private staging directory that another revision cannot replace or clean up.
The Inspect and Apply launchers derive the same private staging location from the foreground scratch context and that pair, so a fresh remote account needs no preinstalled entry point.
The fixed Apply launcher verifies ownership, expected entry types, and the runner digest against the locally prepared runner before invoking it through its interpreter.
The launcher executes the verified bytes from a pinned snapshot under its control.
A missing stage or changed scratch location requires a fresh inspection.
The wizard accepts completion only after receiving the complete ordered report stream for the active revision.
The wizard computes a canonical review digest over the original inspected context, the digests of the client-prepared inputs and executable sources and helpers, and the finalized manifest and ordered effects.
The manifest includes final content identity for runner-managed effects, declared effects for custom installers, and digests of the staged state the runner retains from custom inspection for Apply.
It binds every expected baseline that Apply uses for revalidation, including original content digests, expected absence, entry type, ownership and permissions, parent identities, and resolved aliases.
It also binds the remote approval deadline.
Accept the finalized review only when its digest matches the completion report.
Construct **Apply** locally using fixed syntax, the client-generated identifiers and runner identity, and the verified digest of the approved review.
Reported paths, shell labels, and other remote text never become command text.
Bind the plan to one originating SSH attempt and the reported foreground account, host, home, and terminal context.
The remote apply entry point verifies the staged plan and the effective context again, including the working directory and a host-local identity check for shared home directories.
Verify the staged manifest against the approved binding before using it as the source of expected state or claiming the plan.
Verify the actual staged contents, including original snapshots, against their bound digests before use.
Execute custom code and helpers, read the original snapshots, and publish staged contents from the same verified bytes or runner-controlled copies.
Keep the verified inputs pinned through use instead of reopening the original staging paths.
This integrity check assumes the effective account and remote host are trusted.
Identify the invoking foreground shell independently of the terminal device name so a reused pane or TTY cannot accept the old plan.
Verify the reviewed startup roots and interpreter context again before invoking installers.
Require another inspection if the context cannot be verified.
Changed identity, stale or replaced plans, another pane, and replays fail before publication.
Hold live ownership of the stage while verifying it, waiting for publication locks, and applying changes.
Acquire that ownership atomically with respect to stage reclamation.
After lock acquisition and revalidation, enforce the bound approval deadline and consume the plan with an atomic claim immediately before the first publication mutation.
If the deadline has passed at that boundary, end without publishing.
If publication begins within the deadline, let it finish with the stage held even if the approval window closes.
Revalidate the reviewed target paths, original contents, entry types, and relevant permissions before writing and at the corresponding publication boundaries.
Serialize final revalidation and publication for overlapping resolved targets among cooperating Audatty runs, including the saved-script runner.
Both runners use a common publication lock namespace independent of their scratch roots.
Coordinate on stable resolved destination names, including absent entries, and treat declared directory changes as overlapping their affected descendants.
Acquire the complete lock set in a deterministic order with a bounded wait of up to 10 seconds and respect the approval deadline when one applies.
Reject the affected transaction before publication if shared coordination cannot be established, and report the reason and recovery.
Recognize supported aliases of a destination and recheck its parent and file identity under that protection.
Block unresolved aliases and changed paths using the existing unsafe or changed target diagnostics.
Publication remains atomic per supported file operation, and outside writers do not participate in Audatty's serialization.
Compose overlapping effects only when the runner determines the exact final file contents.
Block incompatible claims and overlaps whose final bytes the runner cannot determine, including declared custom effects that collide with built-in writes or migration.
Custom installers execute operator-reviewed source with the effective account's privileges during inspection.
Before executing it, verify the source and helper bytes against the prepared selection.
The custom installer contract requires read-only inspection and a complete declaration of target writes through inspect effects.
Preserve the meanings of all version 1 effects.
Standalone deletion and other writes that version 1 cannot represent are ineligible for managed custom installation.
Direct the operator to the item's standalone instructions in those cases.
Audatty's built-in migration actions handle their reviewed removals separately from the custom installer API.
Apply may change only those declared targets under that contract.
The wizard and saved-script runners resolve the full declared destination set and hold its publication locks from final revalidation through custom Apply.
If the runner cannot safely resolve the set, stop that item and explain how to use its standalone instructions or remove it from the selection.
The runner relies on compliant custom code because it runs without a sandbox.
Custom installers remain responsible for snapshotting and revalidating any additional dependencies they use, through their existing private work directory.
The runner does not export a copy of the user's full environment into that directory.
The wizard never retries a command automatically after an uncertain send or result.
After an interruption, show the last confirmed outcomes and label remaining effects unconfirmed.
If a send may have left part of a command at the prompt, tell the operator to close the wizard and check and clear the prompt before starting a fresh inspection.

Use a new OSC observation version for wizard runs.
Retain the custom installer API at `AUDATTY_INSTALL_PROTOCOL=1` in both runners.
Translate the existing `audatty-install-report` declarations and inspect/apply transition outcomes into the wizard's new observations at the runner boundary.
Discovery ends with verified report completeness for the stated foreground context, inspection ends with the finalized review and its digest, and application ends with the confirmed result of the admitted effects.
A terminal failure can end any of those phases.
A completed inspection report establishes the staged review but does not by itself verify prompt readiness.
Legacy, unsupported, and phase-incompatible reports cannot enable Apply.
The saved-script fallback retains its manual terminal confirmation.
Use the current frame-size limit and ADR 0029's limits of 256 effects and 1 MiB of decoded effect metadata.
Across a phase, retain at most 1 MiB of decoded data and 2,048 records in total, including manifest and baseline records.
Check those limits before retaining or canonicalizing records and report a bounded failure with guidance to reduce the selection.
Ignore reports for unrelated runs and revisions.
Keep Apply unavailable if any required report is missing, invalid, or out of sequence, or if a review limit is exceeded.
Use the 60-second no-report warning only while waiting for discovery, inspection, or application reports.
A valid late report updates the status and clears the warning when the attempt, revision and phase are still current.
While waiting for user approval, show the reviewed plan and its approval deadline instead of a report warning.
Use the same allowlisted reason and recovery in the wizard and application logs.
Keep rendered snippets, plan identifiers that confer authority, raw terminal output, and resolved variable values out of logs.
Give the finalized plan a 10-minute approval window enforced on the remote host.
Disable Apply when the displayed plan expires and offer fresh inspection.
Limit runner-managed staging to 64 MiB per revision and allow up to 10 minutes to finish an inspection before abandoning its incomplete stage.
Apply the size limit before retaining runner-managed content and reject custom work that exceeds the limit before finalizing the review.
The runner cleans its stage when inspection fails or Apply ends, and retains a completed inspection until Apply or expiry.
After an interrupted run, expire the stage without another terminal send.
A forced exit can leave private files on the host until cleanup.
Before allocating a stage, reclaim expired stages verified as Audatty-owned in the effective account's current scratch root only after confirming they have no live holder.
Keep at most four unreclaimed managed revisions in that root and enforce the count together with allocation.
If the limit is reached, preserve active or unverified entries and report how to recover before trying again.

## Legacy discovery and migration

Inspect known Audatty metadata, managed markers, and bounded fingerprints for recognizable older snippets.
Use the effective Bash startup locations and known `.bashrc.d` conventions, Zsh startup locations under its effective `ZDOTDIR`, and fish `config.fish` and `conf.d` under its effective configuration directory.
Reuse the existing startup destination resolver.
Follow only explicitly supported include conventions and flag uncertain matches without offering automatic edits to them.
Scan specific common locations and never execute user startup files to discover what they load.

Offer **Move**, **Rename**, and **Comment out** as independently selectable actions for each recognized candidate.
Move changes the containing directory and Rename changes the basename, so both can contribute to one destination for the same file.
Require Move and Rename to stay on the source filesystem and revalidate that boundary before publishing.
If a destination crosses filesystems, offer choosing a destination on the source filesystem or commenting out the recognized fragment in place.
Move and Rename fail without falling back to copying and deleting if the filesystem cannot perform the reviewed rename.
If combined with Comment out, follow the reviewed replacement order and, after verifying the backup, comment the source in place before relocating it by no-clobber rename.
If commenting fails, leave the original source in place without renaming it.
If relocation fails after commenting succeeds, leave the commented file at its original path and report the completed comment, pending relocation, and backup path.
Show those partial outcomes in the review before applying the combined action.
Comment out is available only when the complete legacy script or the exact block within it can be identified safely.
Show source and destination paths, the edited region or file, and the recovery path before approval.
Show whether the action is expected to stop the old code from loading.
On lab-host, a rename that leaves a file matched by `.bashrc.d/*` does not disable it, so the review must explain that and offer an effective move or comment action.
Keep actions unselected by default, and show the remaining conflict or warning if the operator leaves a recognized older copy active.
Block moves or renames that would remove unrelated startup logic from a mixed file, and block unsafe targets and destination collisions.
Recheck the source and destination before publication, create and verify a recovery copy before mutating the legacy source, and never overwrite a backup.
Keep original recovery copies in a private location outside supported startup paths and include patterns, and show that location in the review.
Compose edits to one file before publication.
For separate files, publish the replacement before disabling the old snippet, leaving the old copy loadable if replacement fails.
If disabling the old copy fails after the replacement succeeds, report the completed write and the remaining legacy effect separately.

## Installer and startup validation

Remove the built-in installer’s dependency on directly executing helpers from temporary storage.
Use the existing interpreter and bundled code for built-in operations.
Preserve the documented `audatty-install-report` command on custom installers' `PATH`, including their inspect/apply work directory and protocol contract.
Preflight the custom helper in its permitted location and identify the affected selection if the helper cannot run.
Offer recovery by using an approved helper location or removing that item from the selection.
Do not change mount settings or silently redirect executable work to the home directory.

Before enabling Apply, syntax-check the final staged Bash, Zsh, and fish startup and include files changed by the runner, using their native parser in a separate noninteractive process and a sanitized startup environment.
Use a profile-free Bash invocation with `-n`, a Zsh `-f -n` invocation only where any mandatory system startup hook is known to remain nonexecuting, and fish with `--no-config --no-execute` where available.
Exclude inherited startup environment hooks and verify each supported invocation with fixture startup hooks that detect unintended execution.
Show **Not checked** in the ordinary Apply review when the actual environment cannot safely run the parser, the effective parser mode is unsupported, or the parser cannot start.
Block Apply on a confirmed syntax error and identify its file without logging raw parser output.
Validate Generic configuration according to its preset, without passing `.tmux.conf`, `.inputrc`, or similar data through a shell parser.
Block Apply for an unresolved required Audatty substitution in rendered managed code, while honoring supported literal escapes.
An unresolved token can be valid shell syntax, so check it separately from the parser.
Bash `RETURN` tracing can help diagnose actual startup behavior in a disposable fixture, since sourcing the file executes it.
Do not run real account startup files automatically as an installation check.

Add `allow-passthrough on` to the reviewed **tmux session defaults** when the installed version supports it.
For an unsupported version or inconclusive capability check, show that passthrough was omitted and how to recover.
Explain how to activate the new configuration.
If the current tmux server filters the reports, direct the operator to a foreground prompt for the intended account that passes them or to the saved-script fallback.

## Acceptance

- Install integration, timeout, and tmux defaults in a disposable lab-host-like fixture with `noexec` temporary storage, a Bash `.bashrc.d/*` loader, and recognizable legacy files.
- Verify a fresh account with no preinstalled helper, a nondefault scratch directory, and a scratch location changed between Inspect and Apply.
- Verify Bash, Zsh, and fish detection and manual selection, including valid, invalid, and unavailable native syntax checks, preservation of unrelated startup code, and real startup in disposable fixtures.
- Verify Generic handling and supported, unsupported, and inconclusive tmux passthrough detection.
- Verify each migration action and the combinations, including a rename that still matches the load pattern, backup recovery, and a changed file or destination collision after review.
- Reject a cross-filesystem move during inspection and a changed filesystem boundary during Apply before mutating the legacy source.
- Verify in a fixture startup that a disabling migration leaves both the obsolete code and its backup inactive.
- Inject failures when backing up, publishing a replacement, and disabling the old source, and confirm the reviewed publication order and per-effect results.
- Inject a relocation failure after commenting succeeds and verify the remaining path, backup, and distinct outcomes.
- Verify that a clean install, repeat install, an unresolved required substitution, and an intentionally escaped marker produce the correct preview and outcome.
- Verify that the rendered Bash integration contains the directory reporting hook and that an unresolved `@@DIRECTORY_HOOK@@` in the managed block prevents publication.
- Install an unchanged v1 custom installer through the wizard and the saved-script path.
- Confirm an unsupported custom effect such as standalone deletion is refused before publication and that reviewed built-in migration remains available.
- Exercise permitted and blocked custom helper execution, a declared custom effect that overlaps another effect, and a destination set the runner cannot resolve safely.
- Switch the effective account after discovery and verify that custom Inspect never executes in the changed context, including a local override with a built-in ID and a locally resolved executable helper.
- Reject a replaced staged context with identical effects, a replaced custom script with unchanged declarations, and a replaced original snapshot and stored checksum.
- Replace the staged runner and staged data after verification and before use, and verify that only the verified bytes can be consumed.
- Exercise two approved plans against the same original file, including a custom declared write, and changes to a parent or resolved alias before publication.
- Exercise the wizard and saved-script runners with distinct scratch roots and opposite input order for overlapping file and directory targets, including an absent destination.
- Exercise first-time installation, nested and switched account targets, busy and unknown prompts, and changed foreground host, account, or pane between Inspect and Apply.
- Verify zero terminal bytes when a pre-dispatch guard fails, zero target writes when the runner starts under the wrong context, and an unconfirmed outcome with no automatic retry when SSH accepted the command but no trusted completion follows.
- Pause writer dispatch and test both orderings of action revocation and commit to SSH.
- Verify the lock and session icon throughout the wizard, blocked input from competing sources, normal interaction with another session, and release on close or attempt loss without replaying blocked input.
- Cover missing, reordered, filtered, oversized, unsupported-version, and wrong-phase reports, plus late messages during discovery or application and a mismatched review digest.
- Refuse an oversized manifest with an in-budget effect list and a report stream that exceeds the record limit.
- Let an older inspection finish after a newer stage is created and verify that it cannot alter that stage or enable Apply.
- Cover oversized and interrupted launches, abandoned incomplete stages, and expiry while the approval screen is idle.
- Force a staging process to exit and verify next-allocation cleanup, the retained-stage bound across repeated preparations, and preservation of an active stage.
- Test expiry while Apply is waiting for locks, and test reclamation after the deadline while an Apply that started publication on time still holds the stage.
- Verify inherited startup hooks cannot execute during a supported parser check and that unsafe or unavailable invocations differ from confirmed syntax errors.
- Verify that cancel, expiry, duplicate Apply, interrupted dispatch, and reconnect cannot trigger unreviewed writes or an automatic follow-up send.
- Check the wizard layout and progress recovery on an isolated display, and verify the matching safe diagnostics in the log.
