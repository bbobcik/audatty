# AudaTTY MCP: novel agent capabilities

Nov 16, 2026 · @Boleslav Bobčík

## Summary

AudaTTY's edge is that the agent works in the **same live, human-visible session** the engineer is using, with a semantic model, policy gates and an approval UI sitting at the terminal layer. Generic SSH MCP servers run headless `exec` with stored credentials; tmux/iTerm-style MCPs scrape screens with no semantics. Neither has a human co-pilot loop, provenance or per-environment policy.

The biggest gap today: an agent can run a command and learn its exit status, but **cannot read what the command printed** (no screen or output read tool). Closing that loop comes first.

Recommended next five, in order:

1. **Per-command output read** sliced by OSC 133 ranges (A1).
2. **Blocker-aware waits** that say *why* a command is stuck: sudo prompt, y/N, pager, host-key prompt (A3).
3. **Context preconditions** on `command.run`: fail closed if host, user, cwd or kube context drifted (B4).
4. **Stage, don't submit**: the agent types the command, the human presses Enter, with edit-before-send (B1).
5. **Agent lane**: a sibling session on the same host and cwd so the agent never fights the human for the shell (C1).

## What the MCP interface offers today

AudaTTY 0.5.0 already implements most of ADR 0017's phases C1 to C4, behind approval mode, profile presets and an exclusive per-session control grant.

| Area | Tools and resources today | Not yet there |
| --- | --- | --- |
| Read context | app status, capability coverage, MCP-enabled profiles, active sessions, `sessions.semantic.get` (rich snapshot with source, confidence, freshness), internal log, presentation status | profile policy summary |
| Lifecycle | `sessions.open`, `close`, `reconnect`, `select`, `wait_for_state` | operation IDs for long opens |
| Control | `control_grant.request` / `release` (exclusive, expiring) | budgets, scoped grants |
| Input | `terminal.text.send`, `keys.send` (normalized names), `paste.send` (via paste inspection), `command.run`, `command.wait` (exit status + confidence), `command.cancel` (cancels the wait only) | output or screen read, sensitive input |
| Diagnostics | `diagnostics.connection.read`, `terminal_health.read` |  |
| Probes | `probes.list`, `probes.run` (no-PTY read-only catalog), `probes.result.read` | custom probes |
| Files, tunnels | none | SFTP, forwards (ADR phase C5) |

The semantic model already records a per-command transcript (cwd, start/end, exit status, output byte range) and flags `currentDirectoryHostMismatch`, so several ideas below are thin layers over data that exists.

## Where AudaTTY can be different

Existing tools fall into three families (from general knowledge, not a fresh market survey):

| Family | How it works | What it lacks |
| --- | --- | --- |
| Headless SSH MCP servers | `exec` per command with stored keys or passwords | no human in the loop, no PTY or interactive state, secrets in agent config |
| Terminal-multiplexer / emulator MCPs (tmux, iTerm, WezTerm style) | send keys, scrape the screen | no semantics (cwd, exit, prompt), no policy, guessing when commands end |
| AI terminals with a built-in agent | agent lives inside one vendor's terminal | not usable by your own agent over MCP, little per-environment policy |

AudaTTY's unique position combines four things none of them have together: a **shared live session** the human sees, a **semantic model with provenance and confidence**, **policy and approval enforced in the terminal** (so it works with any agent: Claude Code, Codex, Cursor), and **secrets that never cross MCP**. The ideas below lean into these four.

## A. Observation: close the loop

**A1. Per-command output read.** `terminal.command.run` returns an operation ID; `terminal.command.output.read(opId, mode)` returns that command's output only, sliced by the OSC 133 byte range the transcript already stores. Modes: `head`, `tail`, `grep`, `range`, with a truncation marker and total size. No `echo __DONE__` sentinels, no scraping. Gate it behind the existing terminal-observation permission and run it through a secret detector (tokens, keys, `password=`) that masks before the agent sees it.

**A2. Structured screen snapshot.** `terminal.screen.read` returns visible rows, cursor, alternate-screen flag and a detected foreground app (`vim`, `less`, `top`, `mc`, pager, editor), plus a `since` token so the next read returns only changed rows. This makes full-screen programs workable without the agent re-reading 50 rows each turn.

**A3. Blocker-aware waits.** `terminal.wait_for(until: prompt | regex | quiet_ms | any_blocker)` that returns *why* it stopped: `PASSWORD_PROMPT`, `YES_NO_CONFIRM`, `PAGER`, `HOST_KEY_PROMPT`, `EDITOR_OPENED`, `REMOTE_DISCONNECT`. Today an agent just times out. Naming the blocker lets it pick the right next move, and lets AudaTTY route password prompts to the human (B3).

**A4. Shell integration on demand.** `sessions.shell_integration.ensure` injects transient OSC 133 and OSC 7 hooks for bash, zsh or fish for this session only (no dotfile change), with operator approval. Command completion confidence goes from heuristic to HIGH on any host, which every other idea benefits from.

**A5. Host fact sheet.** `audatty://hosts/{profileId}/facts`: cached probe results (OS, distro, init system, package manager, shell, sudo rights, container runtime, kube context) with freshness. The agent uses `apt` vs `dnf` correctly first time instead of spending three exploratory commands per host.

## B. Safety and approval at the terminal layer

**B1. Stage, don't submit.** `terminal.command.stage` places the command at the prompt without Enter, highlighted as agent-authored. The human reviews, edits (reusing the existing "review and edit exact text before pasting" editor) and presses Enter, or rejects with a reason that goes back to the agent. Per profile environment, staging can be the *only* way to run mutating commands in prod. Cheap, and no other tool offers it.

**B2. Declared intent plus independent risk check.** `command.run` takes `intent` and `expectedEffect` (`read_only`, `mutating`, `destructive`). AudaTTY classifies the command itself (`rm -r`, `systemctl stop`, `reboot`, `DROP`, `kubectl delete`, `iptables`, writes under `/etc`, `> file` redirects). When the declared and detected effects disagree, or the environment is tagged prod, the call needs operator approval. The policy lives in AudaTTY, so it applies whatever agent is connected.

**B3. Mediated sudo and secrets.** When A3 detects a password prompt, `sensitive_input.request_send(kind: sudo)` pops a card: "Agent wants to answer the sudo prompt on web-02 with your vault entry 'web sudo'." The operator approves with the vault PIN; the agent only sees `SENT, 1 line`. This also solves the frequent-sudo pain from the PuTTY days for humans.

**B4. Context preconditions.** `command.run(…, expect: {host, user, cwd, notAltScreen, gitBranch, kubeContext})` fails closed with `CONTEXT_DRIFT` when the live semantic state does not match. Stops the classic "thought I was on staging, a nested ssh put me on prod" mistake. Builds on `currentDirectoryHostMismatch` that already exists.

**B5. Grant budgets.** A control grant carries limits: max commands, max mutating commands, allowed command prefixes, wall-clock window. Exhausting a budget pauses the agent and asks the human to extend. Gives "let it run for 20 minutes on dev" a precise meaning.

**B6. Kill switch and away mode.** A global hotkey freezes all agents (revokes grants, drops queued input). When the operator has been idle for N minutes or the screen is locked, grants downgrade to read-only until they return. A red session border and "Agent typing" badge make control impossible to miss.

**B7. Runbook-only mode.** Expose saved input sequences and snippets as MCP prompts and parameterized tools (`runbooks.list`, `runbooks.run(id, params)`). A profile can be set so the agent may *only* run vetted runbooks there, never free-form commands. Bridges a feature AudaTTY already has.

**B8. Safe file edits.** `files.read(path, maxBytes)` relative to the session cwd and `files.patch(path, unifiedDiff)` over SFTP, with automatic backup and the diff shown for approval. Replaces fragile heredoc and `sed -i` typing into the shell with a reviewable change.

## C. Multi-session orchestration

**C1. Agent lane.** `sessions.spawn_sibling(sessionId)` opens a second session on the same profile and cwd (from OSC 7), visibly marked as the agent's tab. The agent investigates there while the human keeps typing in theirs, so the exclusive control grant stops being a fight. The human can glance at, pause or adopt the lane at any time.

**C2. Fleet run with canary and result clustering.** `fleet.run(profiles or group, command, strategy)` runs on one canary host, waits for success, then fans out with `maxParallel` and `stopOnFailure`. Results come back clustered: "38 hosts identical output, 2 differ (web-07, web-11)" with the diff of the outliers. Clustering is what saves the agent's context and the human's attention.

**C3. Cross-host compare.** `hosts.compare(a, b, what)` for a file, a probe or a command: prod vs staging nginx config, package versions on two nodes. Returns a structured diff instead of two dumps the agent must compare itself.

**C4. Long-running jobs with watches.** `jobs.start` runs a long task in an agent lane (inside `tmux` or `nohup` when available) and `jobs.watch(jobId, pattern)` sends an MCP notification when a pattern appears or the job ends. The agent stops polling and spending tokens on "still running".

**C5. Handoff and questions to the human.** `operator.ask(question, options)` shows a non-modal card in AudaTTY (or uses MCP elicitation) and returns the answer. `operator.handoff(note)` pins a short summary to the session and flips control back: "Restarted nginx on 3 of 4 hosts; web-04 needs your call, config test fails." The reverse, "take over from here", hands the agent a context packet: semantic snapshot, last N commands with exit codes, host facts.

**C6. Nested-hop awareness.** Track a context stack per session: local, then ssh to bastion, then ssh to db-01, then `sudo -i`, then `docker exec`. Detected from OSC 7 host changes, prompt shape and the command transcript. Policy (B2, B4) applies to the innermost context, so a prod database reached through a dev jump box is still treated as prod.

## D. Observability and efficiency

**D1. Push, not poll.** Support MCP `resources/subscribe` on session semantic state, command completion and blocker detection, plus progress notifications for long operations. Agents stop burning tokens on repeated `wait` and `semantic.get` calls.

**D2. Token-thrifty output shaping.** Server-side reducers on A1 output: dedupe repeated lines, collapse timestamps and PIDs into templates ("1,240 lines like `<ts> GET /health 200`"), extract columns, summarize by severity. Each response reports original vs returned size. Senior users pay for agent context; this is a direct saving.

**D3. Agent flight recorder.** A per-session timeline in the AudaTTY UI of every agent action, approval, rejection, blocker and output digest, colour-coded by risk. Export it as a reviewed incident log or a change record (ties into roadmap item B22, reviewed incident evidence). `audit.read` lets the agent itself recall what it did after a context reset.

**D4. Draft runbook from a session.** After a successful fix, `runbooks.draft_from_transcript(range)` turns the commands into a parameterized snippet for the human to review and save, feeding B7. The agent's good work becomes a reusable, vetted procedure.

**D5. Ephemeral tunnels for agent tools.** `forwards.open_ephemeral(remote: 127.0.0.1:9090)` opens a local-only forward tied to the control grant's lifetime, so the agent can query Prometheus, an admin API or a database through its own tools, and the tunnel closes when the grant ends.

**D6. Explain the denial.** Every refusal (policy, drift, budget, missing grant) returns a reason code plus a one-line remedy and, where relevant, the setting the human could change. Agents recover without guessing, and the human sees the same text in the log, matching AGENTS.md's diagnostics rule.

## Priorities by value and effort

&#91;embedded content: value vs effort · 25 ideas in four quadrants\]

Placement is my judgment from the code as of 0.5.0; within each quadrant items run from highest value down. A1 sits in big bets only because it needs a redaction pass, but it should go first: without it the agent is blind after every command. A3, B4 and B1 are each a few days on top of data AudaTTY already has.
