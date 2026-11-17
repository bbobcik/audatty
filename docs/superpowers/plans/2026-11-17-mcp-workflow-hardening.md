# MCP workflow hardening and qualification

**Proposed implementation plan** · 2026-11-17
**Predecessor** · [MCP drift report](../../2026-11-17_DRIFT_REPORT.md)
**Roadmap** · [M2, A08, B14–B18, B21 and B22](../../../doc/roadmap.md) · [P05a, P05b, P23–P26, P29 and P30](../../../doc/roadmap-implementation-plan.md)

## Problem and outcome

AudaTTY offers a reviewed MCP command workflow alongside direct input tools that take a separate path to the SSH writer.
Watches and handoff use bounded evidence, but a reconnect can make all later evidence unavailable.
An observed inactive service can be discarded by the comparison layer, and a dedicated job can lose its final receipt when execution authority ends.

Give the operator one enforceable policy for agent input and give the agent honest, scoped receipts and evidence.
Use the resulting contracts to qualify one development recipe and one read-only desktop integration.

## Proposed decisions for review

- Add an opt-in saved-profile preset named `REVIEWED_CONTROL_AND_PROBES`, displayed as **Reviewed commands and probes**.
  Existing presets retain their exposure and ability to request grants.
  Freeform direct command submission on existing control profiles gains an idle-prompt check and shared paste inspection.
  Raw text and normalized keys keep their interactive behavior only when the effective policy permits direct input.
- An operator can start a clean evidence capture after reconnect with an explicit action that clears the displayed terminal buffer and scrollback.
  The operator may keep the old desktop scrollback by leaving capture unavailable for that attempt.
- Use SFTP transfer activity for the first read-only desktop integration.
  Scope it to the verified endpoint and connection instance that produced the activity.
- Qualify a dedicated recipe on one disposable Development profile using the versioned runner.
  Qualifying an installed runner or enabling it on a team's development servers requires a later decision with deployment and host evidence.
- Keep wide file mutation, tunnel creation, fleet execution, credential release, subscriptions, and arbitrary agent shell commands under their existing qualification gates.

The main trade-off is compatibility between existing clients and stronger command admission.
A key allowlist leaves independent ingress paths to reason about.
The proposed preset applies one decision to every input-producing MCP tool and keeps legacy profile migration separate.
An automatic post-reconnect epoch increment leaves old cells readable in the current terminal buffer.
The proposed explicit reset establishes an empty capture boundary with a visible operator choice.

## Workstation and invariants

- Start from current local `main` and check the MCP review, approval, forwarding and SFTP files against this plan before opening a write scope.
  Reuse a suitable isolated checkout for implementation.
  The drift report is the design baseline and its commit is historical.
- Snapshot the tracked source revision and record the live AudEnv build, test, and disposable SSH fixture routes for the selected checkout.
  Run targeted tests through the recommended compact route and retain each log.
- Keep app policy separate from Swing composition, terminal storage, SSH transport, and MCP dispatch.
  Refactor the shared decision or result seam first, with characterization tests before behavior changes.
- Bind execution to the current authenticated principal, effective profile, verified target, connection attempt, and applicable control grant.
  Recheck at dispatch and after any UI review.
  Remote text and shell signals are advisory inputs and never confer authority.
- Keep raw terminal and probe output out of logs, settings, and unrestricted MCP responses.
  Authorization failures use safe stable reasons and recovery text in the API, UI, and logs.
  Foreign and unknown IDs return the same outward unavailable result.
- Revert dependent packages before reverting producer contracts.
  If a security or identity gate fails, disable the newly introduced capability or retain the last qualified policy.
  Preserve existing human workflows throughout rollback.
- Use one logical commit per task with the active ticket prefix, following the repository's JUnit Jupiter and AssertJ conventions.

## Critical user journeys

| Given | When | Then |
| --- | --- | --- |
| Two authenticated clients and a reviewed-only profile | One client sends a direct input request or guesses the other's operation ID | The writer receives zero bytes and foreign IDs reveal no session or result details. |
| The operator reviewed a command on an idle prompt | The operator types, retargets, reconnects, or revokes a grant before the queued write | The writer receives zero bytes and the receipt explains how to recover. |
| A reconnect retained old scrollback | The operator starts a fresh evidence capture and shares the result of a new command | The agent can read only the newly reviewed block, and the original command timestamp survives export. |
| Two eligible probe responses report active and inactive service state | The operator or agent asks for a comparison | Both observations are comparable and retain distinct source, time and outcome evidence. |
| A qualified disposable runner has reported a start | The job ends, is cancelled, or its connection disappears | The receipt distinguishes exit status, confirmed cancellation and unknown outcome, with no automatic replay. |

## Detailed implementation

File paths below use these repository-relative prefixes.
Use the listed files as the write boundary for each package.
A material change in an owning file, requirement, or external contract triggers plan revision before that package advances.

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
  If the in-progress profile editor extraction has moved this control, update the file map before implementation.
- Modify `doc/configuration/options.md` and `doc/components/mcp/server.md` to document the preset and runtime behavior.

On reviewed-only profiles, deny `terminal.text.send`, `terminal.keys.send`, `terminal.paste.send`, and `terminal.command.run` with `REVIEW_REQUIRED` and guidance to use the staging tool.
The only MCP-originated terminal write on that profile follows explicit local staged submission.
On an existing direct-input profile, route paste and direct command submission through the same inspected-paste encoder.
Require a fresh observed idle prompt for direct command submission and accept a single printable UTF-8 line of at most 4 KiB.
Let the app supply Enter through the encoder.
Evaluate the attempt, live grant and captured prompt revision again at the writer boundary.
Leave the manually opened Command Editor and human terminal input on their existing paths.

**Gate.** Extend `AT/AppMcpTerminalControlTest.java`, `AT/TerminalSessionCoordinatorTest.java`, `AT/SessionInputWriterTest.java`, `AC/McpStagedCommandAcceptanceTest.java`, and `settings/src/test/java/cz/auderis/audatty/settings/SettingsJsonMapperTest.java`.
Test every ingress and both control presets, stale prompt and alternate screen, a cancelled paste review, a profile downgrade and a revoked queued write.
Assert zero bytes in each denied case, exact bytes for one accepted reviewed command, matching reason text in the log and caller response, and unchanged behavior for legacy settings.

### 1B. Own command receipts, wait cancellation, and discovery

**Depends on** 1A.
**Produces** one authoritative operation identity and a stable read contract for 2 and 4.

- Create `A/McpCommandReceiptStore.java` for bounded command receipts keyed by operation ID.
  Store issuing principal, effective profile identity, attempt, dispatch state and safe timestamps separately from terminal contents.
- Modify `A/AppMcpSessionRegistry.java`, `A/TerminalSessionCoordinator.java`, and `A/TerminalControlMcpOperations.java` to issue and update receipts at enqueue, real writer handoff, and correlated shell completion.
  Reuse the coordinator's OSC marker correlation.
- Modify `A/McpCommandWaitRequest.java`, `M/McpCommandWaitResult.java`, and create `A/McpCommandCancelRequest.java` for the operation-scoped wire contract.
- Modify `A/AppMcpCapabilityCoverageSource.java`, `README.md`, and `doc/components/mcp/server.md` to correct the profile tool name and describe the registered commands, evidence, watches, comparisons and experimental jobs.

Retain up to 32 receipts per app for 10 minutes from issuance.
Use `QUEUED`, `SENT`, `COMPLETED`, `NOT_SENT` and `OUTCOME_UNKNOWN` as execution states.
Return wait disposition separately from execution state.
A five-second bounded wait can return timeout while a command is still in flight.
Accept `sessionId` and `operationId` in `terminal.command.cancel`.
Wake current waits for that operation as cancelled and leave the remote process and command receipt intact.
Return `NO_ACTIVE_WAIT` only for a currently authorized operation whose wait is absent.
Return `OPERATION_ID_REQUIRED` for a legacy session-only cancel body.
A successful SSH write confirms dispatch.
Only a valid same-attempt completion marker confirms exit status.
A disconnect after dispatch can yield `OUTCOME_UNKNOWN`.
A live grant is required for writes and cancellation of an active wait, with receipt reads scoped to the same currently authorized principal and profile.
Reset or profile disable removes receipt visibility.
The read-only and mutating hints in capability coverage must agree with the registered tool descriptors.

**Gate.** Extend `AT/AppMcpSessionRegistryTest.java`, `AT/AppMcpIdentityAuthorityTest.java`, `AT/AppMcpResourceProtocolTest.java`, and `AT/AppMcpCapabilityCoverageSourceTest.java`.
Cross two principals with the same display label and two attempts in one tab.
Check timeout, a cancelled concurrent wait, successful reread of a later completion, denied queued writes, marker loss, and generic foreign-ID denial.
Verify that cancel produces zero terminal bytes and exposed schema names and hints match the actual registry.

### 2. Restore evidence after reconnect and preserve its provenance

**Depends on** 1B.
**Produces** an attempt-bound evidence path through watches, review, and export.

- Modify `A/TerminalSessionCoordinator.java`, `A/CommandRanges.java`, `A/CommandNavigationDialog.java`, and `A/MainWindowFactory.java` to expose the operator action **Start Fresh Evidence Capture…** for a verified connected attempt whose capture is unavailable.
- Modify `terminal/swing/src/main/java/cz/auderis/audatty/terminal/swing/TerminalPanel.java` and `terminal/core/src/main/java/cz/auderis/audatty/terminal/core/TerminalScreen.java` to reuse existing reset/clear primitives through one EDT operation that clears capture-accessible cells and scrollback, resets selection, and invalidates prior capture handles.
- Modify `A/McpCommandEvidenceService.java`, `A/AppMcpSessionRegistry.java`, `A/McpWatchService.java`, `A/IncidentHandoffService.java`, `M/McpCommandEvidence.java`, and `M/McpWatch.java` to carry source observation time and an authorized availability reason.
  Update `doc/components/mcp/server.md`.

Reopen capture only on a new verified connection attempt and only after the operator confirms the local clear.
Keep attempts marked sensitive ineligible.
Invalidate old range indexes and receipt-to-payload links and record the fresh epoch before accepting new command boundaries.
Preserve authorized metadata-only receipts within their original retention limits.
Require complete new anchors and the usual exact-excerpt approval.
Use the command completion marker timestamp for handoff items.
For the issuing client, report `MARKERS_MISSING` when the confirmed write has no correlated start marker within the existing 10-second correlation window.
Report `REVIEW_REQUIRED` for a resolved anchor pending operator approval and `RANGE_EVICTED` when a known anchor no longer resolves.
Keep a command with an observed start and a missing finish pending while its connection remains current.
Keep one generic `UNAVAILABLE` for unauthorized or foreign reads.
A completed watch may link to pending local review and must describe that state.

**Gate.** Extend `AT/McpCommandEvidenceServiceTest.java`, `AT/McpWatchServiceTest.java`, `AT/IncidentHandoffServiceTest.java`, and `AC/CommandHistoryAcceptanceTest.java`.
Create `AC/McpTriageProtocolAcceptanceTest.java` to exercise actual localhost MCP requests with two synthetic principals and a disposable SSH fixture.
Preload old and sensitive sentinels, reconnect, decline then confirm the local clear, run one fresh marked command, read the reviewed excerpt and export a handoff.
Check for zero old bytes, correct old-reference refusal, retained original timestamp, and no artifact written when authority changes during final review.

### 3. Compare typed probe observations

**Depends on** 1B for the authorization and result conventions.
Work in source areas separate from 2 may proceed once their shared interfaces are frozen.
**Produces** a typed observation projection for desktop, MCP, and handoff.

- Modify `S/probe/StandardProbeCatalog.java` to define `OBSERVED` versus `UNKNOWN` from probe-specific validated output and exit status.
  Keep the canary-positive predicate distinct.
- Create `A/ProbeObservationProjector.java` to project existing typed probe results with profile scope, operation ID, source, time, and observation quality.
- Modify `A/ProbeMcpOperations.java`, `A/McpProbeCompareService.java`, `A/HumanProbeDialog.java`, `A/IncidentHandoffService.java`, `M/McpProbeRunResult.java`, and `M/McpProbeComparison.java` to use the projection.
  Update `doc/components/ssh/probe.md` and `doc/components/mcp/server.md`.

For the existing named `ssh-service` probe, qualify `active` with exit 0 and `inactive` with exit 3 as observed values.
Treat unexpected status/exit combinations, incomplete or oversized output, timeouts and unavailable exits as unknown for comparison.
Preserve the original exit code and execution status.
An inactive result must never become a positive canary result.
Qualify `kernel-version` against its existing validation as the second comparison case before adding a new catalog entry.
Add `probes.compare_results` with required `leftOperationId` and `rightOperationId`.
It compares retained observations without launching SSH, after rechecking both profiles and the submitting principal.
Use existing bounded probe retention and compare only matching probe definitions and field sets.
Live paired comparison and the desktop previous-observation workflow use the same rule without merging their independent visibility scopes. [systemctl exit status](https://www.freedesktop.org/software/systemd/man/256/systemctl.html#Exit%20status)

**Gate.** Extend `AT/McpProbeCompareServiceTest.java`, `AT/ProbeMcpOperationsTest.java`, `AT/HumanProbeDialogTest.java`, `AT/CanaryProbeRunTest.java`, and `AT/IncidentHandoffServiceTest.java`.
Create `ST/probe/StandardProbeObservationTest.java` for the status/exit pairs and malformed or oversized evidence.
Exercise active versus inactive, revision comparison with two retained versions, distinct owners, changed profiles and expiry.
Require zero remote launches from the retained comparison tool.

### 4. Qualify one dedicated development recipe

**Depends on** 1B and 2.
**Produces** a versioned supervisor receipt and safe recovery evidence for one disposable workflow.

- Modify `A/DevJobService.java`, `A/DevJobMcpOperations.java`, `A/DevJobDialog.java`, `M/McpDevJob.java`, `S/devjob/SshDevJobProtocol.java`, and `S/devjob/SshDevJobConnector.java` to negotiate runner version, bound lifecycle time, and report result metadata independently of excerpt approval.
- Modify `ssh/src/integrationTest/resources/devjob/runner.py` and `ssh/src/integrationTest/resources/devjob/test.sh` to exercise the existing fixed `fixture-test` as the first qualified recipe.
  Update `doc/configuration/options.md` and `doc/components/ssh/probe.md`.

Keep the direct verified Development profile selected by the existing fixture property.
Require a version-2 ready handshake within five seconds after channel open.
Enforce a 60-second monotonic recipe deadline in both runner and app and request stop on expiry.
Use the existing one-second cancellation-acknowledgement window.
Leave incompatible runners unavailable with recovery guidance.
Emit per-stream observed byte counts and truncation flags independent of text delivery.
Keep at most 8 KiB per stream in app memory and at most 8 KiB in the combined reviewed excerpt.
Expose a nullable exit status only after a valid completion frame.
Reserve exit 64 in the qualified fixture-test recipe for input unavailable.
Map that designated result to terminal `BLOCKED_UNSUPPORTED_INPUT` in the v2 runner.
Test with a fixture variant of the same fixed recipe that returns 64.
Treat child stdout as data, including text resembling a blocker.
Preserve a metadata-only receipt for 10 minutes under the same current principal and profile permit after loss of the parent transport or its input grant.
Keep new execution and raw evidence under their existing stricter gates.
Keep the remote process outcome unknown after an unacknowledged stop or transport interruption following dispatch.
Continue using distinct task-local Bash history and retain a concurrent human-history check.
Capture operator time and copy-paste counts in an explicitly labelled development workflow comparison, outside the correctness gate.

**Gate.** Extend `AT/DevJobServiceTest.java`, `ST/devjob/SshDevJobProtocolTest.java`, and `SI/SshDevJobIntegrationTest.java`.
Cover wrong version, bound startup timeout, fake completion text framed as stdout, per-stream overflow, supported exit codes, blocked input, stop acknowledgement, disconnect, lost parent grant, another principal, and simultaneous human Bash history.
Use a disposable fixture configured through AudEnv to verify two consecutive recipes retain their chosen workspace.
A fixture pass qualifies only the declared runner and profile setup.

### 5. Expose reviewed SFTP activity metadata

**Depends on** 1A/1B and verification of P23 cancellation, endpoint identity, and staging cleanup in the current desktop SFTP code.
**Produces** one read-only adapter for P29.

- Create `A/SftpMcpOperations.java`, `A/SftpSessionActivityStore.java`, and `M/McpSftpActivity.java` for a typed projection of existing activity.
- Modify `A/SftpTransferDialog.java`, `A/SftpSessionTarget.java`, and `A/MainWindowFactory.java` to attach the verified session/attempt to activity at the source and destination independently.
- Modify `A/AppMcpSessionRegistry.java`, `A/AppMcpModule.java`, `A/AppMcpCapabilityCoverageSource.java`, and `doc/components/mcp/server.md` to scope and register the adapter.

Expose `sftp.activity.list(sessionId)` with at most 32 events for the current visible connection attempt.
Return observed time, direction, lifecycle state and byte counts only.
Evict a session-attempt journal on close or reconnect and limit the store to 256 events app-wide.
A saved-profile dialog without a live verified session and a peer endpoint hidden from the caller contribute no per-session data for that endpoint.
Use app-recorded activity only.
A query never opens SSH or SFTP.
Leave a reviewed typed procedure at the P25 entry gate until a real operation has an accepted parameter schema, target check and run/stop contract.
Keep that as a separately scoped implementation package.

**Gate.** Extend `AC/SftpPaneAcceptanceTest.java` and `AT/AppMcpResourceProtocolTest.java`.
Create `AT/SftpSessionActivityStoreTest.java` to test two verified endpoints, a hidden peer, reconnect, retargeting, cancel, and eviction.
Confirm source and destination statuses remain correctly scoped and that the list exposes no pathname, filename, contents, or other endpoint identifier.

## Integrated acceptance and stop conditions

Run the touched module tests and focused Swing fixture after each package.
After 1B, 2 and 4 rerun the full unit and strict desktop suites plus the package's disposable SSH acceptance.
Run the suite at the final integrated revision and record which actual MCP client or localhost fixture exercised the wire contract.
Check the effective profiles, timeout values, result metadata and source links against the docs.
Stop the dependent package if a denied action reaches the writer, an old or private byte reaches MCP, a foreign principal can read a receipt, or a job is reported successful without its completion evidence.
A failed runner, P23 qualification, or P25 procedure gate blocks that package.
Keep independent unit and documentation work moving.
