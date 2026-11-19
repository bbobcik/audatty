# Terminal-mediated Desktop Sudo Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task by task.

**Goal:** Make an installed server snippet prompt for sudo credentials in the originating Audatty session using an invisible terminal protocol.

**Architecture:** An askpass helper challenges the client over OSC and, after a matching reply, announces its readiness and reported context.
An attempt-owned coordinator and Swing dialog select or accept a sensitive value, which is sent through the existing sensitive-input boundary and acknowledged by the helper.
The wrapper falls back to ordinary sudo only when the desktop capability check fails before the dialog starts.

**Tech stack:** Java 25, Swing, Gradle, existing terminal core and session writer, POSIX shell, Python 3 for the remote helper, JUnit Jupiter, and AssertJ.

**Spec:** [Terminal-mediated desktop sudo](../specs/2026-11-19-terminal-sudo-askpass-design.md).

## Global Constraints

- Use the existing checkout and branch; do not create a worktree.
- Respect the module boundaries, diagnostic rules, and desktop-test policy in `AGENTS.md`.
- Refactor existing responsibilities into narrow seams before changing their behavior where necessary.
- Do not store or log passwords, raw frames, command-line metadata, or arbitrary remote text.
- Use a 300 ms initial challenge timeout; the end signal is best effort and already-dispatched SSH data cannot be recalled.
- Preserve `-S` and `-n`; support ordinary sudo and explicit `-A`.
- Keep the old desktop companion available until its transition is explicitly handled; do not silently remove an existing workflow.
- Reviewers identified an unresolved case in which a challenge starts but neither dialog nor finish message arrives; do not claim that case is resolved without a verified implementation.
- Before tests, run `audenv recommend test --project .`, select focused Gradle tasks, retain output in the private log directory, and use an isolated display for GUI checks.
- Treat Python 3 or required remote tools being absent as a pre-request fallback to normal sudo, and document the prerequisite.

## Review Focus

- An unsupported terminal does not answer within 300 ms: use normal sudo without opening a desktop dialog (Task 4).
- A helper exits or sends `snippet finished` while the dialog is open: retire the request and cancel unsent data, restore input, and close the dialog politely (Tasks 2 and 3).
- A response write was already dispatched when the request ends: report an uncertain outcome and never assert that the transport retracted it (Tasks 2 and 5).
- A remembered sequence was removed, moved out of scope, or locked: do not send it; allow unlock or a one-off value (Tasks 3 and 5).
- Remote metadata is malformed, forged, excessive, or contains terminal controls: reject or sanitize it without logging the raw data (Tasks 1, 2, and 5).

## File Map

- `terminal/core/.../TerminalOscHandler.java` and `TerminalSemanticEventListener.java`: bounded OSC parsing and a dedicated nonpersistent signal callback.
- `terminal/core/.../SudoAskpassSignal.java`: new typed, bounded signal and wire grammar.
- `terminal/swing/.../TerminalPanel.java`: forward the dedicated signal to a session observer.
- `app/.../session/SessionSudoRequest.java`: new per-connection attempt state and token lifecycle.
- `app/.../session/SessionInputWriter.java`, `SessionInputDispatch.java`, and `TerminalSessionCoordinator.java`: isolate input and send sensitive responses for the originating attempt.
- `app/.../DesktopSessionControls.java` and `app/.../gui/dialog/SudoApprovalDialog.java`: session-owned prompt and request presentation.
- `settings/.../ApplicationSettings.java` and a focused new lookup type: persist bounded `(reported user, reported host) → sequence ID` preferences without values.
- `app/.../gui/editor/snippets/sudo.sh`, `sudo.fish`, and `sudo-body.sh`: shell wrappers and one helper implementation; preserve the existing install pipeline.
- `doc/adr/0024-transient-credentials-and-settings-migration.md`, `doc/components/app/server-snippets.md`, and `doc/configuration/options.md`: explain the new flow and its limits.

## Task 1: Add a private OSC signal seam

**Files:** Create `terminal/core/src/main/java/cz/auderis/audatty/terminal/core/SudoAskpassSignal.java` and `terminal/core/src/test/java/cz/auderis/audatty/terminal/core/SudoAskpassProtocolTest.java`.
Modify the core OSC handler and listener and `terminal/swing/src/main/java/cz/auderis/audatty/terminal/swing/TerminalPanel.java`.

**Interfaces:** Produce `SudoAskpassSignal.parse(String payload, int payloadBytes)` and `TerminalSemanticEventListener.onSudoAskpassSignal(SudoAskpassSignal signal)`.
Use a versioned OSC number not already present in the codebase, typed challenge, ready, receipt, and finished variants, an ASCII token, bounded UTF-8 metadata, and no raw-value-bearing `toString`.
The parser must pass metadata only through this dedicated listener, not general persisted semantic events.

- [ ] Add parameterized parser tests modeled on `SnippetInstallProtocolTest`: assert valid split-stream and BEL/ST-terminated signals reach the listener once; invalid versions, oversized frames, control characters, malformed UTF-8, and invalid tokens do not.
- [ ] Run `:terminal:core:test --tests *SudoAskpassProtocolTest`; confirm the new test fails before the seam exists.
- [ ] Implement the bounded signal and listener; forward through `TerminalPanel` without logging payloads.
- [ ] Rerun the focused core test and existing `SnippetInstallProtocolTest`; both pass.

## Task 2: Own request state and input per attempt

**Files:** Create `app/src/main/java/cz/auderis/audatty/app/session/SessionSudoRequest.java` and `app/src/test/java/cz/auderis/audatty/app/session/SessionSudoRequestTest.java`.
Modify `SessionConnectionAttempt.java`, `SessionInputWriter.java`, `SessionInputDispatch.java`, `TerminalSessionCoordinator.java`, and `SessionInputWriterTest.java`.

**Interfaces:** `SessionSudoRequest` consumes `SudoAskpassSignal`, tracks a token bound to the current connection attempt, and exposes `onSignal(SudoAskpassSignal)`, `dialogEnded()`, and `close()`.
The coordinator exposes a callback for ready and finish, and a request-scoped sensitive response method using the existing sensitive-send path.
Refactor the existing writer restriction into a narrow input-ownership seam before adding sudo behavior; do not change its existing operator-only callers.

- [ ] Add parameterized state tests asserting that duplicate requests do not replace the pending token, old attempts cannot send, `snippet finished` cancels a queued reply, and completion or cancellation releases blocked input.
- [ ] Extend writer tests to assert keyboard, mouse, paste, MCP, and automation input are blocked during the request while sudo protocol replies remain permitted.
- [ ] Add a blocked-write test asserting an in-flight `OUTCOME_UNKNOWN` is reported as uncertain and is never described as retracted.
- [ ] Run `:app:test --tests *SessionSudoRequestTest --tests *SessionInputWriterTest` and confirm failures identify the missing request seam.
- [ ] Extract the writer seam, then implement token retirement, guarded queued sends, and input release on dialog end or finish, whichever happens first.
- [ ] Rerun the focused tests and `*TerminalSessionCoordinatorTest`; verify no secret enters raw capture, logs, or semantic activity.

## Task 3: Present one dialog and remember a selection

**Files:** Modify `app/src/main/java/cz/auderis/audatty/app/gui/dialog/SudoApprovalDialog.java`, `app/src/main/java/cz/auderis/audatty/app/DesktopSessionControls.java`, and `settings/src/main/java/cz/auderis/audatty/settings/ApplicationSettings.java`.
Create a focused bounded settings type and matching unit tests, plus a dialog/coordinator test in the existing test packages.

**Interfaces:** The dialog consumes the verified binding, sanitized reported context, effective sensitive sequence choices, and an optional remembered sequence ID.
It returns either a one-off `char[]`, a selected sequence ID, or cancellation; never save the value in settings.
Store the user and host as distinct bounded fields, use a bounded LRU mapping, and check the ID remains effective at send time.

- [ ] Write parameterized tests for different reported hosts and users, distinct delimiter-containing pairs, missing or out-of-scope IDs, mapping eviction, and settings round-trip without a secret.
- [ ] Write dialog behavior tests for Enter with selected sequence, typed input, cancellation, locked vault, and `snippet finished` disabling controls and closing after a brief message.
- [ ] Run the focused app and settings tests; confirm the intended new assertions fail before implementation.
- [ ] Extract the dialog's model and selection/persistence responsibilities before replacing the current multi-step desktop sudo prompt.
- [ ] Implement the combined dialog, explicit confirmation, vault access, current-session recheck, safe diagnostics, and preferred resizable dimensions without remembering dialog size.
- [ ] Run the focused tests headlessly; use an isolated display for any required Swing acceptance check.

## Task 4: Install the server helper and fallback

**Files:** Modify `app/src/main/resources/cz/auderis/audatty/app/gui/editor/snippets/sudo.sh`, `sudo.fish`, and `sudo-body.sh`.
Create a bundled Python helper asset next to these templates and update `catalog.index`, `ServerSnippets.java`, and focused snippet tests as needed.

**Interfaces:** The helper emits the Task 1 signal grammar, waits 300 ms for the matching token, and emits `challenge done`, receipt acknowledgment, and `snippet finished` as specified.
The wrapper distinguishes unavailable desktop capability from an active request's cancellation or failure; only the former retries as ordinary sudo.
Use a private temporary marker or equivalent bounded helper-to-wrapper status, not captured credential text.

- [ ] Create deterministic PTY fixture tests for matching, mismatching, and missing challenge responses, terminal echo restoration, timeout fallback, and helper cleanup.
- [ ] Add parameterized Bash, Zsh, and fish coverage for ordinary sudo, `-A`, `-S`, `-n`, arguments, and unavailable Python; assert existing shell configuration is not overwritten.
- [ ] Run the focused snippet tests and observe the new expectations fail against the old terminal-only helper.
- [ ] Implement the helper, wrapper, and asset rendering; keep password material out of command arguments, logs, and persistent files.
- [ ] Rerun focused snippet and installer tests, then run the PTY fixture with synthetic credentials; verify the helper acknowledges only a complete framed response.

## Task 5: Integrate and verify the complete flow

**Files:** Extend `app/src/acceptanceTest/java/cz/auderis/audatty/app/SudoApprovalAcceptanceTest.java` or create a focused terminal-sudo acceptance test.
Update the ADR and user documentation listed in the file map.

**Interfaces:** Exercise the actual Task 1 signal, Task 2 coordinator, Task 3 dialog, and Task 4 helper together on one bound connection.
Keep the existing separate-channel setup working unless a separately reviewed transition is specified.

- [ ] Add a focused fixture case covering challenge → `challenge done` → preselected sequence → Enter → complete-receipt acknowledgment, with both server-reported identity and verified endpoint visible.
- [ ] Add cases for 300 ms fallback, user cancellation, locked vault, finish while dialog is open, response-write uncertainty, a malformed signal, and the session changing before confirmation.
- [ ] Run focused terminal core, settings, and app unit tests using the AudEnv-recommended Java environment and retain full logs.
- [ ] Run the required desktop acceptance tests on an isolated display; never open or control the user's desktop.
- [ ] Run the real sudo/PTY fixture with a synthetic account and secret; do not send a real user credential or use production sudo as a test.
- [ ] Update documentation, including the unavailable-client fallback, source of reported metadata, dialog behavior, explicit `-A`, and uncertainty of already-dispatched bytes.
- [ ] Reconcile the open pre-dialog lost-finish case and the actual test results in the final report; do not claim that input blocking or token acknowledgment retracts an in-flight write.

## Completion

Apply the repository's ticket-prefixed commit convention only when commits are requested or otherwise authorized.
Report focused test results, logs, any skipped isolated-display or real-sudo checks, and the remaining transport limitations.
