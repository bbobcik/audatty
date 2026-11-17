# AudaTTY MCP capabilities for engineers

Brainstorm synthesis · 2026-11-16

An engineer can hand an external MCP agent a specific piece of work from an SSH tab, keep working, and return to evidence they can inspect in AudaTTY.
The agent can assist in the existing tab or work in a dedicated shell associated with the same approved profile.
Both workflows use the same authorization, evidence references, and operator review.

## Where the findings converge and diverge

| Topic | Claude's findings | Our brainstorm | Combined proposal |
| --- | --- | --- | --- |
| Command output | A1 makes output scoped to a command readable after submission. A3 identifies blockers. | Share one human-selected command or excerpt and link the agent's findings back to it. | Use the same command evidence reference for authorized reads and deliberate sharing. Include scope, completion evidence, and output availability. |
| Staged input | B1 places editable agent text at the prompt. B4 adds caller-supplied context preconditions. | Stage beside the prompt and invalidate the proposal if the session or prompt changes. | Keep the proposal in AudaTTY's editor until the engineer submits it. Bind it to the reviewed session and recheck context at dispatch. |
| Watches and handoff | C4 watches agent-started jobs, C5 hands back control, and D1 proposes MCP notifications. | Watch the engineer's existing command and link the alert to the relevant output. | Allow a watch on either origin. Give the operator a reason for stopping and a direct reference to the evidence. |
| Comparison | A5 and C3 propose host facts and broad comparisons. C2 adds canaries and groups identical results. | Start with the same named read-only probe on two chosen profiles. | Compare typed fields with source and freshness. Use the result format later for reviewed canary checks. |
| Independent work | C1 opens a visibly agent-owned sibling tab, seeded from the original tab's directory where possible. | The first brainstorm focused on passing control of the live tab back and forth. | The operator's idea adds an explicitly machine-oriented shell with structured command events and its own history policy. |

[Claude's original findings](AudaTTY%20MCP%20novel%20agent%20capabilities.md)

Interactive SSH MCP, shared human–agent PTYs, and command approvals all have documented precedents.
We see the product opportunity in combining an engineer's existing SSH workspace, selective sharing of terminal evidence, and verifiable handoff to an external MCP client.
This assessment uses a small sample of existing products.
[Warp Agent CLI](https://docs.warp.dev/agents/cli/) · [Interactive SSH MCP](https://github.com/slepp/ssh-mcp) · [SSH MCP approvals](https://github.com/tufantunc/ssh-mcp)

In the current checkout, MCP can submit a command and wait for best-effort completion, and the semantic model tracks output boundaries internally.
The missing step is an authorized, bounded MCP read of those command results.
[Command tools](../app/src/main/java/cz/auderis/audatty/app/mcp/TerminalControlMcpOperations.java) · [Semantic command record](../app/src/main/java/cz/auderis/audatty/app/semantic/SessionCommandTranscriptEntry.java)

## One workflow across two kinds of session

An engineer shares the failed command in a deployment tab.
The agent reads a permitted excerpt and checks service state and deployed versions using named read-only probes on two selected profiles.
If the investigation calls for several related steps in one environment, the engineer can delegate a separate shell on an approved profile and continue working in the deployment tab.
The agent returns the observed differences and stages a follow-up in the original tab for the engineer to review.
Each finding links to a command or probe result the engineer can inspect.

- **Shared tab.**
  Use the live terminal when the task depends on the engineer's shell state, an in-progress command, or an interactive application.
  Bound output to selected or authorized command ranges.
  OSC 133 can anchor the ranges when available, with explicit states for missing markers, partial output, or expired buffers.
  Sensitive regions require their own disclosure policy, and filtering can miss secrets.
- **Dedicated agent shell.**
  Use a separate shell when a task benefits from persistent working context across several steps.
  Make its ownership, target, progress, and stop control visible in AudaTTY.
  Resolve connection and authentication through an approved saved profile.
  Treat the source tab's reported directory as a starting hint, and confirm it in the new shell where possible.
  Start with explicitly supplied environment entries.
  A separate shell on the same remote account shares that account's filesystem and permissions, so the same destination and action policy applies.
- **Existing probes.**
  Keep one-shot catalog checks on the existing no-PTY probe path.

[MCP control ADR](../doc/adr/0017-comprehensive-mcp-agent-control-surface.md#terminal-input-control) · [No-PTY probe seam](../doc/adr/0015-sensitive-input-health-and-probes.md#phase-105-no-pty-probe-execution-seam)

## What the dedicated shell adds

The dedicated shell can use a controlled, session-local startup configuration.
Start the prototype with Bash and a known environment, and make any additional initialization an explicit profile choice.
Bash startup differs between interactive, login, and remote invocations, so the prototype should verify the effective startup behavior and report when it cannot establish the expected session.
[Bash startup files](https://www.gnu.org/software/bash/manual/html_node/Bash-Startup-Files)

- **A machine-readable prompt is a readiness signal.**
  Expose structured events for ready, command started, output available, completed with status, blocked, and disconnected.
  Associate them with a session instance and operation ID.
  Prototype a no-PTY supervisor with versioned, framed messages and separate stdout and stderr records.
  The supervisor generates lifecycle records and frames child output as data.
  Use structured output, plain text, and noninteractive options where individual commands support them.
  Report a blocker only when a program or implementation signal supports it.
  An interactive PTY can be a later mode for workflows that need one, with explicit limits on what AudaTTY can observe.
- **Make persistent state deliberate.**
  Start with a selected working directory and explicit environment.
  Decide which state, such as a changed directory, must survive across requests before promising general shell state.
  Show that context on handoff.
  If the connection disappears after submission, return `outcome unknown` until independent evidence establishes the result.
  Require a fresh operator decision before retrying an operation with side effects whose outcome is unknown.
- **Isolate shell history.**
  If the session uses native Bash history, configure its own private `HISTFILE` before it loads history, scoped to that session.
  A per-task history is a reasonable default for interactive agent shells where an engineer may take over.
  When a supervised runner runs commands non-interactively, expose recent operation IDs through AudaTTY's task timeline.
  Keep the existing AudaTTY audit and host logging in force.
  Verify in a fixture that the two sessions load and save their own entries while both are active.

[Bash history behavior](https://www.gnu.org/software/bash/manual/html_node/Bash-History-Facilities.html)

Shared-tab shell markers are useful observations and can be absent, stale, or misleading.
A verified SSH peer establishes the outer connection identity.
Require additional evidence for a nested destination or effective user before enforcing context preconditions that depend on it.
Give blocker events a source and confidence so a suspected pager or prompt can be presented as a question to the engineer.
AudaTTY's existing reviewed shell-integration snippet is a starting point for the shared tab.
[Current shell integration](../doc/tty/terminal-emulation.md#shell-integration)

## Suggested order

1. **Close the shared-tab loop.**
   Share one human-selected command block, read bounded evidence for one agent-submitted command, and stage one follow-up for the engineer to review and submit.
   Verify that a reconnect, operator edit, or session-mode change invalidates a pending submission.
   Measure time to a verified next step and copy-paste round trips.
2. **Try the dedicated shell on a development profile.**
   Run a short build or test workflow while the engineer continues working in the original tab.
   Verify result boundaries, explicit state carryover, separate human and agent history, and a truthful outcome after disconnect.
   Treat the remote launch mechanism and degree of state persistence as prototype decisions.
3. **Add attention and comparison.**
   Deliver one blocker-aware wait and one watch on a running command, then compare the same typed probe on two explicitly selected profiles.
   Expose a bounded read of watch results so clients can recover missed events.
   MCP resource subscriptions are an optional delivery mechanism.
4. **Extend the proven workflow.**
   Add evidence shaping and reviewed incident handoff next.
   Fit the broader ideas to specific jobs.
   Screen deltas serve full-screen programs, grant budgets serve longer supervised tasks, and reviewed runbook drafts serve repeated procedures.
   Canary checks, reviewed file changes, scoped tunnels, and mediated credential input each need a concrete operator workflow.
   Treat command classification as advice and keep action authorization tied to the operation, destination, and current grant.
   Return typed denial reasons and recovery steps to both the engineer and the agent.

[AudaTTY roadmap](../doc/roadmap.md#b16-structured-probes-and-change-comparisons) · [MCP resource subscriptions](https://modelcontextprotocol.io/specification/2025-11-25/server/resources#subscriptions)
