# Foreground snippet wizard revision

Draft for review on 2026-11-19.
This design proposes a revision to the interactive wizard in [ADR 0029](../../../doc/adr/0029-foreground-snippet-installation.md).

## Intent

Use **Install…** to inspect and apply server snippets from the wizard, without a clipboard step.
Operate on the effective user and host at the chosen foreground prompt, including a nested SSH session or switched account.
Support Bash, Zsh, fish, and the Generic snippet category.
Show the original SSH connection and the separately reported foreground account, host, home, and shell.

On lab-host, the installer stopped with `io` until it used executable scratch space.
The old `.bashrc.d` snippets still loaded before the new managed blocks, and the old integration contained a literal `@@DIRECTORY_HOOK@@`.
The wizard also clipped snippet names, reported the shell as `unknown`, and left a stale timeout warning visible after receiving further reports.
The built-in tmux defaults loaded but left passthrough off.
The `TMOUT` and `PATH` messages observed in a new child Bash require separate diagnosis and do not establish a defect in the installed timeout snippet.

## Approaches

| Approach | Consequence | Decision |
| --- | --- | --- |
| Two foreground commands with a staged plan | Preserves the effective foreground context and works through nested sessions without a separate network route. Each command needs a ready prompt. | Selected |
| One waiting installer with approval on a private channel | Delivers approval to the waiting process without terminal input. A route to that process needs to work across supported nested contexts. | Deferred |

The PTY queue experiment in ADR 0029 rules out sending a reply to a process waiting on the terminal.
OSC reports carry observations for an existing run and never cause the wizard to send terminal input.

## Operator flow

1. From **Install…**, select a shell and the eligible snippets, including Generic entries.
   **Detect foreground shell** uses the same prompt check and reviewed command path as inspection.
   Determine the invoking shell at the launch boundary, accounting for wrapper processes.
   Keep the detected foreground shell separate from the selected snippet shell and any login-shell hint.
   Offer manual selection when detection is inconclusive.
   Give the snippet names and destinations room to display at the preferred window size and when resized.
2. Review the prepared contents, including rendered custom installers that will run during inspection.
   **Inspect** starts the prepared command on the pinned connection attempt through the existing guarded terminal input path.
   If Audatty knows the terminal is busy, at a password prompt, in an alternate-screen application, or contains a draft, explain what to clear before starting.
   If readiness is unknown, the operator confirms the intended shell is at an empty prompt.
   Check the attempt and available evidence again before dispatch.
   Use paste inspection and the existing sensitive-input and terminal-writer gates.
3. Show the account, host, shell, reviewed file effects, migration candidates, and activation instructions.
   Group changes to the same file together so the user can distinguish its final update from each contributing snippet.
   If the user changes migration actions or destinations, prepare a fresh final preview before enabling **Apply**.
   Any additional inspection command follows the same prompt check and requires an operator action.
4. Inspection completes and returns control to the shell.
   **Apply** starts a short command for the exact reviewed plan.
   Require the same prompt checks as **Inspect** and an operator check when readiness is unknown.
   Display per-item outcomes, including already current, skipped, and unconfirmed effects, and how to activate the settings.
5. Before Apply is dispatched, **Cancel** or **Back** invalidates the review locally and leaves target files untouched.
   A closed, expired, or disconnected run cannot be resumed by the wizard.
   After dispatch, keep the progress visible and allow closing with an explanation that application may still finish.
   Closing observation does not send a terminal interrupt or roll back published effects.
   Keep **Save script file…** as the operator-managed fallback for large selections, values the operator wants to keep out of shell history, or sites where the wizard cannot receive reports.
   The saved script retains manual foreground approval and shares the installer validation and publication logic.
   Explain that a launch command can appear in shell history, including expanded variable values.

## Binding between Inspect and Apply

Inspection stages the rendered inputs, exact effects, snapshots, and custom installer state in a private, short-lived directory owned by the effective account.
The staging area should accept ordinary data storage on a `noexec` filesystem.
The terminal command for **Apply** is constructed locally from fixed syntax and a bounded identifier for the finalized review.
Reported paths, shell labels, and other remote text never become command text.
Bind the plan to one originating SSH attempt and the reported foreground account, host, home, and terminal context.
The remote apply entry point verifies the staged plan and the effective context again, including the working directory and a host-local identity check for shared home directories.
Identify the invoking foreground shell independently of the terminal device name so a reused pane or TTY cannot accept the old plan.
Verify the reviewed startup roots and interpreter context again before invoking installers.
Require another inspection if the context cannot be verified.
Changed identity, stale or replaced plans, another pane, and replays fail before publication.
Consume a plan once, using an atomic claim before the first write.
Revalidate the reviewed target paths, original contents, entry types, and relevant permissions before writing and at the corresponding publication boundaries.
Custom installers remain responsible for snapshotting and revalidating any additional dependencies they use, through their existing private work directory.
The runner does not export a copy of the user's full environment into that directory.
The wizard never retries a command automatically after an uncertain send or result.
After an interruption, show the last confirmed outcomes and offer fresh inspection.

Use versioned, bounded reports and track discovery, inspection, approval-ready, applying, and terminal outcomes explicitly.
A completed inspection report identifies the staged plan but does not by itself verify prompt readiness.
Drive the status line from the current state so a subsequent report replaces any temporary delay warning.
Use the same allowlisted reason and recovery in the wizard and application logs.
Keep rendered snippets, plan identifiers that confer authority, raw terminal output, and resolved variable values out of logs.
Expire an abandoned plan without requiring another terminal send, and clean private scratch at apply completion or during a later safe cleanup.
Expiry prevents further apply even if a forced exit leaves private files behind.

## Legacy discovery and migration

Inspect known Audatty metadata, managed markers, and bounded fingerprints for recognizable older snippets.
Use the effective Bash startup locations and known `.bashrc.d` conventions, Zsh startup locations under its effective `ZDOTDIR`, and fish `config.fish` and `conf.d` under its effective configuration directory.
Reuse the existing startup destination resolver.
Follow only explicitly supported include conventions and flag uncertain matches without offering automatic edits to them.
Scan specific common locations and never execute user startup files to discover what they load.

Offer **Move**, **Rename**, and **Comment out** as independently selectable actions for each recognized candidate.
Move changes the containing directory and Rename changes the basename, so both can contribute to one destination for the same file.
If combined with Comment out, retain an original recoverable copy and place the commented version at the reviewed destination.
Comment out is available only when the complete legacy script or the exact block within it can be identified safely.
Show source and destination paths, the edited region or file, and the recovery path before approval.
Show whether the action is expected to stop the old code from loading.
On lab-host, a rename that leaves a file matched by `.bashrc.d/*` does not disable it, so the review must explain that and offer an effective move or comment action.
Keep actions unselected by default, and show the remaining conflict or warning if the operator leaves a recognized older copy active.
Block moves or renames that would remove unrelated startup logic from a mixed file, and block unsafe targets and destination collisions.
Recheck the source and destination before publication, preserve the original for recovery, and never overwrite a backup.
Compose edits to one file before publication.
For separate files, publish the replacement before disabling the old snippet and report both outcomes if only one succeeds.

## Installer and startup validation

Remove the built-in installer’s dependency on directly executing helpers from temporary storage.
Use the existing interpreter and bundled code for built-in operations.
Preserve the documented `audatty-install-report` command for custom installers, including their inspect/apply work directory and protocol contract.
When a custom installer needs executable scratch, preflight the helper in its permitted location and report a specific failure and recovery if it cannot run.
Do not change mount settings or silently redirect executable work to the home directory.

Before enabling Apply, syntax-check the finished staged startup files with their native parser in a separate noninteractive process.
Use Bash `-n`, Zsh `-n`, and fish `--no-execute` as the starting points and verify that the selected invocations do not execute startup hooks.
If validation cannot run safely, show the affected file as unchecked in the review and leave the decision to the operator.
Reject an invalid staged edit and identify its file without logging raw parser output.
Validate known Audatty substitution tokens in rendered managed code separately because an unresolved token can be syntactically valid.
Bash `RETURN` tracing can help diagnose actual startup behavior in a disposable fixture, since sourcing the file executes it.
Do not run real account startup files automatically as an installation check.

Add `allow-passthrough on` to the reviewed **tmux session defaults** when the installed version supports it.
For an unsupported version or inconclusive capability check, show that passthrough was omitted and how to recover.
Explain how to activate the new configuration and how to start inspection if the current tmux server filters reports.

## Acceptance

- Install integration, timeout, and tmux defaults in a disposable lab-host-like fixture with `noexec` temporary storage, a Bash `.bashrc.d/*` loader, and recognizable legacy files.
- Verify Bash, Zsh, and fish detection and manual selection, native syntax validation, preservation of unrelated startup code, and real startup in disposable fixtures.
- Verify each migration action and the combinations, including a rename that still matches the load pattern, backup recovery, and a changed file or destination collision after review.
- Verify that a clean install, repeat install, and a changed or invalid rendered template produce the correct preview and outcome.
- Exercise custom installer compatibility and the executable-helper diagnostic.
- Exercise first-time installation, nested and switched account targets, busy and unknown prompts, and changed foreground host, account, or pane between Inspect and Apply.
- Verify that cancel, expiry, duplicate Apply, stale reports, interrupted dispatch, and reconnect cannot trigger unreviewed writes or an automatic follow-up send.
- Check the wizard layout and progress recovery on an isolated display, and verify the matching safe diagnostics in the log.
