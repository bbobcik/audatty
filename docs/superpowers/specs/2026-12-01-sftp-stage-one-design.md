# Audatty SFTP Stage One Design

Status is proposed for review.

## Scope

Stage one combines the selected navigation improvements, basic remote file management, read-only remote viewing, completion notifications, and two presentations of the session's SFTP workspace.
It builds on the existing two-pane browser, reviewed copy workflow, and queue.
Remote edit and upload-on-save, synchronization, partial-file resume, and new MCP operations are outside stage one.

## Presentation and session ownership

Use one workspace for the exact live session and connection attempt that opened it.
Move the same Swing content between a session-local layered pane and a modeless SFTP window.
Paths, selection, text filters, right endpoint, queue, and pending work survive the move.
The overlay covers the terminal viewport inside the session border and leaves the session toolbar visible.
Its translucent background shows the terminal underneath, with opaque text and selection surfaces where needed for readability.
The overlay receives pointer, scrolling, keyboard, and paste interactions while focused.
Shell output continues to render, and displaying the overlay keeps the terminal's existing viewport size.

The session toolbar's SFTP icon is inactive while closed and selected while the workspace is open in either mode.
From closed, press it to open the last mode used in this live session, with **Separate window** as the initial mode.
While open, press the same icon to switch modes.
The tooltip and accessible name identify the current mode and the next action.
The existing SFTP menu action and shortcut offer the same switch when the toolbar is hidden.
Session Inspector opens or reveals the workspace and applies a newly reviewed shell directory after a freshness check.
Saved-profile SFTP still opens a separate window.
Use **Close SFTP** or Escape inside the workspace to close it and return focus to the owning session when it is visible.
If work is active, closing offers **Cancel jobs and close** and **Keep open**.
File review and read-only viewer dialogs handle their own Escape first.
A modal SFTP interaction finishes or cancels before the workspace can change hosts.

Switching terminal tabs hides and restores the corresponding overlay with its session view.
Detaching and reattaching a terminal carries its overlay, and separate-window mode retains the existing SFTP window placement behavior.
A session-owned separate window uses a stable main-frame owner so that disposing a detached terminal window leaves the SFTP workspace intact.
Entering terminal full screen while an overlay is open moves the SFTP workspace to a separate window without taking focus from the full-screen terminal.
Session retirement and app shutdown close their owned workspaces through the existing cancellation and cleanup path.
A workspace with a disconnected opening session marks that endpoint unavailable and requires a fresh open to use a new connection attempt.

### Presentation approaches

Reparenting one workspace is the proposed approach because both presentations have identical controls and share the queue and request lifetimes.
Maintaining two mounted views of one model would require synchronizing table selection, focus, active dialogs, and control state across the views.
A terminal application such as Midnight Commander provides the interaction reference for the overlay, while a Swing layer provides the requested Audatty controls and cross-endpoint workflows.

## Directory navigation

Each pane offers Back, Forward, and named bookmarks.
History updates after a successful listing and stays scoped to the pane's current endpoint.
Refreshing the same directory leaves history in place, and failed or superseded listings do not become history entries.
Remember the last successful directory for each saved-profile endpoint and for Local across launches.
Remote preferences match the stable saved profile ID, host, port, and authenticated account.
On open, prefer an explicitly reviewed terminal directory, then the saved last directory, then the existing starting directory.
A remembered path that cannot be listed falls back once and gives the user a reason.

Allow a bookmark for one directory or for the two currently loaded directories.
Opening a pair requires both matching endpoints to be already selected and available.
Linked browsing is an explicit toggle that captures the two loaded directories as roots.
Navigation below a root follows the same relative path in the other pane.
If that path is missing or navigation leaves a linked root, keep the initiating pane's successful navigation, restore the opposite pane's last successful listing, and pause linking with a recovery message.
Changing either endpoint turns linking off.
Bookmarks and last locations contain only directory metadata and cannot initiate connections.

## Remote file commands

Both remote panes offer **New folder**, **Rename**, **Move…**, and **Delete…** on the active endpoint.
Rename keeps the current parent and move selects another directory on the same endpoint.
Move keeps the existing filename.
Show the authenticated account, host, and full affected paths before issuing a command.
Require a valid leaf name for creation and rename.
Recheck destination absence and issue a no-replace request for move or rename.
Refuse the operation if the destination exists or the negotiated protocol offers only a replace operation.
Delete supports selected files, symlink entries, and directories, with an explicit recursive review for populated directories showing the files and directories affected.
Recursive delete walks real directories, treats symlinks as entries, and only deletes reviewed members.
An unexpected child prevents its parent from being removed.
Recheck the attempt and reviewed state before changes, stop on a stale target, and show completed, failed, and unattempted items after partial completion.
If a connection drops after sending a change, report the outcome as unknown when it cannot be verified and ask the user to refresh before retrying.
Remote path operations rely on the server's SFTP semantics and rechecks of canonical parents and observed metadata.
For example, OpenSSH's ordinary rename can check and then rename in separate filesystem steps, so a change during that server-side interval can still affect the outcome.
The UI describes this behavior as a reviewed move or rename.

## Read-only remote viewing

F3 and **View** open one selected remote regular file in a read-only text viewer with its host and full path in the heading.
Read UTF-8 text up to 256 KiB into memory, following the existing conflict viewer's text limits and no-follow checks.
Support selection and copy from the viewer.
For binary, unsupported encoding, or larger files, display why viewing is unavailable and point to the existing download action.
Keep file content out of logs, preferences, and temporary files.
Closing the view or changing its bound endpoint cancels or discards pending reads.
If the session loses foreground before the read finishes, retain the result in that workspace and show it on return.

## Completion notification

A requested transfer job or confirmed file command that runs for at least 10 seconds gets one completion notification for success, partial completion, or failure.
The interval measures execution time, excluding queue wait and review time.
Ordinary browsing, read-only preview, and operator- or shutdown-initiated cancellation use their existing inline feedback.
Show a completion marker and a redacted status summary for the owning workspace, including for profile-only windows.
When Audatty is in the background, reuse its Windows taskbar pulse where available and allowed by the existing flash preference.
The completion marker and result remain available in Audatty on every platform and survive a presentation change until visited.
The completion event never activates a window or generates a shell attention event.

## Global constraints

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

## Existing implementation references

- [Two-pane SFTP design](2026-11-17-sftp-dialog-design.md)
- [ADR 0012 and the independent SFTP transport](../../../doc/adr/0012-phase-5-network-power-features.md#phase-5d-sftp-transfer)
- [ADR 0026 and session workspace ownership](../../../doc/adr/0026-session-workspace-and-windowing.md)
- [ADR 0028 and SFTP workflow boundaries](../../../doc/adr/0028-gradle-boundaries-and-internal-dependency-refactoring.md)
- [B15 on the application roadmap](../../../doc/roadmap.md#b15-integrated-remote-file-and-editing-workflow)
- [Java 25 layered panes](https://docs.oracle.com/en/java/javase/25/docs/api/java.desktop/javax/swing/JLayeredPane.html)
- [OpenSSH SFTP server rename implementation](https://github.com/openssh/openssh-portable/blob/master/sftp-server.c)
