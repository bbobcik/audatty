# MCP workflow hardening and qualification

- **Implementation plan** · EGM findings resolved against local `main` at `8a9e13d`.
- **Predecessor** · [MCP drift report](../../2026-11-17_DRIFT_REPORT.md)
- **Roadmap** · [M2, A08, B14–B18, B21 and B22](../../../doc/roadmap.md) · [P05a, P05b, P23–P26, P29 and P30](../../../doc/roadmap-implementation-plan.md)

## Problem and outcome

AudaTTY's reviewed command workflow and direct MCP input take separate paths to the SSH writer.
Reconnect in the same tab can prevent new reviewed command excerpts.
Comparison can discard a valid inactive service observation, and losing a job's parent control grant can hide final status.
Provide one enforceable input policy, bounded owner-scoped receipts, and provenance for reviewed evidence.
Qualify one fixed development recipe and expose one read-only desktop activity feed.

## Design decisions

- Store the opt-in preset as `REVIEWED_CONTROL_AND_PROBES` and display **Reviewed commands and probes**.
  Existing settings keep their saved values and grant eligibility.
  Existing `terminal.command.run` clients need a supported idle shell marker and a single line without a trailing newline.
  Clients using unmarked interactive shells may continue allowed text, keys and paste on existing direct-input profiles.
- Offer an explicit content clear on an eligible reconnected tab to start a new evidence epoch.
  Declining retains the desktop scrollback and leaves capture closed for that attempt.
  Automatically increasing the epoch would leave prior cells in reach.
  A local archive would need a separate retention, storage and UI contract, so this package uses the existing buffer and an explicit clear.
- Expose SFTP activity first.
  The transfer dialogue already records finite lifecycle events and has a verified session target.
  The remaining qualification is endpoint attribution and safe transfer cleanup.
  Named forwarding also needs verified listener ownership and startup-failure semantics, which have a separate lifecycle.
- Qualify the fixed `fixture-test` recipe against the v2 supervisor on a disposable Development profile.
  It exercises isolation and stop behavior with deterministic inputs.
  An installed runner requires its own reviewed deployment and host evidence.
  Keep it unavailable on the reviewed-only preset.
- Keep general file mutation, tunnel creation, fleet execution, credential release, subscriptions and arbitrary independent-shell commands under their existing gates.
  P25 procedures remain a separate work package.

## Authority and data flow

The registered MCP operation passes the transport-authenticated principal to the app facade.
The facade resolves the current profile and verified target and creates an input permit for the attempt and applicable grant.
The existing ordered writer admits the exact inspected bytes and reports what happened during I/O.
The receipt store records command disposition, and the capture service associates a reviewed excerpt through a separate attempt-and-epoch reference.
The probe producer creates a single validated observation for its authorized viewers, and the independent job service retains a bounded metadata receipt beside its separate excerpt review.
The existing desktop SFTP queue produces activity for each admitted endpoint and the read adapter exposes a bounded projection for a currently visible attempt.
Expired or inaccessible operation IDs return a generic unavailable result.
A truncated job receipt reports byte counts and flags, and an evicted evidence range has no excerpt.

## Workstation and invariants

- Start from current local `main` in an isolated checkout.
  Verify effective profile UI ownership, MCP authorization reset and token revoke wiring, and SFTP activity ownership before editing.
  Record the source revision, existing worktree changes and live AudEnv project context.
- Refactor and characterize each shared policy, completion or result producer first.
  Change behavior after the characterization passes.
  Keep Swing, app policy, terminal storage, SSH transport and MCP dispatch at their existing boundaries.
- Recheck authority after local review and at the I/O boundary.
  Use verified route and fingerprint and the current attempt for execution.
  Shell markers and remote text supply observations.
  Authorization comes from the local profile, transport principal and grant.
- Keep raw terminal and probe output out of settings, logs and unrestricted MCP results.
  Use allowlisted reason codes and matching recovery text in the caller result, desktop diagnostics and log.
  Unknown and foreign operation IDs have identical outward results.
- Make one logical commit per task with the active ticket prefix.
  Follow repository JUnit Jupiter and AssertJ conventions.
  Roll back consumers before their producer contracts and retain the last qualified policy when a gate fails.

## Critical user journeys

| Given | When | Then |
| --- | --- | --- |
| A client controls a reviewed-only profile | It calls a direct input tool | The call returns `REVIEW_REQUIRED` and the writer receives zero bytes. |
| Two authenticated principals share a display label | One reads or cancels the other's operation | The response equals a lookup of an unknown ID. |
| The operator reviewed exact bytes on an idle prompt | Input generation or local authority changes before writer admission | The writer receives zero bytes and an authorized receipt reports `NOT_SENT`. |
| A reconnect retained prior scrollback | The operator confirms a fresh capture and shares a new excerpt | The approved excerpt excludes old content and the command completion timestamp survives export. |
| The same probe observes an active and an inactive service | The client compares the two observations | Each side retains its source, timestamp, state and original execution status. |
| The disposable runner reported start | It completes, confirms stop or loses transport | Its receipt distinguishes exit status, confirmed stop and uncertain outcome without automatic replay. |
| A transfer runs on an authorized live SFTP endpoint | A client queries that attempt or a replacement attempt | Only the originating visible attempt exposes the allowlisted activity. |

## Detailed Implementation Plan

File paths below use these repository-relative prefixes.
Use the listed files as the write boundary for each package.
A material change in an owning file, requirement or external contract triggers revision of the affected package before it advances.
Complete each package's characterization, contract change and acceptance check in that order.

| Prefix | Directory |
| --- | --- |
| `A/` | `app/src/main/java/cz/auderis/audatty/app/` |
| `AT/` | `app/src/test/java/cz/auderis/audatty/app/` |
| `AC/` | `app/src/acceptanceTest/java/cz/auderis/audatty/app/` |
| `M/` | `mcp/api/src/main/java/cz/auderis/audatty/mcp/api/` |
| `S/` | `ssh/src/main/java/cz/auderis/audatty/ssh/` |
| `ST/` | `ssh/src/test/java/cz/auderis/audatty/ssh/` |
| `SI/` | `ssh/src/integrationTest/java/cz/auderis/audatty/ssh/` |

### 1A. Unify MCP terminal input policy

**Depends on** the live-profile authority and existing inspected paste path from P05a/P05b.
**Produces** a common input admission rule for 1B and a profile selector with legacy-compatible serialization.

- Create `A/McpTerminalInputPolicy.java` to evaluate the effective preset, operation kind, grant, attempt and observed shell state.
- Modify `A/AppMcpProfileAuthority.java`, `A/AppMcpSessionRegistry.java`, and `A/McpTerminalInputTarget.java` so the registry issues a live permit for the specific input kind and the target combines it with the current attempt and prompt guard.
- Modify `A/TerminalControlMcpOperations.java`, `A/McpStagedCommandService.java`, and `A/TerminalSessionCoordinator.java` to route every MCP terminal input through that policy.
  Keep raw byte encoding behind the existing input target.
- Modify `settings/src/main/java/cz/auderis/audatty/settings/McpAccessPreset.java` to add the reviewed-only preset and explicit direct-input permission.
  Modify `A/gui/config/MainWindowConfigurationPanelFactory.java` to label the option in the profile editor.
- Modify `doc/configuration/options.md` and `doc/components/mcp/server.md` to document the preset and runtime behavior.

#### Input admission

Apply the table after normal authentication and target visibility checks.
A grant refers to a live session control grant for the requesting principal.
The reviewed-only policy blocks the four direct tools before paste inspection, prompt lookup or queueing.

| Saved preset | Grant and named probes | Text and keys | Paste | Direct command | Staged command |
| --- | --- | --- | --- | --- | --- |
| `OFF` | Unavailable | Deny | Deny | Deny | Deny |
| `READ_ONLY` | Unavailable | Deny | Deny | Deny | Deny |
| `CONTROL_AND_PROBES` | Keep current rules | Grant | Grant and paste inspection | Grant, current idle prompt and paste inspection | Grant, current idle prompt, local submit and paste inspection |
| `REVIEWED_CONTROL_AND_PROBES` | Same as control and probes | `REVIEW_REQUIRED` | `REVIEW_REQUIRED` | `REVIEW_REQUIRED` | Grant, current idle prompt, local submit and paste inspection |

`terminal.command.stage` has no remote submit action.
A direct-tool denial points to that tool and explains the grant and supported shell marker prerequisite.
If direct run lacks an idle observation, return `IDLE_PROMPT_REQUIRED` and point to the shell integration or a permitted interactive input tool.
Reuse the staged validator for direct run.
Reject blank text, line separators, ISO control characters and invalid Unicode.
Measure the original line in encoded UTF-8, with a limit of 4,096 bytes before paste framing or Enter.
Reject CR and LF instead of trimming them.
The app supplies Enter through the existing inspected paste path, which still respects the effective paste policy and its confirmation requirements.

Capture the verified attempt and prompt generation before opening any review UI.
Reuse the existing staged generation invalidated by shell or cwd markers, alternate-screen changes, and accepted human or other terminal input that changes command context.
Keep the inspected bytes fixed after local acceptance and recheck the generation, grant, profile, target and attempt at the writer's last decision before I/O.
Use the existing ordered writer and its current permit guard.
Treat changes ordered after writer admission as occurring after an attempt to send.
Use the existing human terminal and Command Editor paths.

**Gate.** Extend `AT/AppMcpTerminalControlTest.java`, `AT/TerminalSessionCoordinatorTest.java`, `AT/SessionInputWriterTest.java`, `AC/McpStagedCommandAcceptanceTest.java`, and `settings/src/test/java/cz/auderis/audatty/settings/SettingsJsonMapperTest.java`.
Create `AC/McpTriageProtocolAcceptanceTest.java` and run the initial profile/input matrix through localhost MCP using the fixture described below.
Cover every ingress, unmarked and stale prompt, alternate screen, exact reviewed bytes, cancelled paste, legacy read/write, trailing newline, and 4,096/4,097-byte inputs including multibyte characters.
After the human types and returns to idle while the writer is paused, require zero writes from the stale approval.
Verify that the caller, desktop and audit log use the same denial code and recovery guidance.

### 1B. Own command receipts, wait cancellation, and discovery

**Depends on** the accepted input guard from 1A.
**Produces** a single command completion store for 2 and the issuer/profile receipt authorization contract reused by 4.

- Create `A/McpCommandReceiptStore.java` for bounded receipt state.
- Modify `A/AppMcpProfileAuthority.java`, `A/AppMcpSessionRegistry.java`, `A/TerminalSessionCoordinator.java`, `A/SessionInputWriter.java`, `A/McpStagedCommandService.java`, and `A/TerminalControlMcpOperations.java` for the shared operation ID, receipt authority and typed writer disposition.
  Preserve the existing Boolean completion adapter for callers that only need success.
  Reuse OSC correlation, and replace the coordinator's separate 16-entry completion cache with receipt reads.
- Modify `A/McpCommandWaitRequest.java` and `M/McpCommandWaitResult.java` and `M/McpStagedCommand.java` as needed for queued result visibility, and create `A/McpCommandCancelRequest.java` for the operation-scoped wire contract.
- Modify `A/AppMcpCapabilityCoverageSource.java`, `README.md` and `doc/components/mcp/server.md` for registered names, schemas, hints and receipt visibility.
  Verify transport reset and permanent-token revocation against the live identity supplier.
  Use the existing app reset wiring or add the missing cleanup callback in `A/MainWindowFactory.java` if the app reset misses the receipt store.

#### Identity and retention

Use the transport-authenticated `McpClientIdentity` instance, current authorization, profile permit, saved target and authorization generation.
The profile permit captures the exact profile revision at issuance and has a check independent of the session grant.
Disconnect, reconnect, capture clear and control grant release or expiry preserve owner metadata when the principal and profile permit are still current.
A changed profile revision, profile disable, authorization reset, listener restart, credential revocation or app restart invalidates visibility.
Reauthentication after an authorization reset uses a new authorization context and does not recover earlier receipts.
A persisted token verifier grants authentication only through the current listener check.
Neither token material nor a display label becomes an ownership key.
Store receipts in memory, at most 32 total, expiring 10 minutes from issuance and evicting oldest issuance first.
An invalidated, evicted, expired, unknown or foreign ID returns `UNAVAILABLE` and echoes no identifying fields.

Allocate an operation ID for direct run or on local staged submit, before attempting to queue bytes.
Expose the same ID in the authorized staged status, command wait, cancellation, watch and evidence references.
A proposal declined before submit retains only its proposal ID.
Serialize state changes per receipt.
Keep evidence anchors separately so a missing or evicted range cannot erase a known completion.

| Receipt state | Writer or marker evidence |
| --- | --- |
| `QUEUED` | Operation ID issued and awaiting I/O decision. |
| `NOT_SENT` | Rejection, discard or expired guard before invoking the SSH write. |
| `SENT` | SSH write returned successfully and no verified completion is known. |
| `COMPLETED` | Correlated same-attempt finish has a valid exit status. |
| `OUTCOME_UNKNOWN` | Write threw after I/O entry, or the verified attempt ended after writer admission without completion evidence. |

Arm correlation at actual I/O entry and hold early recognized marker results until the writer callback settles.
A valid same-attempt correlated finish establishes `COMPLETED` even if the transport reports an uncertain write.
A pre-I/O rejection discards any pending correlation.
Once attempt teardown or a terminal disposition closes correlation, ignore later markers.
A missing start marker leaves a successful write `SENT` while the attempt is live and evidence reports the missing marker.
A wait timeout alone leaves execution state intact.
Record completion time from the correlated marker.

#### Wait and cancel wire contract

Keep the existing wait request fields and result fields.
Add `operationId`, `executionState` and `waitDisposition`; the last is `RESOLVED`, `TIMED_OUT`, `CANCELLED` or `UNAVAILABLE`.
Set `completed` only for `COMPLETED` and retain `COMMAND_COMPLETED` with `MEDIUM` confidence for that execution result.
Return exit status and marker observation time only for `COMPLETED`.
For unresolved execution with `TIMED_OUT`, retain legacy reason `UNKNOWN` and use the explicit disposition for new clients.
For other authorized results use the execution state as reason code, except that a cancelled wait reports `WAIT_CANCELLED`.
Use `LOW` confidence and null exit fields when no completion is known.
For an unavailable receipt use `UNAVAILABLE`, empty identifier fields and null execution state.
With the issuing principal and live profile permit, a wait can return metadata without a control grant.
Use a default and maximum of 5,000 ms and allow zero for a snapshot.
Reject negative timeouts, and bound any larger request to 5,000 ms.

Require `sessionId` and accept `operationId` as schema-optional for legacy calls.
A missing or blank ID returns `OPERATION_ID_REQUIRED` before lookup.
With an owned receipt and matching live grant on its original attempt, cancel releases all of its currently active waits.
Return an accepted `WAIT_CANCELLED` when at least one waiter wins the cancellation or `NO_ACTIVE_WAIT` for a known eligible operation with no active waiter.
Use the existing session operation result envelope.
Unknown or foreign IDs, stale attempt grant, or failed permit return the generic unavailable envelope.
Cancellation changes only the dispositions of current waits and produces zero terminal writes.
A subsequent wait reads the original receipt.
Resolve wait expiry, cancellation and receipt updates in recorded order under the store lock.
Wake invalidated or evicted active waits as `UNAVAILABLE` and recheck read authority immediately before returning any fields.

**Gate.** Extend `AT/AppMcpSessionRegistryTest.java`, `AT/AppMcpIdentityAuthorityTest.java`, `AT/AppMcpResourceProtocolTest.java`, `AT/AppMcpCapabilityCoverageSourceTest.java`, `AT/SessionInputWriterTest.java` and `AC/McpTriageProtocolAcceptanceTest.java`.
Check pre-I/O denial against I/O exception after entry, early markers, marker loss, two same-label principals, two attempts, legacy cancel, concurrent waits, completion and expiry races, and reread after cancel.
Check same owner after reconnect and capture clear, credential revocation and authorization reset, receipt eviction and rereads beyond 16 completions.
Compare the foreign, unknown and expired wire envelopes and require zero cancel bytes.
Verify that exposure and tool hints match `tools/list`.

### 2. Restore evidence after reconnect and preserve its provenance

**Depends on** the receipt identity, completion time and owner check accepted in 1B.
**Produces** an attempt-bound evidence path through watches, review, and export.

- Modify `A/TerminalSessionCoordinator.java`, `A/CommandRanges.java`, `A/CommandNavigationDialog.java`, and `A/MainWindowFactory.java` to expose the operator action **Start Fresh Evidence Capture…** for a verified connected attempt whose capture is unavailable.
- Modify `terminal/swing/src/main/java/cz/auderis/audatty/terminal/swing/TerminalPanel.java` and `terminal/core/src/main/java/cz/auderis/audatty/terminal/core/TerminalScreen.java` to reuse existing reset/clear primitives through one EDT operation that clears capture-accessible cells and scrollback, resets selection, and invalidates prior capture handles.
- Modify `A/McpCommandEvidenceService.java`, `A/AppMcpSessionRegistry.java`, `A/McpWatchService.java`, `A/IncidentHandoffService.java`, `M/McpCommandEvidence.java`, and `M/McpWatch.java` to carry source observation time and an authorized availability reason.
  Update `doc/components/mcp/server.md`.

#### Capture cutover

Offer the action for a verified reconnected attempt with closed capture on the main screen.
Its confirmation names the tab and warns that visible terminal content and scrollback will be cleared.
Capture the attempt before showing the confirmation and recheck that same attempt, verified target, current connection, main screen and sensitivity before clearing.
A second reconnect, changed trust or alternate screen cancels the action.
An attempt marked sensitive stays ineligible.

Perform revalidation and cutover as one EDT operation.
Fence that attempt's output queue at the last admitted sequence and accept only post-fence output for constructing new evidence anchors.
Render or discard already queued current-attempt output before clearing.
Discard superseded-attempt output before parsing it.
Clear capture-accessible display and scrollback, reset selection, retire old range, approval, watch and handoff evidence references, and publish the fresh epoch last.
Preserve live bracketed paste, cursor, keypad and mouse modes.
Use a content-only operation based on the existing erase and scrollback primitives.
Apply normal rendering to current bytes and require a full new command start and finish after the fence for excerpt eligibility.
Do not reopen old approval handles or carry command blocks across epochs.
Leave owned metadata receipts intact under 1B.

Check authority before resolving evidence status.
Unauthorized and foreign reads return `UNAVAILABLE`.
An authorized reference to a closed epoch returns `CAPTURE_INVALIDATED`.
For a current epoch, use `MARKERS_MISSING` when a confirmed write has no correlated start after 10 seconds from writer admission.
Use `PENDING` for a current attempt with a start and no finish, and `RANGE_EVICTED` for an anchor no longer retained.
A resolved excerpt awaiting approval returns `REVIEW_REQUIRED`.
An authorized reference without any known eligible evidence returns `UNAVAILABLE`.
Report watch command completion independently of its excerpt's review state.
The excerpt and handoff item carry the receipt's correlated completion time.
Recheck authority and epoch after excerpt or export review and before release or disk write.

**Gate.** Extend `AT/McpCommandEvidenceServiceTest.java`, `AT/McpWatchServiceTest.java`, `AT/IncidentHandoffServiceTest.java`, `AC/CommandHistoryAcceptanceTest.java` and `AC/McpTriageProtocolAcceptanceTest.java`.
Seed old and sensitive sentinels, reconnect again during confirmation, and enqueue old-attempt output plus current pre-fence cells and markers.
Verify that declining leaves scrollback intact, confirming clears only content, and post-clear terminal mode behavior is unchanged.
Check stale handles, missing and evicted ranges, watch completion with pending review, a new approved excerpt and its completion timestamp in export.
Confirm zero old or sensitive bytes on the wire and no artifact written after authority changes during review.

### 3. Compare typed probe observations

**Depends on** existing live probe authority, retained result access and the generic unavailable convention in 1B.
The probe producer and comparison logic can proceed independently of 2.
Land the handoff service, shared tests and MCP documentation edits after 2.
**Produces** a typed observation projection for desktop, MCP, and handoff.

- Modify `S/probe/StandardProbeCatalog.java` to define `OBSERVED` versus `UNKNOWN` from probe-specific validated output and exit status.
  Keep the canary-positive predicate distinct.
- Create `A/ProbeObservationProjector.java` to project existing typed probe results with profile scope, operation ID, source, time, and observation quality.
- Modify `A/ProbeMcpOperations.java`, `A/McpProbeCompareService.java`, `A/HumanProbeDialog.java`, `A/IncidentHandoffService.java`, `M/McpProbeRunResult.java`, and `M/McpProbeComparison.java` to use the projection.
  Update `doc/components/ssh/probe.md` and `doc/components/mcp/server.md`.

#### Observation and comparison contract

Project existing typed results once after bounded intake and retain source, UTC observation time, profile scope, probe definition, field values, nullable exit code and original execution status.
Keep MCP operation ID and owner in the access envelope.
Reuse the same observation instance or immutable value for live comparison, retained comparison and handoff.
Human previous-observation access remains separate from MCP retention.

For `ssh-service`, observe `active` with exit 0 and `inactive` with exit 3.
Exit 3 alone means that the unit is not active.
[systemctl v256 exit status](https://www.freedesktop.org/software/systemd/man/256/systemctl.html#Exit%20status)
Treat failed, transitional, unknown or missing units, mismatched text and exit status, timeouts and malformed, incomplete or oversized output as `UNKNOWN`.
Reuse the existing typed output validation and the separate positive canary rule.
Keep inactive ineligible for a positive canary.
Use `kernel-version` as the second baseline with its existing validated fields and successful exit.

Keep the existing run and paired comparison fields and add observation quality and observation time to run results.
Add probe ID, original execution status, nullable exit code and observation quality to comparison observations.
Retained comparison uses `probes.compare_results(leftOperationId, rightOperationId)` and the existing comparison result envelope.
It launches no SSH.
Authorize both retained operations against the same current requesting principal and each current probe-enabled profile.
Keep the existing 15-minute, 128-result and 256 KiB retention limits and recheck access guards before return.
Select outcomes in this order and add the corresponding `reasonCode`.

| Status | Reason | Condition | Result |
| --- | --- | --- | --- |
| `UNAVAILABLE` | `UNAVAILABLE` | Either ID is missing, expired, foreign or no longer authorized | No observations or field differences. |
| `INCOMPARABLE` | `DEFINITION_MISMATCH` | Both are authorized but probe definitions differ | Safe observation metadata and no differences. |
| `INCOMPARABLE` | `OBSERVATION_UNKNOWN` | Same definition and an observation is unknown | Safe observation metadata and no differences. |
| `INCOMPARABLE` | `FIELD_SET_MISMATCH` | Both are observed but field sets differ | Safe observation metadata and no differences. |
| `COMPARED` | `COMPARED` | Both are observed with matching definitions and fields | Both observations and typed field differences. |

Expose the same comparison decision on desktop and MCP while retaining each viewer's authority rules.

**Gate.** Extend `AT/McpProbeCompareServiceTest.java`, `AT/ProbeMcpOperationsTest.java`, `AT/HumanProbeDialogTest.java`, `AT/CanaryProbeRunTest.java`, and `AT/IncidentHandoffServiceTest.java`.
Create `ST/probe/StandardProbeObservationTest.java` for valid status/exit pairs and failure or size cases.
Exercise active versus inactive, failed and missing units, incompatible fields, two retained versions, foreign owners, changed profiles and expiry.
Assert one timestamp and field set across authorized live, retained and handoff projections, and zero remote launches from retained comparison.

### 4. Qualify one dedicated development recipe

**Depends on** the issuer/profile read contract from 1B and the existing reviewed excerpt interface, including independent metadata and excerpt state.
A shared-tab capture reset is independent of this fixture.
**Produces** a versioned supervisor receipt and safe recovery evidence for one disposable workflow.

- Modify `A/AppMcpSessionRegistry.java` to supply separate execution and receipt-read permits to the job service.
- Modify `A/DevJobService.java`, `A/DevJobMcpOperations.java`, `A/DevJobDialog.java`, `M/McpDevJob.java`, `S/devjob/SshDevJobProtocol.java`, and `S/devjob/SshDevJobConnector.java` to negotiate runner version, bound lifecycle time, and report result metadata independently of excerpt approval.
- Modify `ssh/src/integrationTest/resources/devjob/runner.py` and `ssh/src/integrationTest/resources/devjob/test.sh` to exercise the existing fixed `fixture-test` as the first qualified recipe.
  Update `doc/configuration/options.md` and `doc/components/ssh/probe.md`.

#### Fixture and protocol v2

Select the direct verified Development profile using the JVM system property `audatty.devjob.fixtureProfileId` set to the disposable saved profile ID.
Require `CONTROL_AND_PROBES`, its live grant and verified direct parent attempt for open and run.
For the reviewed-only preset, deny launch before opening a channel.
Use the disposable container's existing /opt/audatty-dev/workspace with fixture subdirectory `sub`.
Restrict the qualified run to `fixture-test` with a resolved directory inside that workspace.
Keep any existing fixture setup recipe distinct from qualification.
Each of two consecutive runs in one instance must report the same selected subdirectory and preserve a fixture-owned workspace marker.
Start Bash with the existing isolated startup, HOME and task-local HISTFILE.
Keep the concurrent human history assertion.

Keep the existing big-endian four-byte length prefix and bounded UTF-8 JSON payload, with lengths 1–65,536.
Require version 2 on every frame, the negotiated instance ID, the exact operation ID and strictly increasing event sequence.
Keep request kinds `HELLO`, `RUN` and `STOP` with the existing fields.
`READY` carries the HELLO ID within five seconds of channel establishment.
Before readiness, an incompatible, malformed, missing or late response makes the instance unavailable with fixture recovery guidance.
`STARTED` carries the RUN ID once the child starts.
`STDOUT` and `STDERR` carry bounded text and the RUN ID after start.
Treat child text as data regardless of contents.
`COMPLETED`, `BLOCKED` and `CANCELLED` are mutually exclusive terminal frames for a run.
They carry the RUN ID and final nonnegative `stdoutBytes`, `stderrBytes`, `stdoutTruncated` and `stderrTruncated`.
The counts measure bytes read from the child pipes before text truncation.
Only `COMPLETED` has a non-null exit status.
Reserve fixture exit 64 for unavailable input and emit `BLOCKED` with its allowlisted cause `UNSUPPORTED_INPUT`.
Map that to API state `BLOCKED`, reason `BLOCKED_UNSUPPORTED_INPUT`, and a null exit status.
Use `CANCELLED` only once the supervisor has reaped the active direct child.
Echo the active RUN ID in a STOP during a recipe.
An idle STOP closes the instance under its own request ID without rewriting earlier receipts.
The fixture contract covers the declared child and fixture scripts.

Start the app's 60-second monotonic recipe deadline immediately before sending RUN.
Start the runner's 60-second deadline when it accepts RUN.
Either deadline initiates stop.
After app timeout, requested stop or execution authority loss, allow one second for a valid terminal frame before closing the channel.
A valid completion or blocker accepted before the stop state wins.
After entering the stop state, a valid `CANCELLED` confirms stop and a valid `COMPLETED` or `BLOCKED` proves the recipe finished before stop took effect.
After the acknowledgement window, transport loss or a protocol error, finalize an admitted run without terminal evidence as `OUTCOME_UNKNOWN`.
A rejected request before channel send gets an unavailable reason and is eligible for a new explicit request.
Keep the first accepted terminal disposition immutable.
The runner emits `CANCELLED` after stopping and reaping its timed-out child, using an allowlisted `DEADLINE_EXCEEDED` cause.
For app-initiated stop, use the recorded app reason when the acknowledgement confirms stop.
Never automatically replay a recipe.

#### Receipt and excerpt

Drain both streams while bounding the time allowed for shutdown, and keep at most 8 KiB of preview data for each stream.
Enforce the app cap on encoded bytes and the combined reviewed excerpt cap of 8 KiB.
Truncation flags include runner cap and app cap.
If transport ends before a final frame, expose only the number of preview bytes received and set `countsFinal` false.
Add optional `exitStatus`, observed counts and truncation flags, and `countsFinal` to the existing job result.
Keep metadata and excerpt authorization separate.
Retain a safe job receipt up to 10 minutes from issuance in an oldest-first 32-result store independent of the active instance.
Apply the same issuer and profile authority rule as 1B.
Loss of the parent attempt or grant can preserve metadata but stops execution eligibility and raw evidence release.
Keep receipts through a replacement job until normal eviction, expiry or authority invalidation.

**Gate.** Extend `AT/DevJobServiceTest.java`, `ST/devjob/SshDevJobProtocolTest.java` and `SI/SshDevJobIntegrationTest.java`.
Exercise v1, malformed or late READY, wrong or repeated IDs, timeout, output resembling control frames, overflow and exit 64.
Verify valid stop after reap, late completion, missing acknowledgement, disconnect, premature process exit, missing final counts, grant loss, principal isolation, replacement instance and the reviewed-only denial before channel open.
Run two recipes from the same workspace, verify the marker and concurrent human history.
The container-backed gate qualifies only the declared runner and profile configuration.
For an optional time comparison, use the same fixed fixture task and directory in the manual shell and MCP paths.
Measure from initiating each path through visible outcome and count copy/paste operations.
Keep these metrics outside the correctness gate.

### 5. Expose reviewed SFTP activity metadata

**Depends on** current-profile and session visibility and the P23 transfer slice below.
A command writer or wait-cancel change is independent of this read adapter.
**Produces** one read-only adapter for P29.

- Create `A/SftpMcpOperations.java`, `A/SftpSessionActivityStore.java`, and `M/McpSftpActivity.java` for a typed projection of existing activity.
- Modify `A/SftpTransferDialog.java`, `A/SftpSessionTarget.java`, `A/SftpTransferActivity.java`, and `A/MainWindowFactory.java` to attach the verified session/attempt to activity at the source and destination independently.
- Modify `A/AppMcpSessionRegistry.java`, `A/AppMcpModule.java`, `A/AppMcpCapabilityCoverageSource.java`, and `doc/components/mcp/server.md` to scope and register the adapter.

#### Endpoint attribution and read contract

Qualify the existing P23 transfer slice before exposing it.
Prove the queue refuses a stale or wrong endpoint before opening it, stops cancelled work, and leaves the original destination and unrelated files intact while removing its own staging data.
Use `SftpTransferDialogTest`, `SftpCopyQueueTest`, `SftpCopyEngineTest` and `SftpTransferEngineTest` for that baseline.
Add the precise missing case in the owning test if baseline coverage lacks one of these assertions.
P25's procedure decision gates only the procedure package.

Capture each verified endpoint's session ID, attempt, saved target and live guard at queue admission.
Bind each endpoint independently, including both ends of a remote-to-remote transfer.
Use the existing dialog activity producer for desktop and MCP.
Publish to the new attempt journal only for the admitted endpoint whose captured guard remains current.
Do not derive attempt attribution from the saved-profile callback that fans out to desktop tabs.
A rejected or pre-dispatch cancelled transfer produces no MCP entry.
Drop late callbacks after attempt close, reconnect, retargeting or journal eviction.
On capacity eviction of a live attempt's journal, reject later callbacks from previously admitted jobs using their captured journal handle.

Expose read-only `sftp.activity.list(sessionId)` as `{status, events}`.
Require a current authenticated principal and current visible verified session on a profile with MCP exposure.
A control grant is unnecessary for this read.
For an inaccessible ID or current attempt without verifiable binding, return `UNAVAILABLE` and an empty list.
For an eligible attempt with no events, return `OK` and an empty list.
Return at most 32 newest events, newest first, and enforce 256 events per app with oldest-first capacity eviction.
Each event exposes only `observedAt`, `direction`, `state`, `transferredBytes` and nullable `totalBytes`.
Sources use `DOWNLOAD` and destinations use `UPLOAD`.
States are `STARTED`, `COMPLETED`, `FAILED` or `CANCELLED`.
Observe UTC time once at publication and reuse the original safe counts.
Evict the session-attempt journal on close or reconnect.
The query performs no SSH, directory listing or transfer.
Exclude path, overwrite decision, contents and any other endpoint identity.

**Gate.** Extend `AC/SftpPaneAcceptanceTest.java` and `AT/AppMcpResourceProtocolTest.java`.
Create `AT/SftpSessionActivityStoreTest.java`.
Exercise two endpoints, two tabs on one profile, a hidden peer, saved-profile-only transfer, pre-dispatch cancellation and active cancellation.
Complete an old job after reconnect, retargeting or eviction and assert the replacement journal remains empty.
Verify both directions and the field allowlist, generic unavailable response and zero SSH work on query.

## Integrated acceptance and stop conditions

### Execution order

1. Land 1A, then 1B, with one owner for the registry and writer contracts.
2. Land 2 before the shared handoff and documentation changes in 3.
   The disjoint probe producer and comparison logic may proceed after their existing authorization and result contracts are verified.
3. Release 4 from the 1B receipt authorization and reviewed evidence interface.
   Release 5 from verified current-session visibility and the P23 transfer slice.
   Serialize any shared registry or MCP documentation writes with 2 and 3.
4. Run integrated acceptance at the final revision and update capability coverage from the actual tool registry.

### Maintained test entry points

Take JDK, Docker context and logging practice from the selected checkout's verified AudEnv recommendation.
Run `audenv recommend test --project .` and use the compact test route for the full suite.
In the native primary checkout the maintained compact wrapper for selected tasks is `.machine_env\run-compact.ps1 <label> .\gradlew.bat <Gradle arguments>`.
Pass tasks and test filters as distinct arguments.
Use a visible Swing test desktop and a disposable transport fixture.
Keep full logs under the wrapper's reported log location and record the exact tasks, selected tests, revision and result counts.

| Checkpoint | Gradle tasks and required selections |
| --- | --- |
| 1A | `:app:test :settings:test` for the package tests and `:app:swingAcceptanceTest` for `McpStagedCommandAcceptanceTest` and `McpTriageProtocolAcceptanceTest`. |
| 1B | Full `test` and strict `:app:swingAcceptanceTest -Paudatty.sustained.strict=true`, including the receipt and cancel cases in `McpTriageProtocolAcceptanceTest`. |
| 2 | Full `test` and strict Swing acceptance, including `CommandHistoryAcceptanceTest` and the reconnect and handoff cases in `McpTriageProtocolAcceptanceTest`. |
| 3 | Targeted `:app:test :ssh:test` for probe, canary and handoff cases. |
| 4 | Full `test`, strict Swing acceptance and `:ssh:devJobIntegrationTest` for `SshDevJobIntegrationTest` in disposable SSH. |
| 5 | Targeted `:app:test :ssh:test` for the P23 and activity cases and `:app:swingAcceptanceTest` for `SftpPaneAcceptanceTest`. |
| Final | `test :app:swingAcceptanceTest :ssh:devJobIntegrationTest -Paudatty.sustained.strict=true` and all localhost MCP cases included by Swing acceptance. |

Use the existing HTTP runtime and registered tool contributions in `McpTriageProtocolAcceptanceTest`.
Bind to loopback on a disposable nonzero port using temporary settings and the port selection pattern from `DefaultMcpRuntimeTest`.
Inject the fixture's two same-label, independently revocable `McpClientIdentity` objects through `McpHttpAuthorizationService` on `DefaultMcpRuntime`.
Reuse the `GuiWorkspaceFixture` connector seam and the controllable `SshShellSession` pattern in `McpStagedCommandAcceptanceTest` for byte-level and interleaving assertions.
Run `DefaultMcpRuntimeTest` with the full unit suite for production auth and actual listener reset behavior.
Assert the generated registration over `initialize`, `tools/list` and `tools/call`.
Include positive controls and assert expected test selection and nonzero cases for every gate.
Keep the job runner qualification on its existing container-backed SSH task.
Set and restore the fixture profile system property within the app gate when exercising the registry selector.

### Stop and rollback

- A denied request reaching SSH blocks 1A and 1B consumers.
  Restore the last qualified admission policy and keep the new preset unavailable until equivalent tests pass.
  Before reverting to a build predating the new preset, migrate affected profiles explicitly to `OFF` after backing up settings.
- Receipt ownership failures or false success block 1B and receipt consumers.
  Roll back consumer changes first and keep command and job metadata hidden until current authorization can be proved.
- Old or private evidence reaching MCP blocks 2 and its export integration.
  Keep reconnected capture closed and preserve the existing human terminal.
- Unsupported probe results block 3.
  Keep the previous comparison behavior and preserve original execution and canary semantics.
- A failed runner gate blocks 4.
  Keep incompatible or unqualified runners unavailable and preserve verified workflows on the parent session.
- A failed P23 identity, cancellation or cleanup gate blocks 5.
  Withhold the MCP adapter and retain the desktop transfer path.
  A P25 failure blocks the future procedure package.
- A rollback cannot undo remote bytes already sent or restore scrollback cleared with operator consent.
  Record uncertain I/O and avoid automatic replay.
