# Audatty roadmap implementation plan

The objective is to implement [roadmap milestones 1–5, the full priority A/B queue, and the delivery boundaries](roadmap.md), with the Windows preview gated separately from local development.
This plan uses the working copy of the roadmap dated 2026-11-14 (SHA-256 `6A584D56625402D0C247B099765E9414FE50013100DFB58BE57464E2F16A4D3A`) and code at `1b9b4dee50e0bb54c03f8f67c80375a78d081de5` on `main`, with the working changes described in P00.
The roadmap is the requirement source; the [wishlist](wishlist.md) supplies stable references and accepted ADRs govern design.
The plan covers the optional askpass **evaluation**, not a commitment to ship the companion, and excludes priority C and native tmux management as the roadmap specifies.
ADR 0023 is proposed on `main`; its status on the old configuration branch does not carry over.
No requirement deviations are proposed or approved.
Record any later proposed deviation in the execution ledger with the original requirement, reason, observable impact and user decision; the original scope remains open until an explicit amendment.

This request authorizes planning only.
During a separately authorized run, distinguish permission to implement and integrate locally from permission to commit, merge to `main`, push, trigger hosted jobs, publish, deploy or use external systems.
Record actual authority at startup and use the available local delivery path without waiting for greater authority.

## Unattended execution

The machine must be able to proceed without local operator action, an open RDP window, real credentials, hardware interaction, or live production data.
The coordinator owns requirements, decisions, workload arbitration, integration and acceptance; dispatch development to **`gpt-6.1-sol` / `high`**.
Use **`gpt-6-astra` / `xhigh`** for a bounded difficult investigation, a high-impact decision about identity, secret handling, persistence or authorization, or a failure that recurs after a targeted correction.
Provide the failing evidence, the options to compare, the decision deadline (one bounded investigation), and the dependent packages.
The coordinator records the decision and hands the result to the regular worker unless the hard part warrants Astra completing that slice.
Ordinary design decisions, test triage, local retries and dependency handoffs are coordinator decisions and do not wait for the user.

Use at most three concurrent worker slots with the coordinator in the fourth slot; use fewer where resources or file ownership conflict.
Select the highest-priority ready work using the roadmap queue; a prerequisite inherits the earliest rank of a consumer it enables.
The preferred start is P00, then P01, P02 and P03 where their write scopes are disjoint; pick up P04, P06 and P08 as resources free up.
Once the applicable early contracts integrate, run the first useful capture slice, Connect/inspector slice, and SSH/configuration extraction on independent files.
Bring credential recall and verified key enrollment forward as soon as their inputs integrate.
Avoid a global phase barrier: for example, finish A02b once A02a and B13 are accepted, even while WAN route work continues.
For delivery, M1–M3 all gate the first preview regardless of feature progress.

Use an isolated integration checkout and a coordinator-assigned checkout per active package, based on the last accepted integration revision and its required checkpoints.
Record worktree path, base, permitted writes and resource slots before dispatch; park the worker checkout or retain its patch on failure.
Keep checkout-specific Gradle outputs, test profiles, trust stores, vault stubs and temporary directories separate; use dynamic ports and disposable fixture identities, with background runs independent of the user's remote desktop connection.
Serialize use of the real desktop/clipboard/keyboard, the same Docker fixture or fixed port, journal/schema migration fixtures, and release/consumer packaging checks.
Start with one Docker gate at a time; allow simultaneous focused Gradle runs only after verifying separate outputs and sufficient memory.
One owner at a time edits shared files such as `MainWindowFactory`, `TerminalSessionCoordinator`, `TerminalPanel`, `SettingsJsonMapper`, Gradle wiring, and `doc/configuration/options.md`.
Prefer extracted domain components with narrow adapters; where two packages still need one file, integrate the first patch and rebase the next before that edit.
Each declared module scope below is limited to the named feature, its tests and wiring; all other components are read-only.
The coordinator grants concrete path allowlists from that scope at dispatch and merges the affected options/ADR documentation with its owning patch.

Use the following acceptance lanes:

| Lane | Route and evidence |
|---|---|
| Local | Refresh `audenv assist list` and full project context for each actual checkout; run `audenv recommend test --project .`, then focused module/`--tests` checks with the recommended wrapper environment and compact logs. At integrated milestones use the `project-compact:` `test` and `build` routes as applicable. Record test counts, skips, source and log. |
| SSH/TUI | `:ssh:integrationTest` and `:ssh:tuiAcceptanceTest` on a verified Docker route; retain four Bash/Zsh auth and four Vim/less/htop/tmux cases with zero skips. Preserve those fixed suites; add new end-to-end fixture coverage in separate focused tests or a deliberately revised gate. |
| Swing | `:app:swingAcceptanceTest` on a verified display, using an isolated profile and test clipboard. For each new workflow first render one representative real path at normal and narrow window sizes; check target identity, keyboard/focus, async progress, error, cancellation and stale state before expanding. Use synthetic data and save screenshots or equivalent rendered evidence. Headless assertions are additional evidence. |
| Native input and bundle | Execute Czech AltGr on a verified native Windows keyboard/layout path and exercise the generated Windows artifact with bundled Java and a clean profile without relying on `JAVA_HOME`. Verify the layout, terminal key bytes and no spurious key action; synthetic Java events do not qualify. Verify actual artifact identity, running Java and profile isolation. |
| Hosted | Use the repository's authorized hosted route for `.github/workflows/acceptance.yml` and capture both Windows and Linux job outcomes for the reviewed revision. A local replay is diagnostic evidence only. |

Planning probes found native PowerShell 7.6.9, Temurin 25.0.2 including `jpackage`, and a responding Linux Docker daemon in `local_wsl2`; AudEnv digest `59937ab45a8049b1` was complete with no lint route.
These observations do not prove a new worktree has those routes, that a desktop stays usable after disconnect, or that test containers can start.
The current Windows workflow runs `build`, `:app:installDist`, `:app:swingAcceptanceTest`, and launcher smoke; the current build lacks a verified bundled-runtime task.
No Git remote is configured in this checkout.

If a route fails, retain the exact log, diagnose the route or product failure, and retry once after a concrete correction; escalate a recurrence with the smallest reproducer.
Use authorized substitutes for development evidence, such as a private display, disposable SSH server or deterministic gateway fixture, while keeping any unsatisfied native, hosted or adapter-specific gate visible.
If a prerequisite cannot be satisfied, quarantine only that package/checkpoint, free its slot, and continue ready work; publish a runnable recovery probe in the ledger so it can resume when the resource appears.
When all locally actionable work is exhausted, report the exact missing capability, impact and next action remotely with the verified local result.
No blind retry, security downgrade, skipped test relabeling, or unattended action against real accounts, fleet hosts or production files.

Maintain one durable execution ledger outside worker worktrees, using the host-side evidence directory established in P00.
For each checkpoint record status (`ready`, `running`, `verified`, `integrated`, or `blocked`), owner/model, base and resulting commit or patch, changed paths, prerequisites/contract version, command, environment/fixture identity, duration, outcome and log path, and next action.
Workers return that evidence plus the original requirements satisfied, known limits, rollback and integration instructions.
On interruption reconcile the ledger with Git, processes, test reports and retained artifacts; keep verified results only while their inputs and fixture identity match.
Use the repository ticket prefix when committing is authorized, with one logical change per commit.

## Shared producer contracts

Names below describe agreed semantics; reuse current Java types where they already express the contract.
At each extraction checkpoint record concrete types and method signatures in the owner patch and ledger before dispatching consumers.

| Contract | Owner and boundary |
|---|---|
| C1. Destination and operation | P09 owns verified peer host, port, account, host-key provenance, route/hop identity and closeable purpose-specific shell/SFTP/no-PTY leases. P07 supplies the app session/attempt token and P18 extends the reviewed operation with policy/environment and observed context. An operation receives a fresh or verified current binding and cannot revive a stale attempt. |
| C2. Profiles and resolution | P10 owns `(source ID, profile ID)` and an immutable effective-settings explanation with value, winner, provenance, lock, freshness and unsupported reasons. P16 adds actual OpenSSH compatibility; P19 adds inventory. No fallback by display name, source writes from launch, or credential content in projections. |
| C3. Identity and secrets | P04 owns transient secret input, opaque scoped references, sanitized migration and the storage decision for recall. P11 owns human release; P13 owns per-hop SSH identity selection/auth challenge. Keep secret payloads out of regular requests/results, clipboard, semantic state, diagnostics, presentation mirrors and MCP. User approval of one purpose never transfers to another. |
| C4. Input, context and observation | P07 owns explicit editor submit versus inspected paste and common attempt validation. P08 supplies verified/advisory inspector display, P12 supplies bounded capture and P14 owns command range provenance and unknown outcomes. Correlate operations by attempt and operation ID, not text or prompt alone. |
| C5. Evidence | P17 owns redacted per-stage connection facts; P05b owns bounded probe intake/retention; P24 owns structured no-PTY facts and comparisons. Bounded immutable projections carry source/time/scope/confidence; no raw transcript or probe output persistence. Export consumes a reviewed selection. |
| C6. App operation facades | P05a owns MCP client and profile authority. Human packages own operation semantics, policy and safe cancellation. P29 and P31 adapt verified facades without second execution or authorization paths. Recheck destination and authority at the execution boundary, including the MCP grant for MCP calls. |

Across packages, extract a cohesive owner before changing behavior when the current path mixes responsibilities, then prove preserved behavior with the existing regression fixtures.
Maintain terminal Unicode and keyboard fidelity, scrollback/render budgets, paste and clipboard/hyperlink policies, EDT responsiveness, and the module boundaries in [AGENTS.md](../AGENTS.md).
Release only the relevant producer checkpoint to unblock consumers; completion of a package still requires all of its roadmap requirements.

## Work packages: foundations and preview

### P00 — Freeze the baseline and prove unattended routes

**Source and owner:** Delivered baseline and delivery boundaries; coordinator owns only isolated baseline/checkout and evidence setup.
Capture the current HEAD and authorized tracked working changes separately from `main`, with a digest and exact file list; explicitly include the working roadmap as specification in every worker checkout or brief.
At planning time, the modified README and editor/terminal files include direct editor submit and tests, but the ordinary editor callback still resolves the selected session at send time.
Give P07 the current editor patch as a baseline input, preserve it, and verify the remaining target-pinning work against the integrated snapshot.
Keep the source worktree and staging untouched and reconcile any changes since this snapshot before reusing evidence; protect untracked operator data and secrets from snapshots.
In the actual isolated checkout verify project context, wrapper/JDK resolution, a compact baseline test, Docker fixture startup, artifact tool availability, disk headroom and whether a safe interactive test desktop survives disconnect.
Verify the worker process can finish without prompts or an attached remote client, and exercise starting a short Swing/clipboard job on the dedicated display after disconnect or from the equivalent unattended runner before reserving that lane.
Discover the hosted repository and authenticated launch route from existing authorized configuration; if none is available, prepare candidate workflow evidence locally and reserve hosted acceptance for the first verified route.
Map the selected log/evidence root, actual authorization and resource availability; accept lane by lane.
If isolated checkout context is unavailable, fix the checkout binding or use a verified equivalent route; do not import stale machine-local paths into tracked files.
Retain the original tree and baseline results even if a pre-existing failure blocks a dependent lane.

### P01 — Contain and publish SFTP downloads safely

**Source:** M1.1 and M1 runtime audit; requires P00 local and SSH fixture lanes.
**Writes:** `SftpTransferEngine`, `ApacheMinaSftpTransferService`, `SftpTransferDialog`/`SftpTransferActivity`, and focused SSH/app tests.
Centralize destination validation and transfer ownership before changing the write path.
Require one platform-safe leaf name at the final filesystem boundary and validate the resolved path/parent; fail closed when safe containment or publication cannot be proven.
Stage beside the target, publish completed bytes only, and use exclusive no-clobber publication when overwrite is disabled.
Prove success on a disposable target and preservation of existing files under cancellation, concurrent creation, failed transfer and close/shutdown; cover path, link and Windows filename edge cases with test fixtures.
Return the safe transfer contract to P09/P23; on unsupported filesystem semantics fail the transfer and remove only owned staging data.

### P02 — Filter SSH authentication telemetry

**Source:** M1.2 and M1 audit coverage; requires P00.
**Writes:** SSH client/factory logging boundary, app logging sinks/configuration, and focused SSH/app tests; P05a owns MCP visibility wiring.
Inventory password-capable auth methods and event/sink paths across shell, SFTP and probes; filter at the event boundary before formatting and tighten default library logging.
Validate with synthetic markers at login success/failure/retry through the console, file sink, internal log and MCP diagnostics, including an installed-profile smoke check coordinated with P06.
Report any untraced sink explicitly and keep preview gated until it is covered; retain diagnostic stage and sanitized reason without auth material.

### P03 — Correct host pin persistence and prompts

**Source:** M1.3; requires P00.
**Writes:** `FileKnownHostsStore`, `HostKeyPolicy`, `HostKeyIdentity`, `SwingHostKeyPrompt` and associated tests.
Separate address parsing/storage from trust decisions; preserve valid legacy pins and write/read canonical host-and-port identities including IPv6.
Show SHA-256 fingerprint and key type at first use, reject by default, and give changed keys a distinct review path without automatic replacement.
Verify legacy round-trip, IPv4/IPv6 match and mismatch, cancellation, concurrent writes and invalid saved data; use isolated trust stores and known fixture keys.
Keep unaffected existing pins intact; an unreadable or conflicting trust state cannot silently become an empty trust store.

### P04 — Remove plaintext settings and choose credential storage

**Source:** M1.4, ADR 0015 and ADR 0021; requires P00, with P02's sink checklist for acceptance.
**Writes:** `SensitiveTextEntry`, `ApplicationSettingsStore`, `SettingsJsonMapper`, `McpSettings`, `SensitiveTextDialog`, app secrets/migration code and raw capture controls; coordinate the shared terminal write boundary with P07.
First trace all persisted fields, backups and serialization paths, including existing command/sequence fields for accidentally embedded credentials; inventories contain classifications and counts only.
Extract the transient sensitive-send and reference boundaries before changing persistence.
Choose a bounded in-memory session cache as the first A01 provider unless fleet evidence supports an approved protected store; write the ADR before enabling recall.
The ADR must fix scope, unlock/expiry/deletion, consent, migration, profile/backup permissions, interrupted migration, and failure semantics; send the decision to Astra if protected storage or secure migration evidence is insufficient.
Migrate known plaintext entries to confirmed protected storage where the approved provider supports preservation; for transient-only entries, preserve the non-secret labels and explicitly report re-entry or re-enrollment before superseding the legacy record.
Verify the migration report and recovery path before applying any real migration; never silently discard a usable credential, broaden its scope, or leave plaintext in new backups.
Tie the migration to versioned, atomic settings writes and test legacy shape, idempotence, failure before/after commit, concurrency, access denial and backup handling with a disposable copy.
Keep raw capture restricted and bounded, redact outgoing sensitive sends at the boundary, and address remote echo separately (for example temporarily suppressing live capture around secret entry without promising to recognize all echo).
Do not inspect or migrate a real profile unattended; stop only the affected migration on ambiguity and preserve the last safe format and recovery instructions.

### P05a — Enforce MCP identity, visibility and revocation

**Source:** M2.1–2 and ADR 0017; requires P00 and P04 migration before persisting any MCP client credential.
**Writes:** `mcp:server` HTTP gate/runtime; app `AppMcpSessionRegistry`, `AppMcpSessionLifecycleService`, approval handling and diagnostic visibility; DTO/schema changes only as needed.
Extract live policy lookup at the app facade and trace an existing session across preset downgrade before deciding if the late audit lead needs a fix.
Bind approvals/grants to authenticated client ID, destination, operation scope, expiry and revocation; use bounded intake/queue and verify Host/Origin on the HTTP boundary.
Check two authenticated client fixtures with overlapping labels and addresses, crossed profiles, lifecycle calls, diagnostic filtering, expiry, downgrade, reset and a stalled approval followed by queued work.
Denied or revoked work must never reach the lifecycle/input writer; retain compact audit identifiers without secrets.
Deliver C6 authority and action-time revalidation to P05b/P18/P29; if migration is late, validate with ephemeral client credentials and leave persistence gated.

### P06 — Make preview acceptance reproducible

**Source:** M3 CI/launcher bullet, delivered baseline, and M1 installed-control validation; requires P00.
**Writes:** `.github/workflows/acceptance.yml`, wrapper/dependency verification metadata, Gradle packaging wiring and focused acceptance/README updates.
Pin workflow actions to verified commits and validate the wrapper JAR, pinned distribution checksum and resolved dependencies against trusted provenance before enforcing verification.
Create a documented Windows app image with bundled Java using the verified JDK packaging tool, and retain existing distribution smoke behavior.
Use a dedicated authorized Windows test desktop/VM or native input harness for Czech AltGr with the required layout; verify its keyboard and clipboard operations survive disconnect, and treat a locked or lost display as a failed prerequisite when it prevents delivery of native events.
Once integrated source gates pass, run both hosted lanes through the authorized route and run a fresh-profile smoke of the actual bundle with P01–P05/P07 safety checks applicable to the installed client.
Capture checksums, JDK, native input evidence, fixture counts and job identities; a missing hosted route, desktop or packaging prerequisite blocks preview acceptance only.
Keep artifact generation and local install testing isolated and reversible.

### P07 — Bound parser/clipboard input and bind operator actions

**Source:** M3 terminal/editor bullets; requires P00 and the recorded editor patch.
**Writes:** `TerminalParser`, `TerminalScreen`, `TerminalPanel`, `TerminalInputEncoder`, clipboard request handler, Command Editor/input-sequence controllers, session input wiring and their tests.
Split into P07a (parser/OSC 52 budgets) and P07b (input/attempt contract); serialize shared widget edits but release each checkpoint separately.
P07a bounds escape intermediates, per-cell combining text and queued OSC 52 approvals; normalize clipboard selectors and escape diagnostic delimiters.
Feed deterministic boundary-plus-one and sustained-output fixtures and prove recovery to ordinary output with existing clipboard authorization intact.
P07b extracts the attempt-bound action target and inspected paste path, then pins editor/sequence actions to the displayed session with explicit retargeting.
Preserve explicit editor submit (including Enter semantics from the current patch) as its own action; clipboard, sequence and later MCP paste use the same inspection/review/encoding path.
Switch tabs, reconnect and cancel after preview; assert no writer receives stale, denied or cancelled work and verified Enter/bracketed paste behavior is unchanged.
Release the shared C4 input checkpoint to P05b and P18; keep the parser and editor gates open independently until both pass.

### P05b — Route MCP input and waits through accepted boundaries

**Source:** M2.3–5; requires P05a C6 and P07b C4; bounded probe storage can start once its files are free.
**Writes:** `TerminalControlMcpOperations`, MCP input/command wait schema and facade adapters, `ProbeMcpOperations`, SSH probe output reader and related tests.
Delegate paste to C4 and recheck C6 and active attempt after review, just before writing.
Bind wait handles to submitted operation and attempt; return unknown for missing/mismatched markers and align actual request decoding with advertised schema.
Bound probe output at intake, count/discard excess, enforce byte, count and age caps on retained results and omit rejected requests from history.
Verify odd encoding, cancellation, expired grant, unrelated/back-to-back markers, no stale writer, force output over budget, expiry, and no raw outputs in settings/logs.
Release the bounded probe contract to P24; keep result/catalog expansion off until the gate passes.

### P08 — Establish Corusco Connect and the live inspector

**Source:** M4, ADR 0022; requires P00 and the relevant P03 trust/P07b input checkpoints before integrating their actions.
**Writes:** `ConnectDialog`, app `gui` composition/inspector and owning workflow adapters, consumer-check build wiring coordinated with P06, and focused Swing/model tests.
Extract typed commands, inline validation, scoped bindings and cancellable off-EDT checks in the Connect workflow; migrate main window wiring as each workflow changes.
Render Connect early, exercise validation, cancellation and focus, then add the inspector separating verified connection facts from cwd/outcome observations with provenance and freshness.
Deliver one confirmed action such as opening SFTP at the suggested directory, with manual fallback for unknown or stale cwd.
Verify published Corusco coordinates in the normal build and add an opt-in Audatty consumer check against a candidate Corusco artifact without publishing from the normal build.
Do not introduce transport, parser, persistence or MCP operations into presentation models; retain app facade entry points.

### P09 — Extract common purpose-scoped SSH setup

**Source:** M5 SSH boundary and continuing gates; requires P01–P03 for shared transport integration, with P04 policy incorporated before any credential reuse.
**Writes:** `SshConnectionParameters`, common SSH client/verification/auth setup, shell connector, SFTP service and probe executor; app adapters coordinated with P08, and SSH fixture tests.
Run a parity slice for existing direct connections first: extract the duplicated setup across `ApacheMinaSshShellSessionConnector`, `ApacheMinaSftpTransferService` and `ApacheMinaSshProbeExecutor`, keeping their callers working.
Expose C1 with independently owned channel/transport lifetimes; reuse authenticated transport only for equal verified identity, route, auth and policy with a permitted channel and live owner.
Prove password/key behavior, trust prompts, cancellation and close order in all three purposes, and reject cross-destination, stale-policy or mismatched-account reuse.
No fallback to unverified client setup; retain independent sessions where safe reuse cannot be established.

### P10 — Recover read-only configuration explanation

**Source:** M5 configuration, ADR 0019 and narrow ADR 0023 recommendations; requires P00 and P04 secret classification before projections integrate.
**Writes:** `EffectiveConnectionSettings`, `ConfigurationTree`, `SshConfigVirtualSource`, current settings model adapters and `gui/config` explanation/edit wiring; applicable options docs and tests.
Review the configuration branch at `fc6b3cf14ac83a446be1db2a514b0e1f775214d7` from merge base `91d77aca8061957de6786724fbf9c74c276077a3` for cohesive reusable changes.
Recover only independently validated slices, not the branch or its ADR status wholesale.
Use current settings records and legacy resolver as the parity oracle; C2 first reads/explains local and imported profiles with no writeback.
After parity migrate one bounded edit group (prefer terminal preferences), with local overlay ownership, save/revert, and intact external files.
Validate `rootGroup` and `configurationTree`, stale/offline source and duplicate IDs, effective/persisted value parity and unchanged launch behavior.
Make a separate coordinator decision on existing startup-command execution before any policy change; preserve current compatible behavior while no expanded startup execution is accepted.
Ambiguous source identity or migration failure holds the affected edit, leaving verified read-only resolution available.

## Work packages: priority A and B

Package IDs identify owners, not delivery rank; the [dispatch table](#dependency-and-acceptance-map) controls sequencing.
Each package below uses its corresponding roadmap entry as the original requirement excerpt and inherits the shared contracts, test lanes, write rules and recovery policy.

### P11 — Release credentials deliberately and evaluate askpass

**Source:** A01; **writes:** app `SensitiveTextDialog`, app credential service and policy adapter, reference-only settings/options, focused tests; `ssh` only for an authorized later companion decision.
Start with a Swing release for sudo, su and enable through the P04 provider and C4 sensitive-send path, with no clipboard use and no automatic prompt-based disclosure.
Bind selection and approval to the verified host/account, credential purpose and attempt; cancel on lock, expiry, delete, disconnect or change of target.
Use sentinel values to verify consent and no copies in clipboard, settings, logs, outgoing capture, presentation mirror or MCP; verify the stated limits for remote echo and compromised hosts separately without promising transcript redaction.
After the core slice, evaluate the optional `sudo -A` askpass helper on a disposable Linux fixture: unprivileged helper, dedicated session-bound SSH channel, explicit Swing approval, private response path and graceful fallback when absent.
Record the protocol/authentication tradeoffs, same-account and remote-host limitations, cancellation, concurrent-session isolation and channels unavailable; choose whether to recommend a later implementation without delaying core recall.
Leave secret release disabled on a failed binding or provider check.

### P12 — Capture precise terminal selections

**Source:** A02a; **writes:** `TerminalScreen`, `TerminalBuffer`, `TerminalScrollback`, `TerminalPanel` and the owning copy/export action and tests.
Separate bounded snapshot sampling from text formatting before changing selection; provide a stable snapshot/range handle independent of later screen mutation, with invalidation when backing content is evicted.
Implement keyboard/mouse linear, rectangular, viewport and scrollback selection, with explicit soft-wrap/whitespace treatment, plain/rich representations and preview before file export.
Use golden text/style examples covering Unicode wide and combining cells, wrapping, resize, sustained output and alternate-screen changes; render the selection and preview early with clipboard and cancellation exercised on an isolated display.
Publish C4 capture API including output limits and redaction hooks; keep OSC 52 as a separate permission check.
Expired ranges cannot capture neighboring content; keep manual reselection and avoid automatic raw persistence.

### P14a — Navigate bounded semantic command ranges

**Source:** B13, ADR 0014 and `TERM-WL-002/003/015`; **writes:** core OSC event/position adapters, app `semantic` model/navigation and focused tests, coordinated with P12 on shared positions.
Build on `TerminalSemanticEvent`, `DefaultSessionSemanticModel` and `SessionCommandTranscriptEntry`; stabilize attempt-scoped range anchors and bounded metadata before adding navigation.
Represent command/output spans, exit status, duration and cwd with source, confidence, timestamp and explicit unknown or evicted state; do not infer authentication, success or identity from a marker.
Add movement to commands/failures and an opt-in shell integration path with clear behavior when no markers are available.
Exercise OSC 7/133 and absent, mixed, reordered, fragmented and incomplete markers; verify stale/disconnected ranges, wrong-host cwd and manual operation without integration.
Return the C4 semantic contract with source and retained range evidence to capture, policy, search and SFTP owners.

### P14b — Capture reviewed command blocks

**Source:** A02b; **writes:** app capture UI and bounded semantic-range adapter, with P12/P14a contracts read-only.
Map the selected command, output or group of blocks into P12's bounded selection and preview; carry provenance to the UI and reuse redaction and formatting.
Verify marker-backed and heuristic boundaries are visibly distinct, gaps and unavailable buffers retain manual selection, no unrelated text is collected, and cancellation produces no clipboard or file write.
Leave manual capture available if the semantic contract cannot resolve the selection.

### P13a — Extend enterprise SSH authentication

**Source:** A05; **writes:** `SshAuthentication`, `SshPrivateKeyValidator`, C1 auth adapters, Connect auth UI/settings, and tests.
First expose explicit identity selection and a fresh selected-identity-only auth path; release this checkpoint as `P13a.identity` to A03/A04 consumers.
Add encrypted keys, keyboard-interactive MFA and locally agent-backed identities, then certificates and individually qualified fleet-required FIDO2, smart-card and GSSAPI methods.
Present destination/account and the selected identity at each challenge, handle retries/cancellation, and keep local agent use separate from explicitly scoped forwarding and later remote password requests.
Test encrypted keys, scripted multi-round MFA, disposable agent identities and certificate trust including failed/fallback-negotiated auth; never count a fallback as a selected-key success.
Use software-backed fixtures for protocol work and log a distinct qualification checkpoint for methods requiring actual hardware, enterprise realm or platform broker.
Keep an unqualified method unavailable on that target; continue core consumers with accepted identity methods.

### P13b — Enroll and rotate public keys with verification

**Source:** A03; **writes:** SSH key enrollment service, app enrollment/review action and focused fixtures/tests; read C1 and P13a identity.
Support selection or local generation and send only the public key over the authorized connection; preserve existing content/options, permissions and concurrent changes.
Verify a separate login with only the selected key and current trust before allowing an explicit old-key removal; keep the verified recovery connection or another documented recovery path.
Use a disposable server to check unrelated entries, duplicate install, centrally managed configuration, ownership/permissions, concurrent edits, auth failure and cancellation during rotation.
Refuse unsafe writes and report partial state without deleting unverified keys; deliver a single-target operation for B18 to reuse.

### P15 — Resolve and execute explicit connection routes

**Source:** A04 and `SSH-WL-005`; **writes:** `ssh` route resolution/transport adapters, source-qualified route settings, Connect route review and route fixtures/tests.
Extend C1 with ordered hops and ordered lifecycle ownership; qualify direct and SSH bastion chains, then SOCKS, HTTP and approved command transports separately.
Resolve target account, key policy and credential scope for the destination and for each SSH hop; expose only compatible channels and hop-scoped facts to P16/P17/P20.
Add named route choices for VPN-dependent deployments; availability can suggest an existing route but cannot change the target or weaken trust.
Verify multihop auth and teardown, intermediate trust or auth failure, next-hop addressing, proxy cancellation, command argument/environment review and no delegation to nested shell SSH.
On partial route failure close only owned leases; preserve the selected destination/route identity and stop the action.

### P16 — Explain and verify OpenSSH compatibility

**Source:** A06; **writes:** `SshConfigParser`, `SshConfigHost`, `SshConfigVirtualSource`, C2 resolver fields and explanation UI/tests.
Publish a directive/context matrix with execution class, value provenance and whether the C1 route/auth runtime actually honors it.
Qualify Host patterns, ordered Include, supported Match, identity and routing against owned test configs and the OpenSSH resolver where applicable; test legacy profile launch and known-host identity parity.
Treat directives that run local code as a separate reviewed capability; parsing/explanation must not execute them.
Preserve read-only source ownership and local overlays; unsupported or mismatched cases produce visible diagnostics rather than implicit execution or silent retargeting.

### P17 — Diagnose connection stages and hops

**Source:** A07 and `SSH-WL-020`; **writes:** C1 transport lifecycle observations, `SessionConnectionStep`/`SessionConnectionHealth`, `UserDiagnosticMapper`, inspector presentation and tests.
Add bounded, redacted stage/hop observations for DNS, connection, proxied connection, trust, auth, channel creation and forwarding; correlate attempts and retain measurement location, freshness and source.
Keep render and transport health separate, avoid shell probing and show unknown if a stage cannot be measured.
Verify each failure class with deterministic fixtures and one traced real route, and verify no credential sentinel survives to installed diagnostics, logs or MCP.
Publish C5 diagnostic projection, not library exception payloads.

### P18 — Keep execution context and guardrails visible

**Source:** A08 and `SSH-WL-003/007`, `TERM-WL-006/016`; **writes:** `app/policy`, session context/inspector presentation and input-policy adapters, tests.
Project verified destination, account, route and resolved environment separately from advisory cwd/privilege and unknown/stale observations.
Bind paste and terminal actions to the reviewed operation and environment policy from C1/C2/C4 with the existing feature policy service.
Render one representative production session and verify target visibility while typing, reviewing, retargeting and reconnecting; inject stale privilege, session replacement and conflicting policies to verify fail-closed behavior.
Retain existing non-production compatibility and provide common operation context to probes, procedures and external entry points.

### P19 — Make large inventories explainable

**Source:** A09 and `APP-WL-005`; **writes:** `ConfigurationTree`, source adapters and caches, connection manager UI and options/tests.
Build local fuzzy search, tags, favorites, inherited settings and the effective-view UI on C2 before adding selected external read-only sources.
Separate shared connection definitions from personal references; display winners, locks, provenance, freshness and offline state.
Use a deterministic mixed source fixture with duplicate names, equal-priority conflicts, stale/unavailable data and local overlays; verify legacy migration and source-qualified selection, including keyboard use in a realistically sized inventory.
Investigate fleet inventory needs using approved schemas/fixtures; qualify each selected adapter independently and retain the local workflow without an unavailable source.

### P20 — Manage named services and tunnel lifetimes

**Source:** A10 and `SSH-WL-004`; **writes:** SSH forwarding lease, app service registry and manager, launcher adapters and tests.
Separate transfer/channel lifetime from tabs; standardize start, stop, pending, ready, failed and closed state for local, remote and dynamic forwarding on C1 routes.
Show dependency and port conflicts and open a reviewed endpoint in a browser, database tool or external RDP/VNC client only after readiness; run launch tests against controlled stubs.
Exercise startup failure, conflicts, repeated starts/stops, terminal close, lost transport, reconnect and application shutdown with isolated endpoints.
Publish a service ID plus lifecycle/status interface for workspace, containers and later MCP; release ports and owned leases on abort.

### P21 — Restore workspaces without replay

**Source:** A11 and ADR 0018; **writes:** app session/window layout and reconnect adapters, workspace metadata store and tests.
Persist only non-secret named session/split/view/tunnel references and layout; retain bounded memory scrollback across disconnect/reconnect but make restart behavior explicit.
Resolve source-qualified profiles and service IDs with current policy before restoring; show attempts, stale references/non-restorable elements and network failures.
Verify reconnect with network loss, replacement profiles, stopped tunnels and a fresh app process; assert no raw transcript on disk and no replay of an uncertain command.
Treat remote process fate as unknown if not observable; preserve the last good workspace definition on failed restore.

### P22a — Manage host trust and authenticated rollover

**Source:** A12; **writes:** `ssh/hostkey`, trust data adapters, host manager/review UI and tests.
Extend P03 with known-hosts management, supported OpenSSH trust data, host CA validation and authenticated rollover evidence.
Bind prior key/provenance, route and approved replacement to the target; show rebuild/rotation evidence separately from ordinary mismatch.
Verify trusted host certs and wrong principals, multiple peers, revoked/untrusted keys, legitimate rotation and unverified changes on a disposable trust store and fixture.
Keep prior pins on interrupted, rejected or inconclusive replacement; no route-level trust substitute.

### P22b — Find evidence and attention across sessions

**Source:** B14 and `APP-WL-006`; **writes:** app bounded search/attention service, session list/previews and focused tests.
Search bounded current terminal buffers, blocks, names and tags, with exact source-qualified session/location and no content accumulation beyond existing limits.
Add temporary keyword/regex highlights and semantic completion/error indicators; invalidate or visibly mark evicted results and filter by current visibility before indexing and display.
Verify sustained output, denied/hidden sessions, stale selections and expensive expressions through a bounded worker; render keyboard navigation among mixed matching sessions.

### P23 — Integrate reviewed remote-file workflows

**Source:** B15 and `APP-WL-001`; **writes:** `SftpTransferDialog`/service/engine feature slices, local editor staging, cwd UI and tests.
Reuse C1 route and trust with P01 containment; use B13 cwd only as a reviewed suggestion and retain manual navigation.
Add drag/drop, progress, resume where supported, and local edit with reviewed upload using a remote version check and staged replacement.
Test wrong-host or stale cwd, expected and changed remote versions, interrupted/unsupported resume, cleanup and conflict preservation on disposable endpoints.
Expose a safe app facade rather than remote paths or bytes directly to B21; retain the original file and a recoverable owned local edit if upload fails.

### P24 — Compare explicit structured probes

**Source:** B16 and `SSH-WL-009/016`; **writes:** `SshProbeExecutor`, app probe definitions/history/comparison and human review actions, and tests.
Run an explicit scoped service/version/config/resource check through a C1 no-PTY lease and P05b bounded intake.
Parse into typed results with timestamp, source, scope, uncertainty and outcome; compare only compatible observations or explicitly reviewed destinations.
Exercise timeout, cancellation, excessive output, parse failure, unknown status and eviction by bytes/count/age; ensure no shell input, raw persistence or unrequested remote measurements.
Keep partial results visibly uncertain and publish the C5 structured result facade to procedures/batch, containers, MCP and export.

### P25 — Run reviewed parameterized procedures

**Source:** B17 and `APP-WL-001/004`; **writes:** Command Editor/input-sequence workflow extraction, procedure definitions and app execution facade/tests.
Extract one operation model for snippets, typed parameters, reusable sequences and bounded expect steps, preserving P07's explicit submit distinction.
Preview destination and expanded nonsecret commands, use typed/quoted values and purpose-scoped secret references, and retain user review for release.
Test shell/appliance-menu input, quoting, no/incorrect prompt match, timeout, changed target/grant, cancellation and partial execution; prove no post-cancel or prompt-authorized secret write.
Provide an explicit per-step outcome and stop/resume review policy to B18 and B21.

### P26 — Apply canaries to operator-selected targets

**Source:** B18 and `SSH-WL-014`; **writes:** app multi-target coordinator/UI and P13b/P24/P25 facade consumers, with fixture tests.
Freeze a reviewed list of stable profile identities and operation parameters, run the selected canary, show structured evidence, then require operator release for a bounded batch.
Use the same single-target procedure and key enrollment/rotation, isolate per-host progress, and stop on defined failures, changed identity, authority, cancellation or uncertainty.
Use disposable multi-host fixtures with mixed outcomes; check the concurrency cap, false canary success, partial rotation and no unauthorized rollback, retry or broadcasting.
Record completed, failed and unknown targets separately and require explicit recovery selection for partial outcomes.

### P27 — Qualify enterprise gateway adapters

**Source:** B19; **writes:** bounded gateway adapters in `ssh`, app route/auth prerequisites and adapter tests/docs.
Open a short fleet/route investigation using approved inventory evidence or supported provider specifications plus local tooling; the coordinator selects a first gateway and per-adapter operation matrix.
Reuse C1 route, C3 identity, C5 diagnostics and P22a trust to represent login expiry, permissions, prerequisite failures and lease ownership without pretending all gateways use the same protocol.
Develop against fixtures without real credentials; qualify actual permitted shell, file, probe and forwarding operations independently on a disposable authorized environment before exposing each capability.
An unknown provider or unavailable live qualification leaves only that adapter/capability open; log the exact prerequisite and proceed with other adapters or packages.

### P28 — Treat containers and Kubernetes workloads as destinations

**Source:** B20 and `SSH-WL-018`; **writes:** app inventory projection/target adapters, SSH route or service facade integrations, fixture tests and UI.
Carry host, cluster/context, namespace, pod and container identity, separating discovered metadata from operator selection and checking workload identity again before shell, logs or forwards.
Reuse C2 inventory, P20 services and P24 probes without dependency on a specific gateway; show privilege changes and nested context in the operator view.
Use a disposable local workload fixture to substitute a pod with the same display name and different identity between review and action; reject it until reviewed, bound logs and clean owned forwards.
Qualify the actual supported container and Kubernetes routes without relying on production contexts.

### P29 — Expose verified human workflows through MCP

**Source:** B21 and ADR 0017; **writes:** app MCP adapters, MCP DTOs/registry and schemas, and authorization/end-to-end tests.
For each accepted human facade add structured inspection, probes, procedures, file or forwarding capability with the same policy/paste checks, destination, cancellation and bounded evidence.
Require C6 authenticated client grants, visible ownership and revocation immediately before queued execution, with redacted structured audit metadata.
Cross-test each capability against denial, expiry, wrong destination, retargeting and cancellation; prove execution boundary was never called and expose no direct credential release or configuration mutation.
If a human operation has not passed its gate, leave that method unavailable and continue verified siblings.

### P30 — Assemble reviewed incident evidence

**Source:** B22; **writes:** app evidence composer, export preview and tests; reads only capture/diagnostics/probe facades.
Combine selected command/output excerpts, connection context, timestamps, diagnostic/probe summaries and notes, bounded and visibly separated from operation audit metadata.
Render the redaction preview before deliberate export; use known synthetic sensitive values, unrelated sessions, unauthorized sessions and evicted ranges to prove restricted automatic collection and safe cancellation.
Use local disposable export paths in tests; preserve evidence provenance and leave background transcripts and external delivery out of the workflow.

### P31 — Open connections, services and workspaces from outside Swing

**Source:** B23; **writes:** `AudattyCommand`, `ProfileProcess`, launch/instance dispatch and app navigation adapters/tests.
Parse CLI and deep links as typed intents with versioned source-qualified IDs; resolve with C2 and invoke existing app operations with the reviewed destination visible.
Route command-bearing requests through the existing human review and C4 input policy via C6 app facades, retaining normal trust and auth and no automatic execution on handoff.
Verify valid and malformed/ambiguous/stale input, no fallback by name, existing-instance dispatch, cancellation, service readiness and workspace restore.
Keep default launcher and smoke behavior compatible; invalid input stops before connection or execution.

## Dependency and acceptance map

Require the listed producer checkpoints on the consumer's integration base before dispatching dependent changes.
Read-only investigation, fixture preparation and independent substeps may start earlier.
`P06` below means its gate tooling when local development consumes it; actual hosted/native/bundle acceptance is a separate preview condition.
`P07a` and `P07b` are independent checkpoints of P07; its two consumers can proceed independently once their own checkpoints pass.
`P10.read` is a validated read-only resolver, `P08.connect` is the rendered Connect/presentation pattern, `P13a.identity` is explicit selected-identity authentication, and `P15.route` is the signed-off ordered route contract plus verified routes required by the consumer.
The full packages remain open for their later slices; consumers expose only verified capabilities.
Each row's final column identifies the decisive evidence; its brief specifies the detailed regressions and rollback.

| Source | Package/checkpoint | Integrated prerequisites | Acceptance evidence |
|---|---|---|---|
| Baseline | P00 | — | Isolated revision/patch, baseline log, readiness per test lane |
| M1.1 | P01 | P00 | Safe staged transfer, preservation/cancel/race/close fixtures |
| M1.2 | P02 | P00 | Publish sink inventory first; synthetic credential absent at all sinks, installed verification via P06 |
| M1.3 | P03 | P00 | Legacy, v4/v6 and changed-key tests; rendered first-use prompt |
| M1.4 | P04 | P00, P02 sink inventory | ADR, reference-only migration/recovery, protected fixtures and capture policy |
| M2.1–2 | P05a | P00; P04 for client credential persistence | Live downgrade/revoke and two-client isolation, HTTP and queue checks |
| M3 CI/input device/launcher | P06 | P00 for tool work; P01–P05b and P07 for integrated preview acceptance | Trusted dependency verification, both hosted jobs, native Czech AltGr and clean-profile Windows bundle |
| M3 parser and editor | P07a, P07b | P00 | Parser bounds/recovery, bounded OSC 52, explicit editor/sequence target and denied-writer evidence |
| M2.3–5 | P05b | P05a authority, P07b | Paste/grant path, bounded probes, correlated wait and schema; full M2 acceptance includes P04 persistence |
| M4 | P08 | P00, P03, P07b | Rendered Connect and inspector action, published-artifact build and opt-in consumer check |
| M5 SSH | P09 | P01, P02, P03 | Parity and lease ownership for shell/SFTP/probe; P04 required for credential reuse |
| M5 config | P10 | P04, P08.connect for UI | Read-only explanation with legacy parity, one reversible edit group, startup behavior ruling |
| A01 | P11 | P04, P08.connect, P09, P10.read, P07b | Human-only clipboard-free release, storage/echo limits, independent companion evaluation |
| A02a | P12 | P07a, P06 local harness | Rendered selection and export, fidelity under mutation and permission preservation |
| B13 | P14a | P07a, P08 inspector, P06 local harness | Marker, provenance and unknown range/navigation fixtures |
| A02b | P14b | P12, P14a | Shared reviewed command-block capture with manual fallback |
| A05 | P13a | P02, P03, P04, P08.connect, P09, P10.read | Auth methods and per-hop identity/forwarding scope; separate qualification records |
| A03 | P13b | P01, P03, P13a.identity | Public-only write with independent selected-key login before removal |
| A04 | P15 | P13a.identity, P09 | Per-hop verified routing, proxy/command cases, lifecycle and VPN choices |
| A06 | P16 | P15.route, P10.read, P13a relevant methods | Documented matrix and behavior/provenance parity for each supported directive |
| A07 | P17 | P15.route | Redacted stage/hop failure reports and separate render health |
| A08 | P18 | P07b, P09, P14a, P15.route, P10.read | Persistent rendered context and attempted stale/incorrect policy actions fail |
| A09 | P19 | P08.connect, P16 | Mixed inventory search, read-only source freshness and deterministic migration |
| A10 | P20 | P15.route, P17 | Named tunnels and readiness/cleanup across all supported forwarding modes |
| A11 | P21 | P19, P20 | Local workspace and scrollback behavior without replay |
| A12 | P22a | P03, P13a relevant methods, P16 | Host trust data and verified rollover vs. changed-key rejection |
| B14 | P22b | P14b, P19 | Bounded cross-session results, authorization/visibility and eviction |
| B15 | P23 | P01, P03, P14a, P15.route | Staged remote edits, reviewed cwd, conflict and cancellation tests |
| B16 | P24 | P05b bounds, P17, P18 | Explicit typed no-PTY probes with capped comparison/history |
| B17 | P25 | P07b, P11 release workflow, P18 | Typed procedure/expect with reviewed target and partial outcome |
| B18 | P26 | P13b, P19, P24, P25 | Verified canary then bounded batch, per-target results and rotation recovery |
| B19 | P27 | P17, P22a | Per-adapter live capability qualification and failure reporting |
| B20 | P28 | P19, P20, P24 | Ephemeral workload replacement checks and bounded logs/forwards |
| B21 | P29 | P05a, P05b, P18, P20, P23, P24, P25 | Human facade parity and action-time denial for every exposed method |
| B22 | P30 | P14b, P17, P24 | Bounded reviewed and redacted export with no unrelated data |
| B23 | P31 | P18, P21 | Typed link/CLI dispatch with visible target, no stale or unreviewed execution |

The package dependencies refine the roadmap's M-level prerequisites to the relevant contract, as the roadmap permits.
For an A/B consumer verify any applicable M1–M5 evidence before integrating its use of that contract; a fixture qualification or optional adapter unrelated to that consumer does not hold dispatch.
P06's preview gate depends on accepted foundation changes; those changes can use its local harness without waiting for preview acceptance.

## Investigation and decision register

Prior findings in scope come from the roadmap, including its audit leads; no external review recommendations are adopted independently.

| Source/finding | Disposition and planning evidence | Decision owner and exit |
|---|---|---|
| M1 source audit: SFTP publication, auth logging, host pins and plaintext settings | Actionable; source anchors include `SftpTransferEngine`, auth setup across three purposes, first-colon parsing in `FileKnownHostsStore`, and persisted `SensitiveTextEntry`. Deployed behavior is unverified. | P01–P04 trace all relevant entry/exit paths; P06 validates the integrated installed artifact. Close only with focused failure and runtime evidence. |
| M2 late preset downgrade lead | Needs investigation; the roadmap explicitly asks for independent validation on an active session. | P05a tests an open session after downgrade against reads, lifecycle and queued writes. A positive reproduction requires a fix; a negative result records the actual source and scope tested. |
| M3 editor changes | Partial baseline; send path is separated in the working patch, but the ordinary editor callback still reads selection on send. | P07b preserves the existing patch, tests the visible target, and completes attempt pinning and retargeting. |
| M1/A01 storage decision | Needs ADR; a bounded cache satisfies initial recall if it covers scope, lifecycle and deliberate consent. Permanent provider selection is evidence-driven. | P04 proves expiry/lock/removal and safe legacy migration using synthetic settings/access fixtures; escalate to Astra if no safe provider/migration meets the contract. |
| A01 companion | Evaluation required; ship decision separate from core workflow. | P11 tests the dedicated-channel approach or records exact unavailability and assesses feasibility, risks and alternatives. Close the evaluation with a decision and evidence; gate any later implementation separately. |
| M5 config recovery and startup | Actionable as a read-only parity slice; old branch decisions and unrelated MCP/storage changes remain unadopted. | P10 selects reviewed branch commits or reimplements against `main` and records a parity matrix; decide startup semantics from current launch fixtures before changing them. |
| A05/A09/B19/B20 fleet choices | Needs bounded investigation; no supported hardware, fleet inventory, realm, live gateway or cluster is assumed. | Respective owner obtains capability/fixture evidence, coordinator selects applicable slices and Astra arbitrates unclear boundaries. Close each adapter with an explicit capability matrix and appropriate fixture/live qualification, or leave the exact route open. |
| M3 native input, hosted jobs and bundle | Needs execution evidence; local tool availability is established, but there is no configured Git remote or verified unattended display and no bundle task yet. | P00/P06 discover authorized routes and implement the bundle path. No substitute closes a missing native or hosted check; record its specific delivery impact. |

### Gateway and workload qualification inputs

The November Windows checkout has Azure CLI and `kubectl`, with zero configured Kubernetes contexts in the current environment.
No disposable gateway tenant or managed node was supplied to qualify live operations.
Provider documentation defines candidate transport modes, with product support still subject to an owned test environment and an explicit fleet choice.

| Candidate | Transport and identity to qualify |
|---|---|
| Azure Bastion | The native tunnel is the first candidate on this machine because its CLI is present. Verify tenant, Azure resource ID and local listener ownership, then the VM's independent SSH key and account. [Azure Bastion native client documentation](https://learn.microsoft.com/en-us/azure/bastion/connect-native-client-windows) |
| AWS Systems Manager | Verify the Session Manager client/plugin and managed node ID, then normal SSH host and account verification across the tunnel. Provider session logs do not supply SSH payload evidence. [AWS Session Manager documentation](https://docs.aws.amazon.com/systems-manager/latest/userguide/session-manager-working-with-sessions-start.html) |
| Google Cloud IAP | Verify project, zone and instance scope plus authorization and tunnel liveness. Qualify the underlying SSH connection after IAP establishes TCP. [Google Cloud IAP documentation](https://docs.cloud.google.com/iap/docs/using-tcp-forwarding) |
| Teleport | Verify cluster login expiry, proxy transport and endpoint-specific SSH host trust as distinct steps. [Teleport TLS routing documentation](https://goteleport.com/docs/reference/architecture/tls-routing/) |
| Boundary | Verify the target and resolved host identity, and keep SSH peer trust scoped to that host while Boundary owns the proxy session. [Boundary SSH documentation](https://developer.hashicorp.com/boundary/docs/commands/connect/ssh) |
| Kubernetes | Use the selected cluster, namespace and Pod UID as the review scope. A reused name can identify a new Pod. Qualify how the chosen adapter binds each shell, log request and forward to the reviewed workload across replacement. [Kubernetes object identity documentation](https://kubernetes.io/docs/concepts/overview/working-with-objects/names/) |

## Integrated acceptance and handoff

At each integration checkpoint verify the returned changes against file ownership and the reviewed base, accept the focused evidence, and test any crossed boundary on the combined revision.
Before first preview require all M1–M3 results, including installed controls, both hosted lanes, native AltGr and the actual bundled Windows artifact; include unresolved coverage as outstanding, not as a general waiver.
Before final roadmap acceptance reconcile every A/B item with its package and integrated test evidence, preserving optional-companion evaluation versus delivery and fleet-specific qualification boundaries.
Use one final set of applicable validation on the integrated revision; rerun targeted evidence only when relevant inputs changed or unresolved failures require it.
On regression, hold affected consumers and preserve the last accepted source/checkpoint or revert the isolated patch when authorized; never roll back by reinstating leaked secrets, unsafe policy, silently replacing trust, or replaying unknown operations.
Return the integration revision or patch series, verification and artifact locations, and any exact unavailable gate and resumption action, with no implicit external delivery.
