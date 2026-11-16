# AudaTTY MCP Agent Workflows Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Let an engineer delegate a bounded SSH task, review the evidence, and resume work in AudaTTY.

**Architecture:** Keep Swing and MCP on app facades over the existing command range, session authority, and probe services.
Run the dedicated development workflow through a separate verified SSH channel with a versioned machine protocol.
Use the same operation references for watches and reviewed incident handoff across both kinds of session.

**Tech Stack:** Java 25, Gradle, Swing and Corusco, Apache MINA SSHD, AudaTTY's generated MCP registry, JUnit Jupiter and AssertJ, Bash 5.1+ and Python 3.11+ on the development fixture.

**Spec:** [AudaTTY MCP capabilities for engineers](../../audatty-mcp-agent-capabilities-synthesis.md#suggested-order).

## Global Constraints

- Preserve the current app contracts for MCP authorization, profile visibility, grants, host-key verification, paste inspection, sensitive input, and typed diagnostics.
- Keep rendered terminal evidence in the app facade, terminal parsing in `terminal:core`, and machine job transport in `ssh`.
- Bind evidence and actions to a specific client, profile, and connection attempt or job instance at the relevant execution boundary.
- Treat OSC 7 and OSC 133 as advisory observations and expose source, confidence, and missing or stale context.
- Keep evidence in bounded runtime memory and out of settings, audit records, and ordinary application logs.
- Keep human shell history separate from the dedicated development workflow and preserve AudaTTY auditing and host logging.
- Read ADRs [0014](../../../doc/adr/0014-phase-6-7-foundation-slices.md), [0015](../../../doc/adr/0015-sensitive-input-health-and-probes.md), [0017](../../../doc/adr/0017-comprehensive-mcp-agent-control-surface.md), [0018](../../../doc/adr/0018-deferred-tmux-roadmap-and-next-wave.md), and [0021](../../../doc/adr/0021-live-raw-communication-diagnostics.md) for their directly relevant boundaries.
- Preserve the installed version metadata contract from the root Gradle project.
- Run AudEnv project context and build/test recommendations before work, retain complete logs, and use disposable SSH and Swing fixtures for the acceptance gates.
- Use one logical commit per task with the current implementation ticket prefix after the task's gate passes.

## Review Focus

- A retained evidence ID is read by a second client or after profile exposure changes. Return a generic unavailable result with no text or target details. Task 1.
- A staged action sits in the writer queue while the operator types in the remote prompt or reconnects. Cancel the write and report the stale reason. Task 2.
- A dedicated job loses the SSH channel after start and before an exit record. Return an unknown outcome, preserve the operation ID, and submit nothing automatically. Task 3.
- A normal Bash session and the agent runner start simultaneously with a pre-existing human history. Keep the human history readable and writable by the normal session only. Task 3.
- A watch reader returns after its cursor falls out of retention. Signal the gap and return the retained terminal result with a recovery cursor. Task 4.

---

## File and dependency map

Paths beginning with a root abbreviation below are relative to that exact repository directory.

| Root | Directory |
| --- | --- |
| `A/` | `app/src/main/java/cz/auderis/audatty/app/` |
| `AT/` | `app/src/test/java/cz/auderis/audatty/app/` |
| `AC/` | `app/src/acceptanceTest/java/cz/auderis/audatty/app/` |
| `S/` | `ssh/src/main/java/cz/auderis/audatty/ssh/` |
| `ST/` | `ssh/src/test/java/cz/auderis/audatty/ssh/` |
| `SI/` | `ssh/src/integrationTest/java/cz/auderis/audatty/ssh/` |
| `M/` | `mcp/api/src/main/java/cz/auderis/audatty/mcp/api/` |

- **Shared tab, Tasks 1–2.** `CommandRanges` owns rendered anchors, `TerminalSessionCoordinator` owns the current connection attempt and input, and `CommandNavigationDialog` and `CommandEditorDialog` own review in Swing.
- **Dedicated development session, Task 3.** The SSH transport owns the verified channel and framing, and an app service owns authorization, job state, and operator controls.
- **Attention and comparisons, Tasks 4–5.** A watch service owns bounded events from the two operation sources, and the existing probe facade owns probe execution and authorization.
- **Evidence shaping and incident handoff, Task 6.** A pure reducer transforms approved excerpts, and an app facade resolves references for an operator-reviewed artifact.
- Tasks 1 and 2 share session authority and are ordered for the first end-to-end gate.
- Task 3 reuses the evidence reference format from Task 1 and has its own development-only gate.
- Task 4 consumes both session event sources, Task 5 can proceed after the shared-tab gate, and Task 6 consumes outputs from Tasks 1, 4, and 5.

Use the exact Gradle commands below through AudEnv's compact test route.
For targeted PowerShell calls in this checkout, its documented wrapper takes a task label, `.\gradlew.bat`, then the listed Gradle arguments.
A red step must fail for the named missing behavior or API.
A pre-existing compile or infrastructure failure blocks that gate and should be diagnosed independently.
When reverting a milestone, revert dependent commits first and retire any live job or staged action through its normal close path.

## Milestone 1 — Close the shared-tab loop

### Task 1 — Share and read command-scoped evidence

**Files**

- Modify `A/CommandRanges.java` to return the completed anchor from `observe`.
- Modify `A/TerminalSessionCoordinator.java` to correlate the anchor and existing completion observation in the same marker event and resolve rendered ranges on the EDT.
- Modify `A/CommandNavigationDialog.java` and `A/MainWindowFactory.java` to open a preview for one selected command and send that exact excerpt to the chosen MCP client.
- Create `A/McpCommandEvidenceService.java` for guarded, expiring in-memory evidence and `M/McpCommandEvidence.java` for its public data.
- Modify `A/TerminalControlMcpOperations.java` to register the read tool and `doc/components/mcp/server.md` to document evidence scope and retention.
- Test in `AT/McpCommandEvidenceServiceTest.java`, `AT/TerminalSessionCoordinatorTest.java`, and `AC/CommandHistoryAcceptanceTest.java`.

**Interfaces**

- Change `CommandRanges.observe(TerminalSemanticEvent event, Instant observedAt)` to return `Optional<CommandRanges.Block>`.
- Add `TerminalSessionCoordinator.commandOutputAnchor(String operationId) -> Optional<CommandRanges.Block>` for the current attempt.
- Add `McpCommandEvidence.Ref(String sessionId, String operationId, String evidenceId)` and `McpCommandEvidence.Result(Status status, Ref ref, String text, Integer exitStatus, String source, String confidence, boolean truncated)`.
- Add `McpCommandEvidence.Status` values `AVAILABLE`, `PENDING_REVIEW`, `RANGE_UNAVAILABLE`, and `UNAVAILABLE`.
- Add `McpCommandEvidenceService.approve(Ref operation, String reviewedExcerpt, McpClientIdentity recipient) -> Ref` behind the local review action.
- Add `McpCommandEvidenceService.read(Ref ref, McpClientIdentity client) -> Result` and expose `terminal.command.output.read` with `Ref` as the request.
- Accept an empty `evidenceId` for lookup by an owned submission ID and return the complete reference after approval.
- Reuse that same empty-field form internally before a human-selected block has been approved, with an app-generated operation ID bound to the selected block.
- Use the requester identity from the MCP call or the current session control grant as the eligible recipient and show its label in the review.
- The agent can obtain references deliberately shared with it by calling `terminal.command.output.list(String sessionId) -> List<Ref>`.
- Resolve the live UI anchor with `CommandRanges.revealMatch` while the range is retained.

- [ ] **Write failing correlation and authorization tests.**

  Drive OSC markers through the existing coordinator fixture with an agent submission followed by a separately started human command.
  Use fixture clock and two authorized identities to verify service disclosure.

  ```java
  assertThat(coordinator.commandOutputAnchor(agentOperationId)).containsExactly(agentBlock);
  assertThat(wrongClientRead.status()).isEqualTo(UNAVAILABLE);
  assertThat(wrongClientRead.text()).isEmpty();
  assertThat(readAfterProfileRevocation.text()).isEmpty();
  assertThat(readAfterEviction.status()).isEqualTo(RANGE_UNAVAILABLE);
  assertThat(reviewedRead.text()).isEqualTo("selected output");
  assertThat(reviewedRead.source()).isEqualTo("OSC133_RENDERED_RANGE");
  ```

  Add cases for missing or reordered markers, alternate screen, a sensitive attempt, a wide UTF-8 character at the cap, and observation revocation during review.
  Assert that withheld content and adjacent commands are absent from MCP responses and captured logs.
  In Swing, assert that review selects one recipient, publishes the exact approved preview, and reveals the original range when available.

- [ ] **Run the red gate.**

  Run `:app:test --tests '*McpCommandEvidenceServiceTest' --tests '*TerminalSessionCoordinatorTest'` and expect the missing evidence API or a failed scope assertion.

- [ ] **Implement bounded evidence.**

  Use the existing marker state, rendered epoch and line anchors, and session capture guards.
  Retain the operator-reviewed excerpt in memory for at most 10 minutes, 32 receipts app-wide, and 8 KiB UTF-8 per receipt.
  Publish only once the operator has approved the exact excerpt and current recipient.
  Recheck client validity, profile exposure, session attempt, and evidence capability immediately before returning text.
  A matching operation whose excerpt has yet to be approved returns `PENDING_REVIEW` only to its submitter.
  Mark known anchors whose rendered content was lost before capture as `RANGE_UNAVAILABLE`.
  Use a generic `UNAVAILABLE` for foreign, revoked, and unknown references.

- [ ] **Run the green gate.**

  Rerun the red command and run `:app:swingAcceptanceTest --tests '*CommandHistoryAcceptanceTest' -Paudatty.sustained.strict=true`.
  Expect the preview, recipient, and original-range checks to pass with no skipped cases.

- [ ] **Commit the evidence slice.**

  Commit the listed files with subject `<ticket> Share bounded terminal command evidence`.

### Task 2 — Stage a guarded proposal in the existing editor

**Files**

- Create `A/McpStagedCommandService.java` for proposal lifecycle and `M/McpStagedCommand.java` for request and result data.
- Modify `A/TerminalControlMcpOperations.java`, `A/AppMcpSessionRegistry.java`, `A/TerminalSessionCoordinator.java`, `A/CommandEditorDialog.java`, and `A/MainWindowFactory.java`.
- Test in `AT/McpStagedCommandServiceTest.java`, `AT/SessionInputWriterTest.java`, and `AC/McpStagedCommandAcceptanceTest.java`.

**Interfaces**

- Add `McpStagedCommand.Request(String sessionId, String command, McpCommandEvidence.Ref evidence)` and `McpStagedCommand.Result(String proposalId, String operationId, Status status, String reasonCode, String guidance)`.
- Support `STAGED`, `SUBMITTED`, `DECLINED`, `STALE`, and `UNAVAILABLE`.
- Add `McpStagedCommandService.stage(Request request, McpClientIdentity client) -> Result`, `read(String proposalId, McpClientIdentity client) -> Result`, and `submit(String proposalId, String reviewedCommand) -> Result`.
- Register `terminal.command.stage` and `terminal.command.stage.status`.
- Add `TerminalSessionCoordinator.captureStagedCommandGuard() -> BooleanSupplier` and an overload `submitEditorText(String text, boolean enter, BooleanSupplier permitted) -> boolean`.
- Retain the existing unguarded editor entry point for existing callers.

- [ ] **Write failing staged-command tests.**

  Stage `printf reviewed` in one session using the authority fixture, then edit the editor text to `printf final`.
  Assert that staging initially writes zero bytes, only local submission can dispatch, and the writer observes only the reviewed payload.
  Parameterize the stale test over changed connection attempt, accepted human prompt input, changed prompt generation, alternate-screen transition, expired grant, and profile revocation.

  ```java
  assertThat(stage.status()).isEqualTo(STAGED);
  assertThat(bytesWrittenBeforeReview).isZero();
  assertThat(stale.reasonCode()).isEqualTo("CONTEXT_DRIFT");
  assertThat(bytesWrittenAfterGuardInvalidation).isZero();
  assertThat(stale.guidance()).isEqualTo(loggedGuidance);
  ```

  Exercise invalidation after enqueue with the existing writer fixture.
  In Swing, switch tabs while the editor is open and verify the reviewed command remains bound to its original target.

- [ ] **Run the red gate.**

  Run `:app:test --tests '*McpStagedCommandServiceTest' --tests '*SessionInputWriterTest'`.
  Expect the missing guarded editor submission API or stale-queue assertion to fail.

- [ ] **Implement staging and guarded submission.**

  Keep one unsubmitted proposal per session attempt for up to the current five-minute grant lifetime.
  Capture a connected, verified attempt and an idle marker from that attempt observed after the last accepted prompt edit.
  Limit proposals to one printable command line of at most 4 KiB UTF-8.
  Invalidate on terminal input, prompt or mode changes, and changes to an observed cwd while allowing edits in the local review editor.
  Show the bound SSH destination and label shell-reported cwd as advisory.
  Combine the session guard and `AppMcpSessionRegistry.controlGuard` and re-evaluate them at enqueue and in the writer.
  Apply the existing paste inspection and bracketed-paste path to the reviewed text.
  Return an operation ID only for the command dispatched through that guarded path and attach it to Task 1's evidence.
  Use `OperationDiagnostics` for stale and declined outcomes without logging payload text.

- [ ] **Run the green gate.**

  Rerun the red command and run `:app:swingAcceptanceTest --tests '*McpStagedCommandAcceptanceTest' -Paudatty.sustained.strict=true`.
  In a disposable session, share one failed command, stage one follow-up, and reveal its reviewed result.
  Record elapsed time to verified next step and copy-paste round trips for both the manual and MCP paths in the local acceptance log.

- [ ] **Commit the guarded editor slice.**

  Commit the listed files with subject `<ticket> Stage reviewed MCP commands in the live session`.

## Milestone 2 — Prototype the dedicated development session

### Task 3 — Run a bounded development workflow with framed events

**Files**

- Create `S/devjob/SshDevJobConnector.java` and `S/devjob/SshDevJobProtocol.java` for verified channel ownership and framing.
- Modify `S/ApacheMinaSshConnectionSetup.java` for the fixed-purpose development channel.
- Create `ssh/src/integrationTest/resources/devjob/runner.py` and accompanying Bash fixture files in that directory.
- Create `A/DevJobService.java`, `A/DevJobMcpOperations.java`, and `M/McpDevJob.java` for policy, operation state, and tool DTOs.
- Modify `A/AudattyModule.java`, `A/AppMcpModule.java`, `A/MainWindowFactory.java`, `ssh/build.gradle`, `doc/components/ssh/probe.md`, and `doc/configuration/options.md`.
- Test in `ST/devjob/SshDevJobProtocolTest.java`, `SI/SshDevJobIntegrationTest.java`, and `AT/DevJobServiceTest.java`.

**Interfaces**

- Add `SshDevJobConnector.open(SshConnectionParameters parameters, String expectedHostFingerprint, BooleanSupplier permitted) -> SshDevJobConnector.Channel`.
- Add `SshDevJobProtocol.Request(int version, String instanceId, String operationId, String kind, String recipeId, String relativeDirectory)`.
- Define `Channel.send(Request request) -> void`, `Channel.read() -> Event`, and `Channel.close() -> void`.
- Define `SshDevJobProtocol.Event(int version, String instanceId, String operationId, long sequence, Kind kind, String text, Integer exitStatus)` with kinds `READY`, `STARTED`, `STDOUT`, `STDERR`, `COMPLETED`, `BLOCKED`, `CANCELLED`, and `DISCONNECTED`.
- Define `McpDevJob.OpenRequest(String sessionId, String relativeDirectory)` and `McpDevJob.Result(String instanceId, String operationId, State state, String reasonCode, McpCommandEvidence.Ref evidence)`.
- Define `McpDevJob.State` values `OPENING`, `READY`, `RUNNING`, `COMPLETED`, `BLOCKED`, `STOPPED`, `OUTCOME_UNKNOWN`, and `UNAVAILABLE`.
- Add `DevJobService.open(OpenRequest request, McpClientIdentity client) -> Result`, `run(String instanceId, String recipeId, McpClientIdentity client) -> Result`, `status(String operationId, McpClientIdentity client) -> Result`, and `stop(String instanceId, McpClientIdentity client) -> Result`.
- Expose those calls as experimental `dev_jobs.open`, `dev_jobs.run`, `dev_jobs.status`, and `dev_jobs.stop` on the explicitly enabled development fixture.
- Expose the current target, operation state, and a local Stop control in the app.

- [ ] **Write failing framing, authority, and history tests.**

  In the disposable direct SSH fixture, initialize human Bash history with `human-before` and run the short test recipe under a sibling job instance.
  Repeat privilege/revocation tests with the existing profile authority fixture.
  Have recipe stdout contain an apparent completion record and close the channel after the real `STARTED` event.

  ```java
  assertThat(fakeCompletionRead.kind()).isEqualTo(STDOUT);
  assertThat(resultAfterDisconnect.state()).isEqualTo(OUTCOME_UNKNOWN);
  assertThat(resultAfterDisconnect.operationId()).isEqualTo(started.operationId());
  assertThat(startRequestsForOperation).isEqualTo(1);
  assertThat(humanHistory).contains("human-before", "human-after").doesNotContain("agent-fixture");
  assertThat(statusFromUnapprovedProfile.reasonCode()).isEqualTo("CAPABILITY_DENIED");
  ```

  Assert that a verified job's second recipe sees the accepted working directory, stdout and stderr remain distinct, and a directory escape or changed host key prevents launch.
  Check Stop before start and during execution separately, including closure without a supervisor acknowledgement.

- [ ] **Run the red gate.**

  Run `:ssh:test --tests '*SshDevJobProtocolTest' :app:test --tests '*DevJobServiceTest'`.
  Expect the missing job and protocol APIs to fail compilation.

- [ ] **Implement the fixture channel and bounded job service.**

  Launch a fixed fixture supervisor via the existing verified no-PTY SSH setup and pin it to the selected live direct profile binding.
  Gate the prototype with the local system property `audatty.devjob.fixtureProfileId` and require an exact match to the current grant's saved profile.
  Ship its Python standard-library runner in the disposable fixture during this prototype.
  Require a version-1 initialization exchange, a maximum 64 KiB UTF-8 JSON frame with a four-byte big-endian length, and monotonically increasing sequence numbers per instance.
  The supervisor emits lifecycle records and frames its child pipes as data.
  Bound retained stdout and stderr to 32 KiB each and enable one running operation per instance.
  Keep recipe IDs limited to `fixture-prepare` and `fixture-test`, using explicit argv and an allowlisted development workspace.
  Define persistent state as canonical cwd below that workspace and explicit fixture environment values.
  Start Bash non-interactively with a controlled startup environment and an agent-private, task-local history location.
  Track metadata in AudaTTY's task timeline and keep host logging active.
  An exit status requires a valid completion record; a missing record after submission yields `OUTCOME_UNKNOWN`.
  A local stop requests cancellation and closes the channel after acknowledgement or a one-second deadline.
  When the deadline elapses before confirmation, report `OUTCOME_UNKNOWN` for an already-started operation.
  Use the same command evidence service for deliberate sharing of a bounded recipe excerpt.

- [ ] **Run the green gate.**

  Rerun the red command and run `:ssh:devJobIntegrationTest --tests '*SshDevJobIntegrationTest'` using the disposable SSH fixture.
  Register that Gradle test task against the existing integration source set and make the fixture cases required.
  Verify one short prepare/test workflow while continuing to type in the original tab.
  Require the history, verified binding, protocol and disconnect cases to pass before proceeding.

- [ ] **Commit the prototype.**

  Commit the listed files with subject `<ticket> Prototype a dedicated MCP development session`.
  Enable broader shell support, interactive takeover, or off-fixture deployment through a separate follow-up decision.

## Milestone 3 — Add attention and comparison

### Task 4 — Return blocker-aware waits and recoverable watches

**Files**

- Create `A/McpWatchService.java`, `A/WatchMcpOperations.java`, and `M/McpWatch.java`.
- Modify `A/AppMcpModule.java`, `A/TerminalSessionCoordinator.java`, `A/CommandNavigationDialog.java`, `A/DevJobService.java`, and `doc/components/mcp/server.md`.
- Test in `AT/McpWatchServiceTest.java` and `AC/CommandHistoryAcceptanceTest.java`.

**Interfaces**

- Add `McpWatch.Event(long cursor, String operationId, Kind kind, Instant observedAt, String source, String confidence, McpCommandEvidence.Ref evidence)` and `McpWatch.Page(String watchId, List<Event> events, long nextCursor, boolean gap, Event terminalEvent, String reasonCode)`.
- Add `McpWatchService.start(String sessionId, String operationId, McpClientIdentity client) -> String`, `read(String watchId, long afterCursor, McpClientIdentity client) -> Page`, and `waitFor(String watchId, long afterCursor, Duration timeout, McpClientIdentity client) -> Page`.
- Add `McpWatchService.register(String sessionId, String operationId, Predicate<McpClientIdentity> canObserve) -> void` and `publish(String sessionId, Event event) -> void` for app-owned event sources.
- Register `terminal.watch.start`, `terminal.watch.read`, and `terminal.watch.wait`.
- Use a stable app operation ID for an observed human command from its ordered start marker onward and reuse it at completion.
- Include event kinds `COMPLETED`, `OPERATOR_ATTENTION`, `DISCONNECTED`, and `EXPIRED`.

- [ ] **Write failing watch tests.**

  With a fake clock, start a watch on a shared human command and on a dedicated job.
  Observe a transition into alternate screen during the correlated shared command and a real supervisor `BLOCKED` event on the job.
  Verify low-confidence operator attention for the first and source-backed evidence for the second.

  ```java
  assertThat(alternateScreenEvent.kind()).isEqualTo(OPERATOR_ATTENTION);
  assertThat(alternateScreenEvent.confidence()).isEqualTo("LOW");
  assertThat(overrun.gap()).isTrue();
  assertThat(overrun.terminalEvent().kind()).isEqualTo(COMPLETED);
  assertThat(overrun.nextCursor()).isEqualTo(lastReturnedCursor);
  ```

  Assert that revoked clients, unrelated terminal traffic, and stale connection instances receive no event content.
  In Swing, attach a watch to a command the engineer started and reveal the linked completed block.

- [ ] **Run the red gate.**

  Run `:app:test --tests '*McpWatchServiceTest'` and expect the missing watch API to fail compilation.

- [ ] **Implement bounded delivery.**

  Use the existing marker and alternate-screen state for shared tabs and structured job events for the dedicated channel.
  Register an agent operation as visible to its current authorized submitter and register a human operation through an explicit local share with the current eligible recipient.
  Keep the source's connection-attempt and permission check in `canObserve` so it applies before start, replay, and delivery.
  Limit watches to 32 active across the app, 64 events retained per watch, 32 per read, a 10-minute lifetime, and a maximum five-second wait.
  Keep the terminal event available within that lifetime when a cursor gap occurs.
  Apply the relevant observation scope on start and again on delivery.
  Emit an evidence reference when a result has one and keep incomplete evidence explicit.
  Use bounded cursor reads as the baseline so MCP clients can recover missed events.
  Defer optional resource subscriptions until a client needs push delivery.

- [ ] **Run the green gate.**

  Rerun the red command and run `:app:swingAcceptanceTest --tests '*CommandHistoryAcceptanceTest' -Paudatty.sustained.strict=true`.
  Verify that the watch attaches to an existing human command and the event links to its evidence.

- [ ] **Commit the watch slice.**

  Commit the listed files with subject `<ticket> Watch shared commands and dedicated jobs`.

### Task 5 — Compare a named probe on two chosen profiles

**Files**

- Modify `A/ProbeMcpOperations.java` to reuse the single-target authorization and execution path.
- Create `A/McpProbeCompareService.java` and `M/McpProbeComparison.java` for matching typed fields.
- Update `doc/components/ssh/probe.md`.
- Test in `AT/ProbeMcpOperationsTest.java` and `AT/McpProbeCompareServiceTest.java`.

**Interfaces**

- Add `McpProbeComparison.Request(String leftProfileId, String rightProfileId, String probeId)`.
- Add `McpProbeComparison.Observation(String profileId, String operationId, Instant observedAt, String source, String status, String reasonCode)`.
- Add `McpProbeComparison.Result(String status, Observation left, Observation right, List<FieldDiff> fields)` and `FieldDiff(String key, String leftValue, String rightValue)`.
- Add `McpProbeCompareService.compare(Request request, McpClientIdentity client) -> Result` and expose `probes.compare`.
- Give the comparison service the same authorized single-probe runner as `probes.run` and retain each result under its own client-scoped operation ID.
- Use the existing `kernel-version` probe and its `version` field for the first acceptance case.
- Return `COMPARED`, `INCOMPARABLE`, or `UNAVAILABLE` and mark provenance `SSH_NO_PTY_PROBE`.

- [ ] **Write failing paired-probe tests.**

  Use a fixed clock and injected executor to return known versions from two profiles.
  Parameterize timeout, parse failure, and permission revocation between the two calls.

  ```java
  assertThat(compared.fields()).containsExactly(new FieldDiff("version", "6.6.1", "6.6.2"));
  assertThat(compared.left().source()).isEqualTo("SSH_NO_PTY_PROBE");
  assertThat(invalidRightResult.status()).isEqualTo("INCOMPARABLE");
  assertThat(invalidRightResult.fields()).isEmpty();
  assertThat(callsAfterRevocation).containsExactly(leftProfileId);
  ```

  Assert that the same profile supplied twice, an invisible target, and an unknown probe trigger zero SSH launches.

- [ ] **Run the red gate.**

  Run `:app:test --tests '*ProbeMcpOperationsTest' --tests '*McpProbeCompareServiceTest'` and expect the missing comparison API to fail compilation.

- [ ] **Implement comparison.**

  Refactor the current facade once so one-shot and paired execution use the same catalog lookup, profile resolution, authorization, and bounded redacted result projection.
  Resolve both distinct targets before launch and recheck each target immediately before starting its probe.
  Use sequential execution for this slice and return only changed fields from comparable results with matching probe IDs and schemas.
  Preserve a reason and timestamps for the individual observations, and never equate absence of a field with an empty value.

- [ ] **Run the green gate.**

  Rerun the red command.
  Expect paired version comparison, unchanged-field omission, and unauthorized, timeout and parse cases to pass.

- [ ] **Commit the comparison slice.**

  Commit the listed files with subject `<ticket> Compare typed probe results on two profiles`.

## Milestone 4 — Shape evidence and hand work back

### Task 6 — Preview a reviewed handoff with bounded evidence

**Files**

- Create `A/McpEvidenceReducer.java`, `A/IncidentHandoffService.java`, and `M/McpIncidentHandoff.java`.
- Modify `A/TerminalControlMcpOperations.java`, `A/ProbeMcpOperations.java`, `A/CommandNavigationDialog.java`, `A/MainWindowFactory.java`, and `doc/components/mcp/server.md`.
- Reuse `A/TerminalCaptureDialog.java` and the existing reviewed save pattern where applicable.
- Test in `AT/McpEvidenceReducerTest.java`, `AT/IncidentHandoffServiceTest.java), and `AC/IncidentHandoffAcceptanceTest.java`.

**Interfaces**

- Add `McpEvidenceReducer.collapseAdjacentLines(String approvedText) -> List<CountedLine>` and `CountedLine(String text, int occurrences)`.
- Add `McpIncidentHandoff.Request(String sessionId, List<McpCommandEvidence.Ref> commandRefs, List<String> probeOperationIds, String note)` and `McpIncidentHandoff.Receipt(String handoffId, String status, String reasonCode, String guidance)`.
- Add `IncidentHandoffService.draft(Request request, McpClientIdentity client) -> Receipt` and `review(String handoffId) -> ReviewModel` for the local operator.
- Reuse `McpCommandEvidenceService.read(Ref ref, McpClientIdentity client)` and expose `ProbeMcpOperations.readRetainedObservation(String operationId, McpClientIdentity client) -> Optional<ProbeEvidence>` for draft resolution.
- Define `ProbeEvidence(McpProbeComparison.Observation observation, Map<String, String> fields)` in the app facade and populate it from the existing typed projection.
- Register `operator.handoff.draft` as a proposal tool.
- `ReviewModel` returns the note, selected excerpt or typed probe observation, elapsed/observed time, provenance, and a removal action per entry.

- [ ] **Write failing reducer and handoff tests.**

  Approve `ready\nretry\nretry\nready` and create a draft with one command reference and one retained probe observation.
  Revoke the command disclosure before the local preview and assert that it cannot appear in the saved artifact.
  Assert that declining or closing the preview does not write a file.

  ```java
  assertThat(reduced).containsExactly(new CountedLine("ready", 1),
          new CountedLine("retry", 2), new CountedLine("ready", 1));
  assertThat(reviewedArtifact).doesNotContain(revokedExcerpt);
  assertThat(reviewedArtifact).contains("SSH_NO_PTY_PROBE");
  assertThat(filesWrittenAfterDecline).isZero();
  ```

  Assert that text resembling instructions is displayed as literal evidence.
  Verify that an operator can remove an individual excerpt, select a destination through the local save dialog, and reveal the source where still available.

- [ ] **Run the red gate.**

  Run `:app:test --tests '*McpEvidenceReducerTest' --tests '*IncidentHandoffServiceTest'` and expect the missing reducer or draft API to fail compilation.

- [ ] **Implement shaping and a local review.**

  Collapse only adjacent identical complete lines and retain occurrence counts and the original excerpt's availability state.
  Assemble at most eight items and a 2 KiB UTF-8 note.
  Re-resolve scope and result retention for every item at preview and again at export.
  Keep drafts in runtime memory and route reviewed export through an explicit local operator action using the existing save convention.
  Ensure audit and application logs include only the IDs, reasons, and safe metadata.
  Keep optional screen deltas, grant budgets, runbook drafting, canaries, reviewed file changes, tunnels, and mediated credential input as workflow-triggered follow-ups under their owning roadmap items.
  Treat shell-command classification as advisory and retain typed denial reason and recovery text in both user-facing responses and logs.

- [ ] **Run the green and cumulative gates.**

  Rerun the red command and run `:app:swingAcceptanceTest --tests '*IncidentHandoffAcceptanceTest' -Paudatty.sustained.strict=true`.
  Run `test`, the strict Swing acceptance suite, and the required disposable development-job SSH fixture.
  Require an engineer-visible handoff containing one shared-tab finding and one typed probe result, with exact references and an export chosen in the UI.

- [ ] **Commit the handoff slice.**

  Commit the listed files with subject `<ticket> Preview reviewed MCP incident evidence`.
