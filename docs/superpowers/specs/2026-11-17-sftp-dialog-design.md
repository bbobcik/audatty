# Audatty SFTP dialog design

## Purpose

Make the existing SFTP dialog a two-pane browser for local and remote files, with particular emphasis on copying small configuration files between live SSH sessions.
Make it easy to verify the destination, inspect an existing file before replacement, and see the outcome of each item in a directory copy.

## Approaches

1. Extend the existing modeless SFTP dialog with two browsers and a dialog-owned transfer queue.
   This fits occasional file and directory copies and keeps the workflow attached to its originating terminal.
2. Introduce a dedicated file workspace with a shared transfer queue.
   This suits operators who regularly manage transfers across several hosts and requires additional window and queue lifecycle work.

The user chose the existing dialog and requested a session-style toolbar for each pane, with toolbar contents to be determined.
The design below proposes defaults for endpoint eligibility, conflict handling, queue lifetime, and file publication.

## Panes and entry points

- From a terminal, pin the left pane to the exact session and connection generation that opened the dialog.
  This applies to docked and detached terminals, the session context menu, and the session inspector.
- Start the right pane on **Local** and offer other live sessions eligible for SFTP.
  Exclude the exact left session and use Audatty's session identity, including the profile, stable session number, and `user@host` with the port when relevant.
  Use the existing verified direct-session admission rules for both remote panes.
- Keep the existing profile-level SFTP entry point usable without a live terminal, with the profile clearly identified on the left and a fixed Local endpoint on the right.
- Put a compact toolbar on each pane using the session toolbar's icon treatment, accessible names, and tooltips.
  The choice and arrangement of buttons are open.
  The right endpoint selector, editable directory path, and pane identity are required controls whose placement can be decided with the toolbar contents.
- Show sortable type icon, name, size, modification date/time, and permissions where the endpoint reports meaningful permissions.
  Distinguish regular files, directories, symlinks, and other entries.
  Use an empty value for unavailable metadata and for directory size.
- Support multi-selection, a quick filename filter, and keyboard navigation.
  Tab moves between the panes, and F5 copies from the focused file table to the opposite pane.
  Preserve the existing local download drop gesture and resolve it through the same copy review and transfer path.
- Keep manual navigation independent in each pane.
  Preserve the explicit, reviewed terminal-directory action for each session-backed pane where Audatty has a fresh observation for that session.
  Start a remote pane in the account's SFTP starting directory when it has no reviewed path.

## Copy and review

- Copy regular files and directories in either direction between the two panes.
  Copy each selected directory by name beneath the destination directory, including empty subdirectories.
  When a same-named destination directory exists, merge its children subject to the normal conflict rules and leave destination-only files in place.
- The review identifies both endpoints and paths, selected items, and the intended direction.
  For a batch, discover conflicts as part of preparation and show file counts and total size where known.
  Existing regular files offer **Skip**, **Replace**, or **Keep both**, with Skip as the default.
  Reserve the generated Keep both name without overwriting another entry.
  Report file/directory conflicts and unsafe destinations as skipped items with a reason.
- Offer **Compare with destination** for an existing regular-file pair from the conflict review.
  Display a bounded, read-only text diff in Audatty and report when the files are binary, too large, or unreadable.
  Keep compared contents in memory for the review and discard them afterward.
  Record the available source and destination change indicators at review, including a content fingerprint when both files were read for a text diff.
  Recheck the reviewed indicators immediately before publication and require fresh approval when a change is detected.
  Use atomic replacement after the final check where the endpoint supports it.
  SFTP rename takes paths and provides no condition on the reviewed file version, so an external write between the final check and rename remains possible.
- Skip symlinks and special files during recursive copy and report them in the summary.
  Check destination path containment, destination symlinks, and endpoint-specific name collisions before writing.
  Detect copies onto the same file or into the source tree wherever the endpoints and resolved paths establish that they refer to the same filesystem.

## Transfer lifecycle

- Capture the source and destination session generations, loaded paths, and selected entries when creating a copy request.
  Revalidate the request when the review is accepted and check its pinned endpoints again at job start.
  Path edits, pane switching, and late directory results affect only the browser state once the request is queued.
  If a pinned session drops, mark that pane unavailable and stop affected jobs with a recovery message.
  Reopen a dialog whose left session dropped, or explicitly reselect the right session after it reconnects.
- Keep the queue in the modeless dialog and allow navigation while jobs run.
  Run one copy job at a time per dialog, with current item, completed item count, byte progress where known, and cancellation.
  Show copied, skipped, and failed items with reasons, and allow retry of incomplete items after a fresh destination check.
  Ask for confirmation before closing a dialog with work pending, then cancel queued and running work and complete cleanup.
  Application shutdown uses the same cancellation and cleanup path.
- Stage each destination file in a restricted, job-owned temporary sibling and publish it only after the complete copy.
  Use a publication operation with the required no-clobber or replacement guarantee, and explain when the endpoint cannot provide it.
  On replacement, preserve the destination owner, group, and mode on POSIX endpoints, and the owner and access control list on local filesystems that expose ACLs in place of POSIX permissions.
  Preserve any additional access ACL the endpoint exposes and state the preservation scope when a remote endpoint reports only POSIX attributes.
  Apply and verify the supported access settings before publication, and report an actionable failure when a required setting cannot be preserved.
  Keep new files owner-only where the destination supports per-file access settings, including files created by Keep both.
  Use the volume access policy where only volume-wide permissions apply and indicate that in the review.
  New directories use the destination's directory creation policy.
  On cancellation or failure, remove the current unpublished stage and report cleanup failures.
  Completed files and directories remain available after a partial copy, and the summary shows which items finished.

## Implementation boundaries

- Refactor the pane's listing, navigation state, and command bindings before adding the second remote endpoint and recursive behavior.
  Keep compatible presentation and endpoint behavior available through the existing entry points during the refactor.
- Keep dialog, session lookup, and copy review orchestration in `app`.
  Use the existing Swing conventions and use Corusco table or command adapters where they simplify the pane implementation.
  Keep filesystem operations, copy coordination, and transport cleanup outside the widgets, building on the transfer engine and staged local downloads in `ssh`.
- Open each remote endpoint with its own authenticated SFTP transport using verified connection parameters and current admission rules.
  Stream cross-session data through bounded buffers on the client with no intermediate local file.
  Reuse a job's remote connections for its batch operations.
- Record redacted transfer activity against the exact participating sessions and use the existing redacted profile activity path for profile-originated dialogs.
  Keep diagnostic reason codes searchable and use the same safe recovery message in the dialog and application log.
  The queue and comparison are operator-facing UI workflows.

## Acceptance and rollout

- Verify menu, inspector, detached-session, and profile entry points, exact identity and selection with multiple sessions from one profile, and familiar per-pane toolbars.
  Exercise sortable columns, keyboard copy, the download drop gesture, stale directory results, endpoint switching, and disconnect and reconnect behavior in the Swing acceptance fixture.
- Exercise local-to-remote, remote-to-local, and both remote-to-remote directions on disposable SFTP endpoints with nested and empty directories, skipped links, and conflicting names.
  Verify Keep both, comparison, destination changes, preservation of existing data and supported access metadata, cleanup on cancellation and failure, and retry after partial success.
- Verify that a queued job's destination stays fixed as the panes change and that admission errors, conflicts, and transfer failures show matching safe recovery text in the relevant log and dialog.
  Use distinct destination files in acceptance checks so a direction error is visible.
- Land the behavior-preserving pane refactor separately from transfer behavior changes.
  Validate the refactor against existing SFTP tests before expanding coverage to the new workflow.
  Roll back feature changes by reverting their commits, with the original dialog entry points available through the refactor boundary.

## Follow-up candidates

Prioritize a read-only directory comparison and reviewable one-way copy preview with include and exclude filters.
Consider session-specific bookmarks, linked browsing, and verified partial-file resume after the core workflow is usable.
Consider same-server `copy-data` when there is a demonstrated need for larger copies and compatible servers advertise the extension.

## References

- [ADR 0012 — Phase 5 Network Power Features](../../../doc/adr/0012-phase-5-network-power-features.md)
- [ADR 0014 — Phase 6–7 Foundation Slices](../../../doc/adr/0014-phase-6-7-foundation-slices.md)
- [ADR 0022 — Corusco Swing Presentation Models](../../../doc/adr/0022-corusco-swing-presentation-models.md)
- [ADR 0026 — Session Workspace and Windowing](../../../doc/adr/0026-session-workspace-and-windowing.md)
- [Audatty roadmap, B15](../../../doc/roadmap.md#b15-integrated-remote-file-and-editing-workflow)
- [Midnight Commander manual](https://github.com/MidnightCommander/mc/blob/master/doc/man/mc.1.in)
- [OpenSSH sftp manual](https://man.openbsd.org/sftp)
- [OpenSSH protocol extensions](https://github.com/openssh/openssh-portable/blob/master/PROTOCOL#L2189)
- [rsync manual](https://download.samba.org/pub/rsync/rsync.1)
- [WinSCP transfer queue](https://winscp.net/eng/docs/transfer_queue)
- [Total Commander feature list](https://www.ghisler.com/featurel.htm)
