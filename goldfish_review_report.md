# Goldfish Annotated Review Report

**Status:** Review loop completed after five rounds; the user accepted the design at the cap with the pre-dialog lost-finish case still open.
**Target:** `docs/superpowers/specs/2026-11-19-terminal-sudo-askpass-design.md` (full file, lines 1–59).
**Round:** 1.
**Reviewer status:** `design_critic` completed; `structural` completed.
**Round result:** Not clean; two reviewers reported blockers.

## Prioritized Findings & AI Suggestions

### [Issue 1] [design_critic-1-1] — Severity: Blocker

- **Affected scope:** Lines 24, 30–35, 50–51, Approach and Constraints.
- **Discrepancy:** The terminal response transport lacks a demonstrated safeguard for delayed or partial delivery after the helper exits.
- **Rationale:** The guard in `SessionInputWriter` is checked before `session.write`, which may block and report an unknown outcome.
  Bytes already in flight may reach a shell or another foreground reader.
  A request ID or pre-write check cannot establish the final recipient.
- **AI suggestion:** PROPOSE FIX.
- **Justification:** The draft identifies the race but lacks a precise acceptance condition.
  The user's selection of terminal transport remains the preferred design, subject to a successful feasibility check.
- **Proposed edit:** Replace the late-delivery bullets with: “Terminal transport is provisional until a controlled fixture demonstrates that delayed, partial, interrupted, or uncertain response delivery cannot expose plaintext or cause unintended shell execution after the helper releases the terminal.
  Include helper termination, timeout, disconnect, signals, queue delays, and input restoration.
  If those conditions cannot be met, stop and return to the operator with the evidence and alternative transport trade-offs; do not silently change the selected approach.”
  Add the same acceptance criteria to Validation.

### [Issue 2] [structural-1-1] — Severity: Blocker

- **Affected scope:** Lines 22–26, Approach.
- **Discrepancy:** The alternatives section names a separate channel and hybrid but gives no reasons or concrete trade-offs.
- **Rationale:** The feature specification standard requires specific reasons for evaluating alternatives.
- **AI suggestion:** PROPOSE FIX.
- **Justification:** Documenting the actual choice and its limits helps a future reader evaluate the design without changing the selected approach.
- **Proposed edit:** Add: “A terminal request and response matches the desired installed-snippet workflow and avoids requiring another SSH session channel, but must solve late terminal delivery and terminal state recovery.
  The existing companion uses a second channel and a private helper, reducing exposure to terminal-input races, but requires channel availability and a separate activation workflow.
  A hybrid could use an invisible terminal request and a companion response, keeping the password out of terminal input, but still needs the second channel and coordination.
  The terminal approach is the selected preference, conditional on passing its delivery-safety gate.”

### [Issue 3] [design_critic-1-2] — Severity: Major

- **Affected scope:** Lines 24–25, Approach.
- **Discrepancy:** The alternatives are named without technical rejection reasons, including channel availability, exposure and failure modes, and complexity.
- **Rationale:** Readers cannot evaluate the trade-offs or the consequences of failing the selected approach's safety gate.
- **AI suggestion:** PROPOSE FIX.
- **Justification:** This independently corroborates Issue 2 and retains the critic's reported severity.
- **Proposed edit:** Apply the alternatives text proposed in Issue 2 once; do not duplicate it.

### [Issue 4] [design_critic-1-3] — Severity: Major

- **Affected scope:** Lines 10–11, 31–32, 50, Agreed behavior and Constraints.
- **Discrepancy:** The document does not bound simultaneous or repeated remote requests or specify dialog and replay behavior.
- **Rationale:** Untrusted terminal output can generate requests and flood dialogs or interfere with a legitimate pending request.
- **AI suggestion:** PROPOSE FIX.
- **Justification:** Request ownership and a bounded user interface are necessary when terminal output can originate from arbitrary remote processes.
- **Proposed edit:** Add: “Allow at most one pending sudo request per connection attempt.
  Ignore duplicate identifiers and reject new requests while one is pending without replacing the original.
  Bound request and notification rates, clear pending state on cancellation, expiry or disconnect, and give the operator an actionable recovery path.
  Test concurrent requests, replay, and a request flood.”

### [Issue 5] [design_critic-1-4] — Severity: Major

- **Affected scope:** Lines 13–15, 36–37, 44–45, Agreed behavior and Constraints.
- **Discrepancy:** Remote-reported identity controls remembered selection without defined key bounds, collision handling, retention, or a visible indication of the suggestion's origin.
- **Rationale:** A remote process can fabricate or vary user and host values to influence a default and grow stored state.
- **AI suggestion:** PROPOSE FIX.
- **Justification:** The agreed `user@current-host` lookup should be usable without treating the reported identity as verified or permitting unbounded storage.
- **Proposed edit:** Add: “Store user and host as separate bounded fields so delimiter characters cannot collide, and define normalization and validation explicitly.
  Bound remembered entries and evict least-recently-used entries when the bound is reached.
  Label the suggested sequence as based on the reported user and host, alongside the verified SSH destination.
  Revalidate the sequence against the current session before sending, and test fabricated, colliding, malformed, and numerous identities.”

### [Issue 6] [design_critic-1-5] — Severity: Major

- **Affected scope:** Lines 30–32, 42, 50–52, Constraints and Validation.
- **Discrepancy:** Input suppression does not address input queued or in flight before a request becomes pending.
- **Rationale:** `SessionInputWriter.restrictToOperator` requires the queue to have no reserved work, and terminal typeahead can also precede the helper's read.
  Either can be mistaken for a protocol response.
- **AI suggestion:** PROPOSE FIX.
- **Justification:** A safe protocol must establish a boundary for pre-existing input rather than only suppress later input.
- **Proposed edit:** Add: “Define a readiness handshake and input-ownership boundary that prevents pre-existing queued input or terminal typeahead from being accepted as a response.
  If the client cannot acquire the necessary input restriction, fail the desktop request without sending a secret.
  Test queued and in-flight writes, typeahead, and inability to acquire the restriction.”

### [Issue 7] [structural-1-2] — Severity: Major

- **Affected scope:** Lines 22–26 and 28–45, Approach and Constraints.
- **Discrepancy:** The draft lacks a component and data-flow layout connecting the helper, parser, session request owner, dialog and sensitive writer.
- **Rationale:** A reader cannot determine where request lifetime and security guards belong across module boundaries.
- **AI suggestion:** PROPOSE FIX.
- **Justification:** A concise flow makes the existing module boundaries reviewable without prescribing implementation details that have not yet passed the safety gate.
- **Proposed edit:** Add: “The server snippet starts the askpass helper, which emits a bounded request through the SSH terminal.
  The terminal parser validates and forwards the request to an application-owned per-connection coordinator.
  The coordinator binds one pending request to the connection attempt and opens the Swing dialog with effective session sequences.
  After explicit approval and vault access where required, the coordinator passes a protected response through the sensitive-input boundary.
  The helper validates the response and returns the value to sudo.
  Cancellation, expiry, disconnect and uncertain delivery retire the request and never trigger an automatic retry.”

## Resolution notes

The user directed a simpler response to Issues 1 and 2: block keyboard and mouse input to the session during the credentials dialog, and do not expand the transport alternatives at this point.
The design now records and tests that input-blocking behavior.
The proposed edits for Issues 1 and 2 were not applied.
Blocking keyboard and mouse input does not establish where a response already in flight will arrive after the helper exits; that technical limitation remains recorded in Issue 1.
Issue 3 overlaps the alternatives discussion in Issue 2 and is recorded without an additional alternatives edit, consistent with the user's direction on Issue 2.
The proposed edits for Issues 5 and 7 were accepted and applied, with “protected response” described as a response through the existing sensitive-input boundary.
For Issue 6, the user requested no additional handshake or queue-management design; the existing dialog-lifetime keyboard and mouse input block remains the chosen behavior.
For Issue 4, the user accepted the simpler rule to ignore additional requests for the connection while the dialog is open; the design now records this rule.
The original, more extensive proposed edit for Issue 4 was not applied.

## Round 2

**Target:** Full file, lines 1–71 at the start of the round.
**Reviewer status:** `design_critic` completed; `structural` completed.
**Round result:** Not clean: one new Major finding is not settled.

### [Issue 8] [design_critic-2-3] — Severity: Major

- **Affected scope:** Lines 20–21, 39–40, 64, and 69, Agreed behavior, Constraints, Validation, and Builder decisions.
- **Discrepancy:** The design requires ordinary sudo fallback for unsupported clients or unavailable desktop sessions but does not explain how the snippet detects desktop availability or handles a late availability response.
- **Rationale:** An invisible terminal request alone does not receive a response from an unsupported terminal.
  Without an availability check, the snippet cannot reliably distinguish an unsupported client from a request that has already started.
- **AI suggestion:** PROPOSE FIX.
- **Justification:** This is needed to make the already agreed fallback behavior work; it does not change the chosen terminal transport.
- **Proposed edit:** Add: “Before starting desktop askpass, the snippet performs a short, non-sensitive availability check with the terminal client.
  If the client does not confirm support in time, the snippet uses normal terminal sudo.
  Once the desktop request has started, cancellation, timeout, or failure does not trigger automatic terminal fallback.
  A late availability response must not be treated as shell input.
  Test Audatty, unsupported clients, and delayed or missing responses.”

### Findings already settled in round 1

- **[design_critic-2-1] Blocker:** Late delivery to the terminal repeats Issue 1 at the same scope.
  Recorded without the proposed transport redesign, following the user's direction; input blocking does not establish where an in-flight response arrives.
- **[design_critic-2-2] Major:** Exclusive input ownership and queued input repeat Issue 6 at the same scope.
  Recorded without the additional handshake and queue-management design, following the user's direction.
- **[design_critic-2-4] Major:** Alternatives rationale repeats Issues 2 and 3 at the same scope.
  Recorded without expanding the alternatives discussion, following the user's direction.
- **[structural-2-1] Major:** Alternatives rationale repeats Issues 2 and 3 at the same scope.
  Recorded without expanding the alternatives discussion, following the user's direction.

## Round 2 resolution notes

The user chose a brief invisible OSC challenge-response check using a short arbitrary token and an initial 300 ms timeout.
The token also correlates the credential response with a final helper acknowledgment after the complete framed response has been received.
The design now records this behavior and the corresponding checks.
The acknowledgment confirms receipt by the helper, not successful sudo authentication.
The original proposed edit for Issue 8 was replaced by the user's more specific direction.
The user further specified a trap-driven end signal for timeout and other exits so Audatty stops sending data for the challenge token.
The design records that the signal is best effort if the process is forcibly terminated or the connection is lost.

## Round 3

**Target:** Full file, lines 1–80 at the start of the round.
**Reviewer status:** `design_critic` completed; `structural` completed.
**Round result:** Not clean: one new Major finding is not settled.
**Churn:** The new finding concerns the challenge added in round 2; removing that challenge would remove this specific issue, though it would also discard the user's chosen availability check.

### [Issue 9] [design_critic-3-4] — Severity: Major

- **Affected scope:** Lines 29–31, 46, and 72, Approach, Constraints, and Validation.
- **Discrepancy:** The challenge-response check has no specified terminal read mode or terminal-state restoration; the existing text specifies echo handling only for the later askpass helper.
- **Rationale:** A terminal can buffer or echo the response, and ordinary input may be present during the brief check.
  Those conditions can prevent detection or leave unwanted terminal output or input.
- **AI suggestion:** PROPOSE FIX.
- **Justification:** The chosen OSC check needs a small amount of terminal handling to work reliably.
- **Proposed edit:** Add: “For the brief availability check, save the controlling terminal state, disable echo while reading the bounded token response, and restore the previous state on timeout, completion, or other catchable exit.
  Only a matching response confirms desktop support.
  Verify the check with a real pseudo-terminal, including timeout and restoration.”

### Findings already settled in round 1

- **[design_critic-3-1] Blocker:** In-flight terminal responses can outlive the helper; this repeats Issue 1 at the same scope.
  The user chose dialog-lifetime input blocking and later added a best-effort end signal and receipt acknowledgment; the reviewer notes these do not retract an already in-flight response.
- **[design_critic-3-2] Major:** Exclusive input ownership and other writers repeat Issue 6 at the same scope.
  Recorded without additional queue-management design, following the user's direction.
- **[design_critic-3-3] Major:** Alternatives rationale repeats Issues 2 and 3 at the same scope.
  Recorded without expanding the alternatives discussion, following the user's direction.
- **[structural-3-1] Blocker:** Alternatives rationale repeats Issue 2 at the same scope.
  Recorded without expanding the alternatives discussion, following the user's direction.

## Round 3 resolution notes

The user accepted the challenge-phase terminal-state handling in Issue 9.
The user also specified that after a matching response the snippet sends `challenge done` with user, host, and other available context, allowing the client to open the credentials dialog.
On timeout the snippet sends `snippet finished`; the existing cleanup trap sends that message on other protocol exits as well.
The design and validation now record these choices.

## Round 4

**Target:** Full file, lines 1–84 at the start of the round.
**Reviewer status:** `design_critic` completed; `structural` completed.
**Round result:** Not clean: one new Blocker and one reopened Major finding are not settled.
**Churn:** The new readiness finding concerns the `challenge done` flow introduced during round 3; removing that flow would remove this specific gap, though it would also discard the user's chosen behavior.

### [Issue 10] [design_critic-4-1] — Severity: Blocker

- **Affected scope:** Lines 29–34, 39–42, and 48, Approach and Constraints.
- **Discrepancy:** The design permits opening the dialog after `challenge done` before it establishes that the askpass helper is ready to read and has disabled terminal echo.
- **Rationale:** If the operator confirms quickly, the credential can be sent in the gap between restoring the challenge's terminal state and starting the helper.
- **AI suggestion:** PROPOSE FIX.
- **Justification:** The existing challenge can also establish readiness without adding a separate user-facing step.
- **Proposed edit:** Replace the start of the flow with: “When sudo actually invokes the askpass helper, the helper saves the terminal state and disables echo before sending the OSC challenge.
  After the matching response, the helper sends `challenge done` with the request context while it remains ready to read the credential.
  Audatty opens the credentials dialog only after receiving that message.
  The helper keeps echo disabled until it has received the response or the request ends, then restores the terminal state.”
  Add a test that delays helper startup and confirms that an immediate dialog approval cannot send before the helper is ready.

### [Issue 11] [design_critic-4-2] — Severity: Major

- **Affected scope:** Lines 29–37, 44, and 74–77, Approach and Validation.
- **Discrepancy:** A challenge reply already in flight can reach the terminal after the 300 ms timeout, terminal restoration, and fallback to normal sudo.
- **Rationale:** The `snippet finished` message prevents later sends after Audatty receives it, but cannot recall a reply already on its way.
  The late token could be read by fallback sudo or the shell.
- **AI suggestion:** PROPOSE FIX.
- **Justification:** Round 2's Issue 8 included late availability replies; the challenge and cleanup signal were added, but the reviewer found that this case remains unresolved.
  This reopens that part of Issue 8 rather than changing its prior severity.
- **Proposed edit:** Add: “Test a challenge response delayed past timeout and terminal fallback, and handle a late response so it is not interpreted as fallback sudo or shell input.
  Keep the 300 ms check and `snippet finished` signal; determine the smallest workable handling in the helper.”

### Findings already settled in round 1

- **[design_critic-4-3] Major:** Exclusive input ownership repeats Issue 6 at the same scope and remains recorded without extra queue-management design, following the user's direction.
- **[design_critic-4-4] Major:** Alternatives rationale repeats Issues 2 and 3 at the same scope and remains recorded without expanding the discussion, following the user's direction.
- **[structural-4-1] Major:** Alternatives rationale repeats Issue 2 at the same scope and remains recorded without expanding the discussion, following the user's direction.

## Round 4 resolution notes

For Issue 11, the user specified that challenge start blocks keyboard and mouse input, leaving the client's sudo handler as the only source of terminal input.
The user also specified that `snippet finished` immediately stops pending sends.
The design records cancellation of queued sudo-handler data and the limit that data already handed to SSH cannot be recalled.
For Issue 10, the user agreed that the askpass helper initiates the challenge and emits `challenge done` only after it is ready to read with echo disabled.
The design now records this sequence and a delayed-helper-start validation case.

## Round 5

**Target:** Full file, lines 1–88 at the start of the round.
**Reviewer status:** `design_critic` completed; `structural` completed.
**Round result:** Not clean: one new Major finding is not settled.
**Cap:** Five rounds completed.

### [Issue 12] [design_critic-5-1] — Severity: Major

- **Affected scope:** Lines 17, 30, 36–39, 46, and 73, Agreed behavior, Approach, and Validation.
- **Discrepancy:** The design blocks input until `snippet finished` but does not specify recovery when that best-effort message never arrives.
- **Rationale:** A terminated helper or an incomplete request could leave the session unable to accept input indefinitely.
- **AI suggestion:** PROPOSE FIX.
- **Justification:** The local client needs a bounded recovery path for the input block independently of the remote cleanup trap.
- **Proposed edit:** Add: “Audatty releases the session input block if the challenge or request expires locally, even if `snippet finished` was not received.
  On expiry, it retires the token, cancels queued sudo-handler data, closes any related dialog, and reports the failure with a recovery action.
  Test an interrupted helper and a challenge that never finishes.”

### Findings already settled in round 1

- **[design_critic-5-2] Major:** A credential response already in flight may reach the terminal after helper exit; this repeats Issue 1 at the same scope.
  The selected design records that data already handed to SSH cannot be recalled.
- **[design_critic-5-3] Major:** Alternatives rationale repeats Issues 2 and 3 at the same scope and remains recorded without expanding the discussion, following the user's direction.
- **[design_critic-5-4] Major:** Input already queued or in flight at challenge start repeats Issue 6 at the same scope and remains recorded without additional queue-management design, following the user's direction.
- **[structural-5-1] Blocker:** Alternatives rationale repeats Issue 2 at the same scope and remains recorded without expanding the discussion, following the user's direction.

## Round 5 resolution notes

For Issue 12, the user specified that input blocking ends when the dialog ends for any reason or `snippet finished` arrives, whichever happens first.
If `snippet finished` arrives while the dialog is open, the client releases input, disables the dialog controls, displays a brief message, and closes the dialog.
The design and its validation now record these rules.
The reviewer’s pre-dialog case remains open: if a challenge starts, no dialog opens, and no finish message arrives, neither specified release condition occurs.
The user accepted the design at the five-round cap.
