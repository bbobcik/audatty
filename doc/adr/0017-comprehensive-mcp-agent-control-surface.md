# ADR 0017: Comprehensive MCP Agent Control Surface

## Status

Accepted.

## Date

2026-05-29

## Context

ADR 0006 deliberately made the initial MCP subsystem read-only.
It exposed application status, capability coverage, MCP-enabled saved servers, and active-session summaries.
That surface is useful for discovery, but it does not satisfy the primary AI-assisted DevOps story from ADR 0006.

The intended product direction is that an authorized agent can help operate approved SSH sessions.
This requires more than reading static metadata.
The agent needs enough context to choose the right session and understand whether a shell is idle.
It also needs to send bounded terminal input.
It also needs to wait for observable results and recover when connection or terminal state is unhealthy.

ADR 0013 established the semantic session model as the correct foundation for MCP growth.
MCP must consume semantic snapshots and policy decisions.
It must not scrape Swing components or serialize terminal internals.
ADR 0015 established sensitive-input, connection-health, terminal-health, and probe foundations.
Those foundations are the right inputs for an agent-facing control plane.
ADR 0018 defers native TMUX integration so MCP control completion through probes can proceed without pane-aware session
semantics.

Terminal control is security-sensitive.
An MCP client can cause remote side effects, reveal terminal contents, and request sensitive input.
It can also make local network access available.
The control surface must therefore be explicit, auditable, capability-gated, and bounded.
Host-key verification remains non-negotiable.
MCP must never become a path that bypasses SSH security policy, saved-profile policy, or paste inspection.
It must not bypass sensitive-input boundaries.
It must also preserve terminal feature policy.

## Decision

Adopt a comprehensive MCP roadmap that grows from read-only context into an explicit agent control plane.
The roadmap is accepted as a product and architecture direction.
Individual high-risk tools still require implementation-level review before they are enabled.

The MCP control plane will be organized around capability classes.
Each class has separate authorization, policy, logging, redaction, and test expectations.
Profile-level `mcpAccessEnabled` remains the first exposure gate.
Control-plane work will add finer-grained profile or session permissions before mutating tools are enabled.

The MCP server must remain independent from Swing rendering, SSH implementation classes, and terminal core internals.
MCP tools call application-level service facades.
Those facades consult session semantic snapshots, connection-health state, terminal-health state, and policy services.
Control tools send actions through the same application paths used by normal UI features where practical.
They must not open parallel shortcuts around paste inspection, sensitive-input handling, or host-key verification.
They must not bypass lifecycle policy.

Terminal control must use a session-scoped control grant.
Only one MCP controller may hold the active terminal-control grant for a session at a time.
The grant has a short lifetime, a visible operator status, and an audit identity.
Read-only MCP clients may still inspect permitted resources while another client holds the control grant.

Every mutating MCP call must produce an audit event and at least one log message.
Logs and audit records must include operation kind, outcome, session ID, and saved-profile ID.
They should include MCP client identity where available.
They must also include non-sensitive reason codes.
They must not include passwords, passphrases, private key contents, access tokens, or raw secret input.
They must not include clipboard payloads.
They must not include unbounded terminal output.

## Capability Classes

### Read Context

Read-context capabilities return bounded DTOs derived from application state.
They are the safest and should be adopted first.

High-value read-context resources:

- Application and MCP runtime status.
- MCP capability coverage.
- MCP-enabled saved-server summaries.
- Active-session summaries.
- Saved-profile policy summaries without credentials or private key paths.
- Session semantic snapshots.
- Connection diagnostics and step timeline.
- Terminal health summaries.
- Internal diagnostics log snapshots with redaction and level filtering.
- Presentation status.
- SFTP activity summaries without file contents.
- Port-forwarding runtime summaries.

The most important new read resource is the session semantic snapshot.
It should expose connection state, selected state, terminal size, alternate-screen state, and shell state.
It should also expose current directory.
It should expose current-directory provenance, terminal feature state, risk metadata, and recent policy decisions.
It should also expose recent local actions.
Fields that are inferred or remote-provided must include source, confidence, and freshness where available.

Raw terminal screen, scrollback, and command output are not ordinary read context.
They need a separate terminal-observation permission because they may contain secrets.

### Session Lifecycle Control

Session lifecycle tools let an agent operate saved profiles without directly knowing SSH internals.
They are high value because an agent often needs to open a known host.
An agent also needs to reconnect after failure or close a completed session.
They also let an agent wait until a shell is ready.

Candidate tools:

- `sessions.open`
- `sessions.close`
- `sessions.reconnect`
- `sessions.wait_for_state`
- `sessions.select`
- `sessions.control_grant.request`
- `sessions.control_grant.release`

Opening a session is allowed only for MCP-enabled saved profiles.
The tool must use normal saved-profile connection behavior and must not bypass host-key verification.
Password or passphrase prompts remain operator-mediated.
A later credential-store ADR may accept a safe stored-secret backend.

Closing or reconnecting a session may interrupt remote work.
These tools should require a control grant or an explicit operator confirmation policy.

### Terminal Observation

Terminal observation gives an agent enough feedback to reason about what happened after input.
It is high value, but it is privacy-sensitive.

Candidate resources and tools:

- `audatty://sessions/{sessionId}/screen`
- `audatty://sessions/{sessionId}/transcript/recent`
- `terminal.screen.read`
- `terminal.transcript.read_recent`

The preferred first observation surface is semantic transcript metadata, not raw scrollback.
The first transcript model should use OSC 133, OSC 7, local input boundaries, exit status, and output ranges.
It should expose command lifecycle, timing, cwd, exit status, and redaction flags first.
Raw command text and raw output require a later permission boundary.

Raw screen snapshots may be needed for agents that work with full-screen programs.
If implemented, screen snapshots must be bounded to the visible viewport.
They must be explicitly permission-gated and marked as potentially sensitive.
Bulk scrollback export remains deferred.

### Terminal Input Control

Terminal input control is the central active MCP feature.
It lets an agent type text, send keys, paste bounded content, or run a command in the interactive shell.

Candidate tools:

- `terminal.keys.send`
- `terminal.text.send`
- `terminal.paste.send`
- `terminal.command.run`
- `terminal.command.wait`
- `terminal.command.cancel`

All terminal input tools require a session control grant.
They must use the same terminal input path as UI-originated input where practical.
They must preserve bracketed-paste behavior.
They must apply paste inspection to paste-like or command-like text.
They must record redacted local-action metadata in the semantic session model.

`terminal.keys.send` should accept normalized key names rather than raw escape strings.
This lets Audatty encode keys according to the active terminal mode and supported keyboard protocol.
It also lets logs and presentation-mode overlays describe the action without exposing arbitrary payloads.

`terminal.command.run` should initially mean "type this command into the interactive terminal and submit it".
It should not use a separate SSH exec channel.
That would observe a different process environment than the operator's shell.
No-PTY exec remains the right foundation for structured probes from ADR 0015.

Command-run completion must be best-effort.
When OSC 133 is available, the tool can wait for command lifecycle markers and exit status.
When OSC 133 is unavailable, it may fall back to prompt-idle heuristics with lower confidence.
The result must report the confidence and reason, not pretend exact knowledge.

### Sensitive Input

Sensitive input needs a special boundary because the agent should not receive stored secrets.

Candidate tool:

- `sensitive_input.request_send`

The agent may request that Audatty send a named or described sensitive value into a controlled session.
Audatty must resolve and send the secret through an operator-mediated or future credential-store-mediated flow.
The MCP client receives only redacted result metadata.
Examples include accepted, rejected, sent character count, line count, and audit ID.

MCP must not return stored passwords, passphrases, private key contents, access tokens, or credential-store values.
This remains true even for authorized clients.

### Connection Diagnostics And Probes

Connection diagnostics are high value because agents need to distinguish DNS, TCP, SSH, and authentication failures.
They also need to distinguish channel failures.
They also need to distinguish PTY failures.
They also need to distinguish shell, terminal, and rendering failures.
This directly supports `SSH-WL-020`.

Candidate resources and tools:

- `audatty://sessions/{sessionId}/connection-diagnostics`
- `audatty://sessions/{sessionId}/terminal-health`
- `diagnostics.connection.read`
- `diagnostics.connection.probe`
- `diagnostics.terminal_health.read`
- `probes.list`
- `probes.run`
- `probes.result.read`

Passive diagnostics should be adopted before active probes.
Passive diagnostics include connection-step state, last successful read/write timestamps, and byte counters.
They include parser warning counters too.
They also include terminal mode state, render-health counters, and reconnect counts.

Active probes should use the no-PTY probe seam from ADR 0015 by default.
They must be explicit user or authorized-tool intent.
They must not inject diagnostic commands into the interactive shell.
A separate terminal-input policy must allow that specific action first.

### SFTP And Remote File Operations

SFTP support is high value for AI-assisted DevOps.
Agents often need to inspect, fetch, or place files while staying attached to the same operational context.
It is also sensitive because file contents and paths may reveal secrets.

Candidate tools:

- `sftp.list`
- `sftp.stat`
- `sftp.download`
- `sftp.upload`
- `sftp.mkdir`
- `sftp.delete`
- `sftp.transfer.cancel`

The first SFTP MCP surface should be metadata-oriented.
It should list directories, stat paths, and report active transfers.
It should start bounded uploads or downloads only through explicit local file handles or approved application paths.
Arbitrary local filesystem access from MCP should not be granted.

Destructive file operations such as delete and overwrite should be deferred.
The policy model must be able to require explicit confirmation or a profile-level permission first.
Remote file content reads need their own size limits, redaction expectations, and audit records.

### Port Forwarding And Network Tools

Port forwarding is useful to agents that need to inspect services reachable only through SSH.
It is also dangerous because it can expose production resources locally.

Candidate tools:

- `forwards.list`
- `forwards.start`
- `forwards.stop`
- `forwards.wait_for_state`

The first MCP forwarding surface should list active and configured forwards.
Starting and stopping forwards should require a control grant or explicit operator confirmation.
The result must include local bind address, local port, remote target summary, and saved-profile ID.
It should include risk metadata where available.

Dynamic forwarding and broad local binds should be treated as higher risk than fixed local forwarding.
They may require a separate permission flag.

### Presentation And Operator Coordination

Presentation status is useful when an agent is assisting a live operator.
The agent can avoid sending visible sensitive input while presentation mode is active, or request a safer display mode.

Candidate resources and tools:

- `audatty://presentation/status`
- `presentation.status.read`
- `presentation.keystroke_mode.set`
- `presentation.pause`
- `presentation.resume`

Presentation control should remain secondary to terminal control.
The presentation window remains inert.
MCP tools must not route input through the presentation window.

### Configuration Mutation

Configuration mutation is valuable but not part of the first comprehensive control surface.
It is too easy for an agent to persist surprising or insecure behavior.

Deferred candidate tools:

- Saved-profile create, update, and delete.
- Application settings update.
- MCP authorization settings update.
- Parser, paste policy, credential policy, and terminal identity mutation.

Read-only policy resources should be implemented first.
Mutation can be reconsidered after control grants, audit records, and operator confirmation UX are proven.

## Adopt Now

The next MCP implementation slice should adopt these capabilities:

- Session semantic snapshot resource.
- Connection diagnostics resource.
- Terminal health resource.
- Internal diagnostics log resource with redaction.
- Presentation status resource.
- Saved-profile policy resource.
- Session lifecycle tools for opening, closing, reconnecting, selecting, and waiting for sessions.
- A session control-grant model.
- Terminal key and text input tools behind the control grant.
- A command-run tool that submits text through the interactive terminal and waits using semantic state.

This slice gives agents a closed loop: discover, connect, observe, act, wait, and diagnose.
It still avoids stored-secret disclosure, arbitrary SFTP file access, tunnel creation, and configuration mutation.
It also avoids bulk terminal history export.

## Defer

Defer these capabilities until later ADRs or implementation reviews:

- Bulk scrollback export.
- Unbounded command-output capture.
- Stored credential retrieval by MCP clients.
- Operator-free stored credential injection.
- Arbitrary local filesystem reads or writes.
- Remote file delete and overwrite through MCP.
- Port-forward start and stop without explicit confirmation.
- Dynamic forwarding control.
- Saved-profile mutation.
- Application setting mutation.
- Host-key policy mutation.
- Any host-key verification bypass.

## Authorization Model

MCP authorization has four layers:

1. Application-level MCP enablement and client authorization.
2. Saved-profile MCP exposure.
3. Capability-class permission.
4. Runtime session control grant for mutating session operations.

The existing `mcpAccessEnabled` flag remains the first profile-level gate.
Before terminal control is enabled, saved profiles need a capability matrix or a profile policy group.
That policy must express allowed MCP control classes.
The initial matrix should distinguish read context, session lifecycle, terminal observation, and terminal input.
It should distinguish sensitive input request as its own class.
It should also distinguish SFTP, forwarding, probes, and configuration mutation.

The control grant is a runtime object.
It identifies the MCP client, session, granted capability classes, start time, expiry time, and operator-visible label.
Only one active terminal-control grant may exist per session.
The grant can be released by the client, revoked by the operator, or expired by timeout.

Tools that affect remote systems must fail closed when the grant is absent, expired, ambiguous, or revoked.
Failure results should be structured and useful to agents.
They should include reason codes such as `MCP_DISABLED`, `PROFILE_NOT_EXPOSED`, and `CAPABILITY_DENIED`.
Other examples are `CONTROL_GRANT_REQUIRED`, `CONTROL_GRANT_HELD_BY_OTHER_CLIENT`, and `SESSION_NOT_CONNECTED`.
`PROMPT_NOT_IDLE` is also a likely reason code.

## Redaction And Audit Requirements

MCP DTOs must be purpose-built and redaction-aware.
Internal domain objects must not be serialized directly.

Every control action must create an audit record.
The audit record should include operation ID, client identity, tool name, session ID, and saved-profile ID.
It should include MCP request ID where available.
It should also include capability class, decision, result, timestamps, and bounded non-sensitive metrics.

Terminal input audit records should log key names, byte counts, line counts, and paste-inspection decision IDs.
They may log redacted previews only if policy allows previews.
They should not log arbitrary text payloads by default.

Sensitive-input audit records must never include the secret value.
They may include source kind, result, character count, line count, and policy decision ID.

Observation audit records should record that terminal contents or transcript data were read.
They should include bounds such as visible viewport, recent command count, or byte limit.

## Tool And Resource Shape

Resource URI examples:

- `audatty://application/status`
- `audatty://capabilities/mcp-coverage`
- `audatty://connection-manager/profiles`
- `audatty://sessions/active`
- `audatty://sessions/{sessionId}/semantic`
- `audatty://sessions/{sessionId}/screen`
- `audatty://sessions/{sessionId}/transcript/recent`
- `audatty://sessions/{sessionId}/connection-diagnostics`
- `audatty://sessions/{sessionId}/terminal-health`
- `audatty://sessions/{sessionId}/sftp/activity`
- `audatty://sessions/{sessionId}/forwards`
- `audatty://presentation/status`
- `audatty://logs/internal`

Tool name examples:

- `sessions.open`
- `sessions.close`
- `sessions.reconnect`
- `sessions.select`
- `sessions.wait_for_state`
- `sessions.control_grant.request`
- `sessions.control_grant.release`
- `terminal.keys.send`
- `terminal.text.send`
- `terminal.paste.send`
- `terminal.command.run`
- `terminal.command.wait`
- `terminal.command.cancel`
- `sensitive_input.request_send`
- `diagnostics.connection.probe`
- `probes.list`
- `probes.run`
- `sftp.list`
- `sftp.stat`
- `sftp.download`
- `sftp.upload`
- `forwards.list`
- `forwards.start`
- `forwards.stop`
- `presentation.keystroke_mode.set`

Tool metadata must use MCP read-only, destructive, idempotent, and open-world hints accurately.
Tools that send terminal input, run probes, open sessions, start transfers, or start forwards affect the outside world.
Those tools must not advertise themselves as read-only.

Long-running actions should return operation IDs.
Agents can then call wait or read-result tools instead of relying on a single blocking request.
This applies to session opening, reconnecting, command waiting, SFTP transfer, probes, and forwarding state changes.

## Architecture Changes

Add a narrow MCP control facade in the app layer.
The facade owns policy checks.
It delegates to existing session, terminal, SFTP, forwarding, diagnostics, and presentation services.

Suggested interfaces:

- `McpSessionControlService`
- `McpTerminalControlService`
- `McpTerminalObservationService`
- `McpControlGrantService`
- `McpDiagnosticsService`
- `McpSftpControlService`
- `McpForwardingControlService`
- `McpPresentationControlService`
- `McpAuditService`

These names are illustrative.
The important boundary is that MCP protocol handlers depend on MCP-facing facades and DTOs.
They must not depend on Swing widgets, SSH session objects, or terminal buffers.

Terminal input tools should call an application terminal-input coordinator.
That coordinator already knows how to deliver input to the selected SSH-backed terminal session.
It should be extended to accept an input origin of `MCP`.
Paste inspection, bracketed-paste wrapping, and special-key display should see this origin.
Semantic local-action recording should see it too.
Logging should see it too.

Terminal observation should prefer semantic snapshots and transcript services.
If a visible-screen snapshot is exposed, it should come from a renderer-independent terminal state snapshot.
It should not come from Swing painting code.

Session lifecycle tools should call the same saved-profile connection coordinator used by the UI.
They should not construct SSH clients directly.
They should preserve host-key verification and normal authentication behavior.

SFTP and forwarding tools should call the existing app-level services introduced by Phase 5.
They should not hold transport-specific objects in MCP request handlers.

## Implementation Roadmap

### Phase MCP-C1: Read Context Expansion

**Semantic snapshot, connection and terminal diagnostics, internal log, and presentation state delivered.** `ActiveSessionMcpOperations` and `DiagnosticsMcpOperations` expose the delivered tools and resources.
The broader saved-profile policy, SFTP activity, and forwarding summaries remain pending.

Add semantic, diagnostics, terminal-health, internal-log, presentation-status, and saved-profile-policy resources.
Add SFTP-activity and forwarding-summary resources.
This phase is read-only and should remain low risk.

### Phase MCP-C2: Control Grants And Session Lifecycle

**Lifecycle and grant enforcement delivered.** `AppMcpLifecycleAuthorityTest` and `AppMcpTerminalControlTest` cover the authorization path.
The operator can reset access globally, while a per-session grant display and revocation control remain pending.

Add capability permissions, the runtime control-grant model, audit records, and session lifecycle tools.
This phase proves operator visibility, grant conflict handling, and lifecycle waiting before terminal input exists.

### Phase MCP-C3: Terminal Input And Command Workflow

**Gated input, inspected paste, reviewed command staging, and bounded waiting delivered.** `AppMcpTerminalControlTest` and `McpStagedCommandAcceptanceTest` cover the delivered paths.
Direct command submission uses the text input path.
Heuristic completion and effective wait cancellation remain pending.

Add key, text, paste, and command-run tools behind the control grant.
Integrate paste inspection, bracketed paste, semantic local-action recording, and terminal-health updates.
Integrate command waiting.

### Phase MCP-C4: Diagnostics And Probe Execution

**Bounded diagnostics and structured probes delivered.** `ProbeMcpOperationsTest` covers the fixed no-PTY probe catalog and results.
The full connection-stage projection and dedicated connection-probe operation remain pending.

Add active connection diagnostics and structured probes.
Use no-PTY exec by default.
Expose result summaries and parsed fields before exposing raw output.

### Phase MCP-C5: SFTP And Forwarding Control

Add bounded SFTP metadata and transfer tools.
Add forwarding start and stop tools after explicit policy and confirmation UX are ready.

### Phase MCP-C6: Sensitive Input Requests

Add operator-mediated sensitive input requests.
This phase can later integrate an operating-system credential store if a separate credential ADR accepts one.

### Phase MCP-C7: Configuration Mutation Review

Reconsider saved-profile and application-settings mutation only after earlier control phases have proven authorization.
Those phases must also prove redaction, audit, and operator UX.

## Validation Plan

Automated validation should cover:

- Capability permission checks for every MCP capability class.
- [x] Profile-level MCP exposure gates.
- [x] Control-grant request, expiry, conflict, release, and revocation behavior.
- Session lifecycle success, failure, timeout, and unauthorized cases.
- [x] Terminal input denial without a grant.
- [x] Terminal input through the normal application input path when a grant is present.
- Paste inspection applied to MCP paste and command input.
- [x] Bracketed-paste preservation for MCP-originated paste.
- Command waiting with OSC 133, heuristic prompt-idle fallback, timeout, and cancellation.
- [x] Redacted semantic DTO construction.
- Redacted diagnostics log resource responses.
- Raw terminal observation bounds and permission checks if screen snapshots are implemented.
- Sensitive-input request results that never return secret values.
- Audit record creation for every mutating tool.
- Tool metadata correctness for read-only, destructive, idempotent, and open-world hints.

Manual validation should cover:

- An authorized MCP client opening an MCP-enabled saved profile.
- A denied client failing to open or control a profile.
- Operator-visible control-grant acquisition and revocation.
- Sending keys and text to a disposable shell.
- Running a command and waiting for completion with shell integration enabled.
- Running a command and observing lower-confidence completion without shell integration.
- Confirming terminal input appears in presentation key overlay according to presentation settings.
- Confirming logs and the diagnostics viewer do not reveal secrets.
- Confirming failed connections expose DNS, TCP, SSH, authentication, channel, and PTY state where available.
- Confirming failed connections expose shell-readiness state where available.

## Consequences

Positive consequences:

- MCP becomes a practical AI-agent control plane instead of only a discovery surface.
- Agents can perform closed-loop operational work through approved sessions.
- Session semantic state becomes useful for real agent decisions.
- Diagnostics become accessible to agents without requiring terminal scraping.
- Auditing and operator control are designed before mutating tools are enabled.

Negative consequences:

- The permission model becomes more complex than a single profile-level boolean.
- The UI needs visible control-grant and revocation affordances.
- Terminal observation and command waiting require careful privacy and confidence modeling.
- Test coverage must expand across MCP, app session coordination, terminal input, diagnostics, and policy services.

## Open Questions

All current review questions have been answered.

Saved profiles should expose simple MCP presets rather than a detailed matrix in the first user-facing implementation.
The implementation may still back those presets with an internal capability matrix.

In approval mode, each client continuation expires after fifteen minutes.
The approval dialog offers an unchecked option to automatically approve new local client initializations for the current listener run.
Every admitted client still receives its own continuation and remains subject to profile permissions and terminal-control grants.
The Help menu should include a `Reset AI access` action that revokes current MCP approval state and requires clients to
request access again.

Terminal observation should let the agent see the same current terminal content as the human operator when the matching
permission is enabled.
Visible-screen snapshots remain a distinct permission from ordinary read context.
Bulk scrollback export remains deferred.

Command completion should report confidence and reason codes.
OSC 133 completion is high confidence.
Prompt heuristics are lower confidence.

MCP-triggered SFTP uploads and downloads should be limited to a preconfigured directory.
The directory belongs in application settings, with optional group or saved-server overrides.

The M2 authority boundary uses a transport-authenticated identity object, never a remote address or caller-provided label.
Approval mode issues a random, transient `Mcp-Session-Id` continuation after an approved initialize request and verifies it on subsequent requests.
The server retains only a digest of this credential and invalidates it on expiry, reset, or listener shutdown.
Token mode identifies the one shared credential principal; it cannot distinguish clients that share that credential.
Unauthenticated mode permits only read context allowed by current profile presets.
Tool `clientId` arguments remain accepted for compatibility but do not select authority.
The request context is lexical, while queued application work explicitly retains the identity and revalidates its live authority together with the profile, destination, preset, and grant.
One pending approval, a bounded client set, finite HTTP intake, and strict native-client Host/Origin policy keep admission separate from application action permissions.

Terminal control is exclusive.
If one MCP client controls a session, subsequent clients are refused until control is released, revoked, or reset.

Long-running MCP tools should return operation IDs.
This applies to session opening, command waiting, probes, transfers, and forwarding state changes.
