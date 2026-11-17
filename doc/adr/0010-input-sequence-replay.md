# ADR 0010: Input Sequence Replay

## Status

Accepted

## Date

2026-05-28

## Context

The wishlist includes automation through stored input sequences and later expect-like behavior.
Stored input sequences are useful for repeated operational commands.
They can also be dangerous because they may contain secrets or destructive operations.

The first automation slice should be explicit and user-triggered.
It must not run in the background.
It must not inspect terminal output.
It must not introduce expect-like control flow.

## Decision

Add application-level input sequences that can be manually replayed into the selected active session.
Each sequence has an identifier, a display name, and text content.
Sequences are stored in Audatty settings JSON.
The UI must make the storage behavior clear enough that users do not treat sequences as secret storage.

Replay uses the same terminal paste emission path as the command editor.
This preserves bracketed paste behavior and the configured paste safety policy.

Expect-like automation is deferred to a later ADR.
Any future expect-like feature must define output matching, timeouts, cancellation, logging, and redaction.

## Feature List

- Add persisted application-level input sequences.
- Add a `Terminal > Input Sequences` action.
- Enable the action only when an active session is selected.
- Provide a small management dialog for creating, editing, deleting, and replaying sequences.
- Replay the selected sequence into the selected active session.
- Use the terminal paste path for replay.
- Document that sequences are persisted and should not contain secrets.
- Update configuration option documentation.

## Out Of Scope

- Group-scoped or saved-server-scoped sequences.
- Background automation.
- Expect-like output matching.
- Conditional logic.
- Loops.
- Scheduler integration.
- Redaction of sequence text after it is stored.
- Import or export of sequence libraries.

## Subphases

### Phase 7A: Manual Stored Sequence Replay

**Completed.** The saved catalog and manual replay dialog are covered by `InputSequenceDraftAcceptanceTest`.

Add persisted application-level input sequences and manual replay UI.
This phase should land as one commit.

### Phase 7B: Scoped Sequence Libraries

**Scoped replay completed.** `ScopedInputSequences` and the [configuration guide](../configuration/options.md#input-sequences) describe application, group, tag, and connection scopes.
The proposed follow-up ADR remains pending.

Consider group-scoped and saved-server-scoped sequences after the base UI proves useful.
This needs a follow-up ADR because inherited command libraries can surprise users.

### Phase 7C: Expect-Like Automation

Consider expect-like behavior only after a separate ADR defines output matching, cancellation, redaction, and safety
policy.

## Implementation Notes

Input sequences belong in `:settings` because they are persisted application configuration.
Replay UI belongs in `:app`.
Replay must call `TerminalPanel.emitPasteText`.
Replay must not bypass SSH transport or terminal input listeners.

The first implementation stores text exactly as entered.
It must not log sequence contents.

## Validation Plan

Automated tests should cover:

- Default settings contain no input sequences.
- Input sequences round-trip through JSON.
- Null sequence lists become empty.
- Blank sequence names are rejected.
- Null sequence text becomes empty text.

Manual validation should cover:

- Create a sequence.
- Edit a sequence.
- Delete a sequence.
- Replay a sequence into an active session.
- Confirm replay respects multiline paste policy.
- Confirm settings JSON contains the sequence and no password fields are introduced.

## Consequences

This adds useful manual automation without committing to a full automation engine.
Persisted sequence content is intentionally visible in settings JSON.
Users must treat input sequences as non-secret operational snippets until a later credential or redaction design exists.
