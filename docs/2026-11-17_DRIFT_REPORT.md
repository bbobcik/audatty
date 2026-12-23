# MCP capability drift report

Audit date 2026-11-17.
Source baseline `main` at `3d823dc` plus the working-tree changes present during review.
The tool inventory comes from the app's registered MCP contributions and the server dispatch source.
This is a source review of the current checkout.
The unit, strict Swing, and disposable SSH run from the MCP merge at `055c646` is historical evidence for that revision.
Current working-tree changes to SFTP, forwarding, and approval UI were inspected where relevant and were not independently run for this report.

## AudaTTY MCP capabilities for engineers

[Proposal](audatty-mcp-agent-capabilities-synthesis.md)

- **The guarded shared-tab loop applies to staged commands and paste, with a separate path for direct input.** Direct `terminal.command.run` can enqueue text without paste review and can still send when an idle prompt cannot be established.
  `terminal.text.send` also dispatches raw text under a valid grant.
  The production paste policy is consulted through the paste path, so it cannot enforce an environment-wide staging rule by itself. [Session coordinator](../app/src/main/java/cz/auderis/audatty/app/TerminalSessionCoordinator.java#L1447) · [Execution context](../app/src/main/java/cz/auderis/audatty/app/ExecutionContext.java)
- **Evidence is deliberately narrower than a command result stream.** Sharing requires an operator-selected OSC 133 command block and an exact excerpt review for the current recipient.
  Evidence is unavailable after a reconnect in the same tab or after sensitive input has marked the terminal.
  The app does not expose a reviewed arbitrary selection over MCP.
  A caller can receive `PENDING_REVIEW` for a submitted command without a usable completion anchor. [Command History](../app/src/main/java/cz/auderis/audatty/app/CommandNavigationDialog.java#L194) · [Eligibility and anchors](../app/src/main/java/cz/auderis/audatty/app/TerminalSessionCoordinator.java#L544) · [Evidence lookup](../app/src/main/java/cz/auderis/audatty/app/mcp/AppMcpSessionRegistry.java#L126)
- **The independent shell remains a fixture.** One JVM property selects a saved Development profile, and launch requires a verified direct session and its current grant.
  The only recipes and the Bash startup environment live under disposable integration-test resources.
  There is no general profile-managed recipe catalog or operator takeover of that shell.
  The working directory is chosen at startup and reused.
  Each recipe runs in a fresh Bash process, so arbitrary shell state does not carry across calls. [Target gate](../app/src/main/java/cz/auderis/audatty/app/mcp/AppMcpSessionRegistry.java#L73) · [Fixture launcher](../ssh/src/main/java/cz/auderis/audatty/ssh/devjob/SshDevJobConnector.java) · [Supervisor](../ssh/src/integrationTest/resources/devjob/runner.py#L49)
- **A watch's reason for operator attention is limited.** The shared tab emits a low-confidence alternate-screen event.
  The dedicated path recognizes a protocol `BLOCKED` event, while the shipped fixture emits no such event.
  A wait has cursor recovery while its watch remains current, with no reconnect-persistent job handle or push delivery. [Watch tools](../app/src/main/java/cz/auderis/audatty/app/mcp/WatchMcpOperations.java) · [Session coordinator](../app/src/main/java/cz/auderis/audatty/app/TerminalSessionCoordinator.java) · [Development job events](../app/src/main/java/cz/auderis/audatty/app/DevJobService.java#L174)
- **The handoff is an export draft.** It does not release control, pin a note to the session, or send an operator decision back to the agent.
  The evidence includes operation IDs, but the handoff review does not provide navigation from an item to the source command block. [Handoff service](../app/src/main/java/cz/auderis/audatty/app/IncidentHandoffService.java#L77) · [Review dialog](../app/src/main/java/cz/auderis/audatty/app/IncidentEvidenceDialog.java#L87)

## AudaTTY MCP novel agent capabilities

[Original brainstorm](AudaTTY%20MCP%20novel%20agent%20capabilities.md)

- **A1–A5, observation.** No output modes, total byte count, or automatic masking in the MCP excerpt review.
  There is no screen-delta reader, app/prompt identification, transient shell-integration tool, or cached host facts MCP resource.
  Command boundaries and shell context remain advisory. [Terminal tools](../app/src/main/java/cz/auderis/audatty/app/mcp/TerminalControlMcpOperations.java) · [Evidence data](../mcp/api/src/main/java/cz/auderis/audatty/mcp/api/McpCommandEvidence.java) · [Fixed catalog](../ssh/src/main/java/cz/auderis/audatty/ssh/probe/StandardProbeCatalog.java)
- **B1–B6, operator controls.** The app-local staging editor is the intentional alternative to writing unsubmitted text into the remote prompt.
  Direct execution has no expected-effect declaration or caller-provided user, cwd, Git, or Kubernetes preconditions.
  Grants have one current terminal controller across the registry, a five-minute lifetime, and coarse profile presets.
  Per-operation budgets, away-mode downgrade, and a dedicated emergency-stop shortcut are absent.
  Help already provides a manual Reset AI Access action that clears approvals and grants.
  The newer window and taskbar attention surface is for authorization prompts.
  There is no MCP-mediated sudo or credential release. [Staged command contract](../app/src/main/java/cz/auderis/audatty/app/mcp/TerminalControlMcpOperations.java#L45) · [Grant state](../app/src/main/java/cz/auderis/audatty/app/mcp/AppMcpSessionRegistry.java#L168) · [Approval attention](../app/src/main/java/cz/auderis/audatty/app/McpApprovalAttention.java)
- **B7–B8 and C1–C6, broader operations.** No MCP runbook-only policy, parameterized runbook or file editing endpoints, canary fleet execution or result clustering, or nested shell destination model.
  Cross-host comparison covers two named probe executions, with file/command comparisons and earlier observations outside that interface.
  Dedicated jobs use the fixed fixture rather than a generic sibling terminal, a detached job supervisor, or a human takeover path.
  The incident draft is narrower than operator questions and bidirectional handoff. [App contributions](../app/src/main/java/cz/auderis/audatty/app/mcp/AppMcpModule.java) · [Probe comparison](../app/src/main/java/cz/auderis/audatty/app/mcp/ProbeMcpOperations.java#L129)
- **D1–D6, observability.** The protocol dispatch lacks subscription and elicitation handlers.
  Adjacent-line folding applies during incident export, while normal result reads have no shaping metrics.
  There is no structured per-operation audit timeline or MCP audit reader, no transcript-to-runbook draft, and no grant-owned tunnel endpoint.
  Typed denial codes are unevenly accompanied by the same recovery text in the API, UI, and logs. [Protocol dispatch](../mcp/server/src/main/java/cz/auderis/audatty/mcp/server/DefaultMcpProtocolService.java#L98) · [Evidence reducer](../app/src/main/java/cz/auderis/audatty/app/mcp/McpEvidenceReducer.java) · [Development denial result](../mcp/api/src/main/java/cz/auderis/audatty/mcp/api/McpDevJob.java)

## AudaTTY MCP Agent Workflows Implementation Plan

[Implementation plan](superpowers/plans/2026-11-16-audatty-mcp-agent-workflows.md)

- **Tasks 1–2:** The stage wire request has no previous-evidence reference, even though the app request record names one.
  A wire caller cannot make the originating evidence part of the proposed action.
  The repository supplies fixture acceptance tests rather than the planned manual-versus-MCP time and copy-paste comparison. [Stage tool](../app/src/main/java/cz/auderis/audatty/app/mcp/TerminalControlMcpOperations.java#L45) · [Request record](../mcp/api/src/main/java/cz/auderis/audatty/mcp/api/McpStagedCommand.java) · [Swing test](../app/src/acceptanceTest/java/cz/auderis/audatty/app/McpStagedCommandAcceptanceTest.java)
- **Task 3:** The plan's separate 32 KiB stream limits differ from the current 8 KiB stream buffers and combined 8 KiB preview.
  The approval call sets `truncated=false` even when data was clipped.
  The numeric exit status is absent from `dev_jobs.status` and reaches the agent only through approved evidence.
  Status and watch reads require the active parent-session grant, so losing that authority can also hide the terminal outcome the user would need for recovery. [Development service](../app/src/main/java/cz/auderis/audatty/app/DevJobService.java#L91) · [Result contract](../mcp/api/src/main/java/cz/auderis/audatty/mcp/api/McpDevJob.java)
- **Task 4:** The event contract has no explicit expiry event.
  A client learns that the watch is unavailable, which also covers other conditions.
  A completion reference can point to evidence still pending local review.
  The fixed runner has neither a demonstrable blocker scenario nor a resume transition from `BLOCKED` back to normal completion. [Watch contract](../mcp/api/src/main/java/cz/auderis/audatty/mcp/api/McpWatch.java) · [Watch retention](../app/src/main/java/cz/auderis/audatty/app/mcp/McpWatchService.java) · [Development state transitions](../app/src/main/java/cz/auderis/audatty/app/DevJobService.java#L174)
- **Tasks 5–6:** Two compatible successful typed observations can be diffed, but a valid negative service observation can be marked `FAILED` by its nonzero exit status and rejected as incomparable even though it has a parsed state.
  The agent handoff wire shape uses same-session command operation IDs and later resolves them under the caller's authority.
  Command items use time of review sampling, while probe items retain time of observation. [Comparator](../app/src/main/java/cz/auderis/audatty/app/mcp/McpProbeCompareService.java#L15) · [Probe status mapping](../ssh/src/main/java/cz/auderis/audatty/ssh/probe/ApacheMinaSshProbeExecutor.java#L112) · [Handoff item construction](../app/src/main/java/cz/auderis/audatty/app/IncidentHandoffService.java#L77)

## Audatty development roadmap

[Roadmap](../doc/roadmap.md)

- **M2, A08, and B21:** The standard for a common policy boundary still differs from the direct command/text inputs.
  The command wait checks session visibility and a caller-supplied operation ID, without checking issuing principal in the wait method.
  The advertised cancel tool takes a session request and returns `NO_ACTIVE_WAIT` for any visible session, with no cancellation of a wait.
  Dedicated and staged paths have different receipt and recovery semantics. [Direct input](../app/src/main/java/cz/auderis/audatty/app/TerminalSessionCoordinator.java#L1450) · [Wait](../app/src/main/java/cz/auderis/audatty/app/mcp/AppMcpSessionRegistry.java#L495) · [Cancel](../app/src/main/java/cz/auderis/audatty/app/mcp/TerminalControlMcpOperations.java#L267)
- **A10, B15, and B21:** Desktop SFTP and forwarding have progressed since the MCP merge.
  The MCP registry still has no SFTP or forwarding contribution.
  The recent SFTP copy work and the current forwarding and taskbar changes are evidence of app-side prerequisites, with no independent runtime qualification of these current edits in this audit. [Desktop SFTP entry](../README.md#current-behavior) · [SFTP facade](../ssh/src/main/java/cz/auderis/audatty/ssh/SftpTransferService.java) · [MCP registry](../app/src/main/java/cz/auderis/audatty/app/mcp/AppMcpModule.java)
- **B14 and B16–B18:** A bounded watch serves one operation at a time.
  The standalone MCP probe store lacks the desktop's previous-observation comparison, and its fixed catalog does not provide an extensible typed service/config/version comparison contract.
  The desktop canary flow is for catalog probes.
  The general reviewed procedure model and its use for other operations are still absent from MCP. [Desktop probe history](../app/src/main/java/cz/auderis/audatty/app/HumanProbeDialog.java#L39) · [Desktop canary](../app/src/main/java/cz/auderis/audatty/app/CanaryProbeDialog.java) · [MCP probes](../app/src/main/java/cz/auderis/audatty/app/mcp/ProbeMcpOperations.java)
- **B22:** The desktop incident evidence composer offers connection and diagnostic captures.
  The agent draft accepts only shared command and retained probe references plus a note.
  Its review and export do not provide the separate structured agent audit and hand-back record envisaged by the proposal. [Desktop evidence choices](../app/src/main/java/cz/auderis/audatty/app/IncidentEvidenceDialog.java#L47) · [Agent draft](../app/src/main/java/cz/auderis/audatty/app/mcp/IncidentHandoffMcpOperations.java)

## Audatty roadmap implementation plan

[Roadmap work packages](../doc/roadmap-implementation-plan.md)

- **P05a/P05b and P29:** The common authority and operation facade described there is still split by ingress path.
  The first-preview evidence should exercise cross-client operation handles, stage-only enforcement across all terminal input tools, and accurate wait cancellation through the actual MCP transport.
  Acceptance from the merge alone does not qualify subsequent working-tree changes.
- **P20/P23 and P24:** Desktop operation growth has yet to produce gated MCP file or forward handles.
  Desktop and MCP comparisons run against different retention and presentation models.
  A shared typed observation contract should precede additional comparison entry points.
- **P25/P26 and P30:** The reviewed catalog probe canary and the incident export cover narrower contracts than the proposed procedure execution and cross-operation handoff.
  The agent still needs a typed receipt of review disposition, with original observation timestamps.

## README.md and MCP capability coverage

[Root MCP documentation](../DEVELOPMENT.md#mcp-endpoint) · [Component documentation](../doc/components/mcp/server.md) · [Coverage implementation](../app/src/main/java/cz/auderis/audatty/app/mcp/AppMcpCapabilityCoverageSource.java#L18)

- The root README omits the evidence, staged follow-up, paired probe, watch, handoff, and development fixture tools.
  Its raw-content sentence needs to distinguish operator-reviewed excerpts from blanket screen or scrollback access.
- The static capability coverage entry links saved profiles to `connections.profiles.list`, while the registered name is `connectionManager.profiles.list`.
  Its terminal and probe lists omit the newer tools, and lifecycle and grant coverage are labeled `READ_ONLY`.
  The component notes cover more than the machine-readable catalog.

## Proposed implementation order

1. **Close P05b/P29 authority and diagnostic gaps.** Extract one app input policy and apply it at both review and writer dispatch.
   Add a server-enforced staged-only profile mode if adopted, with tests covering every text, paste, key and command path.
   Scope each operation handle to its issuer and attempt.
   Make wait cancellation real or retire the misleading tool.
   Require zero queued writes after rejection, revocation, or target change.
   Ship accurate capability metadata and matching safe recovery guidance in this slice.
2. **Make shared-tab triage reliable through ordinary interruptions.** Open fresh evidence scope after a reconnect only when capture starts in a new, verified screen epoch.
   Keep old output inaccessible.
   Carry original timestamps and an explicit unavailable reason through the watch-to-evidence-to-handoff flow.
   Use one disposable SSH scenario that runs through actual MCP calls, includes two principals, and covers denial, eviction, and disconnect.
   Keep cursor recovery as the baseline and revisit push when a target client has demonstrated demand.
3. **Finish the typed diagnostic comparison contract.** Start with active versus inactive SSH service, where the inactive state is meaningful evidence even with a nonzero exit status.
   Represent observed negative states separately from transport failure and unknowns.
   Then add explicit comparison with a retained observation and qualify one version/config check before broadening the catalog.
   Reuse this contract in desktop, MCP, and handoff.
4. **Qualify one development recipe before expanding the runner.** Report exit code, stream truncation, and unknown outcomes consistently.
   Give a previously authorized client bounded recovery metadata separately from live execution authority.
   Version and qualify the runner against an explicitly selected development target.
   Keep Bash history separate and verify startup failure, blocked or unsupported input, disconnect, and cancellation.
   Capture an actual operator comparison before claiming time savings.
5. **Expose one narrow, verified desktop capability at a time.** Choose a read-only SFTP status or named-forward inventory slice once the human workflow's identity and cleanup gates pass.
   Follow with a single reviewed, typed procedure on explicitly selected targets when P25 has an operation contract.
   Keep wider file mutation, forwarding, fleet actions, and credential release under their existing qualification gates.
