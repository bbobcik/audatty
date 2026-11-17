# ADR 0007: Embedded Command Editor

## Status

Accepted

## Date

2026-05-28

## Context

The wishlist includes an embedded editor for preparing complex commands before sending them to a remote terminal.
This fits the current multi-session workflow because users can select an active session in the connection manager and
then compose input locally.
It is lower risk than password entry, presentation mode, or automation because it can reuse the existing terminal input
path and does not need new SSH behavior.

The editor must not become a hidden credential store.
Command text can contain passwords, tokens, hostnames, incident details, or destructive operations.
The first implementation should therefore avoid persistent command history and avoid logging editor contents.

## Decision

Add a local command editor that sends prepared text to the selected active terminal session.
The editor is modeless so it can stay open while the user inspects terminal output.
The editor sends text through the existing terminal paste emission path.
This preserves bracketed-paste behavior and the configured paste safety policy.

The first implementation has no persistent command history.
The editor may keep its current draft while the window remains open.
Persistent snippet libraries or command recall require a later ADR because they need explicit retention, redaction, and
deletion rules.

## Feature List

- Add a `Terminal > Command Editor` action.
- Enable the action only when an active session is selected.
- Open a modeless editor window attached to the main application frame.
- Provide a multiline plain-text editor.
- Provide a command to send the text exactly as written.
- Provide a command to send the text followed by Enter.
- Provide a clear command.
- Preserve editor text when the editor window is hidden and shown again during the same application run.
- Send text only to the currently selected active session.
- Route sending through the terminal paste path rather than directly to SSH.
- Do not log editor contents.
- Do not persist editor contents.
- Document the editor behavior in README.

## Out Of Scope

- Persistent command history.
- Shared snippet libraries.
- Syntax highlighting.
- Remote shell parsing.
- Automation or expect-like behavior.
- Secret-aware command segmentation.
- Sending to multiple sessions at once.

## Subphases

### Phase 4A: Local Editor UI

**Completed.** The modeless editor and session action shipped in `068c3da`.

Add the modeless editor, selected-session action, and documentation.
Add focused tests for editor text preparation where practical.
This phase should land as one commit.

### Phase 4B: Command Recall Design

**Session command history implemented.** A separate ADR for persisted or reusable command recall remains pending.

Prepare a later ADR for any persisted or reusable command recall.
That ADR must define storage location, retention, deletion, redaction, and whether snippets are application-wide or
scoped to groups or servers.

## Implementation Notes

The editor should be owned by the Swing application module.
It should depend on a small sender callback instead of SSH classes.
The sender callback should call `TerminalPanel.emitPasteText`.
The terminal panel already logs only character and line counts for paste emission.

When the user chooses Send With Enter, the editor appends `\n` only for the emitted value.
It must not mutate the visible draft unless the user edits or clears it.

## Validation Plan

Automated tests should cover:

- Send-exact preserves text unchanged.
- Send-with-Enter appends a single line feed when needed.
- Send-with-Enter does not append a second line feed when the text already ends with one.
- Blank text is not sent.

Manual validation should cover:

- Open the editor with an active session selected.
- Confirm the editor action is disabled when a group or saved server is selected.
- Send a single command to an active session.
- Send a multiline command while bracketed paste is enabled.
- Confirm the configured paste safety policy still applies.

## Consequences

The feature gives users a safer local staging area for complex commands without introducing command storage risk.
Using the paste path means the editor inherits existing paste confirmations, bracketed paste support, and input listener
routing.
Persistent recall remains useful but intentionally deferred because it has a different security profile.
