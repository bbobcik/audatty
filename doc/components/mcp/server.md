# MCP server

## Overview

This package wires local HTTP intake, request authorization, protocol dispatch, and registered contributions.

## Interface

- Install [`McpServerModule`](../../../mcp/server/src/main/java/cz/auderis/audatty/mcp/server/McpServerModule.java#L20) to wire the runtime, protocol service, method registry, authorization, and approval handler through Guice.
- Supply [`McpListenerSettingsSource`](../../../mcp/server/src/main/java/cz/auderis/audatty/mcp/server/McpListenerSettingsSource.java) and the token verifier store from application composition.
- Use [`DefaultMcpRuntime.startWithToken`](../../../mcp/server/src/main/java/cz/auderis/audatty/mcp/server/DefaultMcpRuntime.java#L70), [`DefaultMcpRuntime.stop`](../../../mcp/server/src/main/java/cz/auderis/audatty/mcp/server/DefaultMcpRuntime.java#L204), and [`DefaultMcpRuntime.status`](../../../mcp/server/src/main/java/cz/auderis/audatty/mcp/server/DefaultMcpRuntime.java#L236) to manage the settings-driven HTTP listener.
- [`DefaultMcpProtocolService.handle`](../../../mcp/server/src/main/java/cz/auderis/audatty/mcp/server/DefaultMcpProtocolService.java#L63) dispatches initialization, ping, resource listing and reads, and tool listing and calls.
- [`ContributionMcpMethodRegistry`](../../../mcp/server/src/main/java/cz/auderis/audatty/mcp/server/ContributionMcpMethodRegistry.java#L31) indexes contributions by resource URI and tool name and dispatches to their owners.

## Invariants

- HTTP intake bounds request size, concurrency, and response time through [`McpHttpRequestPolicy`](../../../mcp/server/src/main/java/cz/auderis/audatty/mcp/server/McpHttpRequestPolicy.java#L6), [`McpHttpIntake`](../../../mcp/server/src/main/java/cz/auderis/audatty/mcp/server/McpHttpIntake.java#L8), and [`DefaultMcpRuntime.handle`](../../../mcp/server/src/main/java/cz/auderis/audatty/mcp/server/DefaultMcpRuntime.java#L129).
- [`McpHttpRequestPolicy.accepts`](../../../mcp/server/src/main/java/cz/auderis/audatty/mcp/server/McpHttpRequestPolicy.java#L11) requires the exact local endpoint path and a recognized local host header and rejects requests that carry an Origin header.
- A resource read or tool call requires current read authority, and a tool whose read-only hint is false also requires current authenticated control, as enforced by [`ContributionMcpMethodRegistry.readResource`](../../../mcp/server/src/main/java/cz/auderis/audatty/mcp/server/ContributionMcpMethodRegistry.java#L101) and [`ContributionMcpMethodRegistry.callTool`](../../../mcp/server/src/main/java/cz/auderis/audatty/mcp/server/ContributionMcpMethodRegistry.java#L131).
- Contribution registration rejects duplicate resource URIs or tool names and contradictory read-only and destructive hints in [`ContributionMcpMethodRegistry.register`](../../../mcp/server/src/main/java/cz/auderis/audatty/mcp/server/ContributionMcpMethodRegistry.java#L43).

## Side Effects

- [`DefaultMcpRuntime.startWithToken`](../../../mcp/server/src/main/java/cz/auderis/audatty/mcp/server/DefaultMcpRuntime.java#L70) loads listener settings and may open the HTTP listener and start request executors.
- [`DefaultMcpRuntime.stop`](../../../mcp/server/src/main/java/cz/auderis/audatty/mcp/server/DefaultMcpRuntime.java#L204) revokes active request authority, closes the token verifier, and shuts down the listener and executors.
- [`DefaultMcpHttpAuthorizationService.approvedIdentity`](../../../mcp/server/src/main/java/cz/auderis/audatty/mcp/server/DefaultMcpHttpAuthorizationService.java#L81) can ask for user approval during initialization and issue an expiring session credential.

## Verification

From the repository root, run `bash ./gradlew :mcp:server:test` or `./gradlew.bat :mcp:server:test` in PowerShell.

## Reviewed command output

`terminal.command.output.list` returns the excerpts shared with the authenticated agent for a session.
`terminal.command.output.read` accepts one shared reference or the agent's own command operation ID.
In Command History, select a single command and use **Share with Agent…** to review the exact text and recipient.
The service retains up to 32 entries for 10 minutes with up to 8 KiB of UTF-8 text per entry.
Pending and unavailable results contain no command output.
Rendered ranges depend on OSC 133, the current connection attempt, and retained screen content.

## Staging a follow-up

`terminal.command.stage` opens a local editor bound to the verified session and its observed idle prompt.
The engineer may edit the proposal and choose **Run Reviewed Command**.
`terminal.command.stage.status` reports when an accepted proposal is queued, sent, declined, or stale.
The operation ID becomes available after the SSH writer confirms the send.

## Watching an operation

Use **Share Running Command Watch…** in Command History to make the current operation visible to the agent.
The agent can list shared operation IDs, start a watch, and retrieve events after a cursor.
A cursor gap includes the terminal event when available.
An alternate-screen transition is a low-confidence reason for operator attention.
Output travels only through the reviewed evidence tools.

## Reviewed incident handoff

`operator.handoff.draft` proposes a note and references to shared command output and retained typed probes.
AudaTTY resolves those references again for the local review and before the operator-selected export is written.
The review can omit entries and redact text before saving a new file.
Repeated identical adjacent lines include an occurrence count.

### Reviewed command profiles

A profile with `REVIEWED_CONTROL_AND_PROBES` returns `REVIEW_REQUIRED` for direct text, key, paste and command requests.
Use `terminal.command.stage` with a control grant and supported idle shell prompt to ask the operator to review and submit a command.
On `CONTROL_AND_PROBES`, `terminal.command.run` requires an observed idle prompt and one printable UTF-8 line of at most 4 KiB without a final newline.
The app applies paste inspection and supplies Enter.

### Command receipts

`terminal.command.wait` reads the issuing client's operation receipt, including separate execution state and wait disposition.
The same authorized client can read safe metadata after control release or reconnect while the recorded profile permit is current.
`terminal.command.cancel` requires the original session ID, operation ID and current control grant for the original attempt.
It releases active waits without sending terminal bytes or stopping the shell command.
Foreign, expired and unknown IDs return the same unavailable response.

### Fresh capture after reconnect

In **Command History**, use **Start Fresh Evidence Capture…** on a verified reconnected session.
The confirmation clears visible terminal contents and scrollback while preserving live terminal modes.
Existing command receipts retain their own visibility rules.
Only excerpts from the new capture can be approved and shared.

### Retained probes

Use `probes.compare_results` with two retained operation IDs to compare observations already owned by the authenticated caller.
The call never starts SSH.
A validated inactive service can be compared while retaining its original exit status and execution outcome.

### Dedicated job fixture

The dedicated development fixture requires runner protocol v2.
Job metadata can remain available to the issuing client after control loss while the profile and authorization are current.
Final stream counts and truncation are separate from excerpt approval.
An unconfirmed stop or transport interruption can leave the outcome unknown.

### SFTP activity

`sftp.activity.list` returns recent transfer direction, state and byte counts for a visible live verified attempt.
It reads activity already recorded by the desktop and opens no SSH or SFTP session.
