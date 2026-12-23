# Audatty development roadmap

This roadmap orders work by operator impact and dependencies.
The first release target is a dependable Windows SSH client with a bundled Java runtime.
ADRs remain the source for design decisions within each area.
Priority A covers daily essentials and enterprise access, and priority B covers advanced operational workflows for engineers and DevOps staff.
The feature queue below integrates both groups with the existing safety, presentation, SSH, and configuration work.
It extends delivered capabilities rather than treating every portfolio item as a new subsystem.

## Delivered baseline

- ATY-24 upgraded Gradle to 9.9.1 and Corusco to 1.4.0, updated the SSH and cryptography libraries, and adopted Corusco change tracking in preferences and diagnostics.
- ATY-25 delivered terminal keyboard handling, scrollback search, VT parsing and replies, bounded I/O and diagnostics, connection-attempt ownership, asynchronous shell shutdown, atomic settings replacement, and per-profile writer exclusion.
- ATY-25 added the lockout safety net (`SSH-WL-021`): a server-side restore of the SSH server or firewall configuration that only a new login can confirm.
- The JDK 25 acceptance workflow checks the Windows build and launcher, Swing behavior, all four Bash/Zsh SSH authentication cases, and real Vim, less, htop, and tmux sessions.
  Local Windows and Linux checks passed, and native Czech AltGr and hosted workflow execution remain open.
  Retain synthetic replay fixtures for compatibility regressions and use the sustained-output measurements to guide further painting work.

## 1. Protect files, credentials, and SSH peer identity

The security audit traced the issues below in source.
Runtime and deployment validation remain open, and the order reflects operator impact and implementation dependencies.
Close the remaining audit coverage gaps and verify installed controls separately from source checks.

1. Confine SFTP downloads to the selected local directory by accepting a single platform-safe filename and checking containment at the write boundary.
   Stage transfers and publish only on success, with exclusive creation when overwrite is disabled.
   Verify preservation of existing files on cancellation, failure, and concurrent creation, and make transfer ownership explicit when a dialog or the application closes.
2. Filter SSH library authentication events before they reach the console, file, or MCP diagnostics so password-derived values cannot leave the authentication boundary.
   Verify every sink with synthetic credentials and tighten default SSH library logging.
3. Make IPv6 host-key pins round-trip while retaining existing pins, and verify changed-key rejection for both IPv4 and IPv6.
   Show the SHA-256 fingerprint and SSH key type in the first-use prompt, default to rejection, and provide an explicit review path for a changed key.
4. Use transient input or credential references for sensitive entries and MCP tokens, and migrate existing plaintext settings before expanding credential use or persisting MCP client credentials.
   Verify profile and backup access as part of the migration.
   Restrict raw capture and handle remote echo separately from outgoing redaction.
   Protected storage and recall require the credential-storage decision described in [ADR 0015](adr/0015-sensitive-input-health-and-probes.md).

## 2. Enforce MCP authority before broader use

1. Apply live profile presets and authorization at the desktop action boundary for session reads and lifecycle operations.
   Filter MCP diagnostics by profile visibility and test that clients cannot discover or mutate sessions outside their access.
   Independently validate the late audit lead that a preset downgrade leaves an open session with stale authority, and make downgrades revoke existing authority if confirmed.
2. Bind approvals and expiring control grants to authenticated clients instead of peer addresses or caller-supplied labels.
   Check Host and Origin, bound HTTP intake and approval work, and enforce reset and revocation before queued actions run.
   Reuse the credential migration from milestone 1 before distributing a preview that persists MCP client credentials.
3. Route MCP paste and other paste-like submissions through the shared inspection, review, and encoding path.
   Recheck the grant and connection attempt after review and verify that denied or cancelled input never reaches the writer.
4. Bound remote probe output and result retention before widening probe access.
   Count output without retaining it unnecessarily, limit retained results by bytes, count, and age, and avoid retaining rejected requests.
5. Correlate command waits with the submitted operation and the current connection attempt.
   Report unknown outcomes when markers are absent and align the advertised wait argument schema with the accepted request.

## 3. Close the remaining first-preview gates

- Bound terminal escape intermediates, combining text per cell, and pending OSC 52 approvals so remote output cannot bypass the existing I/O and rendering budgets.
  Normalize remote clipboard selectors and escape record delimiters in diagnostics.
  Verify parser recovery and continued terminal responsiveness with bounded synthetic fixtures.
- Pin Command Editor and input-sequence actions to the session shown to the operator, with explicit retargeting.
  Keep explicit editor submission separate from clipboard and sequence paste review.
- Pin CI actions by commit, verify the Gradle wrapper and distribution, and add verification for resolved dependencies.
  Run the hosted Windows and Linux acceptance jobs, verify native Czech AltGr, and check the bundled Windows launcher with a fresh profile.

## 4. Make Corusco the default for new Swing workflows

- Establish typed commands, inline validation, scoped bindings, and async checks in a bounded Connect workflow.
  Migrate main-window commands as their owning workflows are extracted.
- Establish a live session inspector as the shared presentation foundation for context-aware workflows.
  Show verified connection facts separately from advisory shell observations, with freshness and provenance for working directory and command outcomes.
  Start with one operator-confirmed action, such as opening SFTP at the suggested directory.
- Use published Corusco artifacts for the normal build.
  Test Audatty as a consumer before later Corusco publication through an opt-in release check.
- Preserve the app facades as the MCP entry points and keep transport, terminal parsing, and persistence outside presentation models.

## 5. Establish shared SSH and configuration boundaries

- Centralize trust, authentication, and connection setup behind purpose-scoped shell, SFTP, and probe interfaces.
  Preserve destination, account, host-key policy, and connection-attempt identity across those interfaces.
  Add authenticated transport reuse only where identity, policy, and channel lifetime allow it.
- Keep `codex/aty-23-configuration` as a source of independently reviewable changes.
  Begin with a read-only effective-settings view for local and imported profiles, then migrate one edit group after proving legacy-settings and launch parity.
  Decide separately when existing startup-command values may execute.
- Extend the existing OpenSSH virtual source from [ADR 0019](adr/0019-modular-configuration-sources-and-tabs.md) rather than introducing a second import model.
  Surface unsupported directives and preserve source-qualified profile identity and read-only ownership.
  Treat [ADR 0023](adr/0023-improve-configuration.md) as a proposed design and recover its useful slices without implicitly accepting every deferred storage or mutation decision.
- Keep terminal correctness, Unicode and keyboard fidelity, bounded rendering and scrollback, paste inspection, and clipboard and hyperlink permissions as continuing acceptance gates.
  New workflows must preserve these gates and the module boundaries instead of creating separate policy or transport paths.

## 6. Deliver priorities A and B in dependency order

The letters identify the portfolio priority group, and the numbers retain the original portfolio rank.
They are roadmap references, not replacements for the stable identifiers in [the wishlist](wishlist.md).
`M1` through `M5` refer to the preceding milestones.
The table is the delivery order, with prerequisites before consumers and higher-priority work preferred once its dependencies are satisfied.
A prerequisite inherits the urgency of the feature it enables, so B13 moves forward for command capture and A05 moves forward for key enrollment and connection routes.
A02 is split so basic capture does not wait for semantic command integration.
Dependencies require the named contract and its acceptance evidence, not every optional adapter in a prerequisite's larger scope.
Independent slices can proceed concurrently, but a consumer must not ship before its required contract is verified.
Milestones 1 through 3 remain first-preview gates regardless of feature progress.

| Order | Item | Feature or slice | Prerequisites |
|-------|------|------------------|---------------|
| 1 | A01 | Protected credential recall | M1, M4, M5 |
| 2 | A02a | Precise terminal capture | M3 |
| 3 | B13 | Semantic command navigation | M3, M4 |
| 4 | A02b | Command-aware capture | A02a, B13 |
| 5 | A05 | Enterprise authentication interoperability | M1, M4, M5 |
| 6 | A03 | Verified public-key enrollment and rotation | M1, A05 |
| 7 | A04 | Multi-hop and proxy-aware connection routes | A05, M5 |
| 8 | A06 | Explainable OpenSSH configuration compatibility | A04, M5 |
| 9 | A07 | Actionable connection diagnostics | A04 |
| 10 | A08 | Persistent execution context and production guardrails | M3, M5, A04, B13 |
| 11 | A09 | Scalable, explainable session inventory | M4, A06 |
| 12 | A10 | Named services and a live tunnel manager | A04, A07 |
| 13 | A11 | Workspace recovery after interruption | A09, A10 |
| 14 | A12 | Host trust and key lifecycle management | A05, A06 |
| 15 | B14 | Search and attention across sessions | A02b, A09 |
| 16 | B15 | Integrated remote file and editing workflow | M1, A04, B13 |
| 17 | B16 | Structured probes and change comparisons | M2, A07, A08 |
| 18 | B17 | Parameterized operational procedures | M3, A01, A08 |
| 19 | B18 | Canary-first multi-host operations | A03, A09, B16, B17 |
| 20 | B19 | Enterprise access-gateway adapters | A07, A12 |
| 21 | B20 | Containers and Kubernetes as explicit destinations | A09, A10, B16 |
| 22 | B21 | Operator-controlled MCP assistance | M2, A08, A10, B15, B16, B17 |
| 23 | B22 | Reviewed incident evidence and handoff | A02b, A07, B16 |
| 24 | B23 | Command-line and deep-link entry points | A08, A11 |

### A01. Protected credential recall

Extend `APP-WL-002` with deliberate credential release for sudo, su, and appliance enable prompts without using the system clipboard.
Choose an approved credential provider or bounded session cache, with explicit host/account/use scope, locking, expiry, deletion, and migration behavior.
Keep settings limited to non-secret references, and verify that secret values cannot enter diagnostics, capture, presentation, or MCP payloads through the release path.
Prompt recognition may suggest an action but must not authorize disclosure or imply protection from remote echo or a compromised destination.
Evaluate the optional server-side sudo askpass companion as a follow-on to the core release workflow, with a separate protocol decision for a session-bound SSH channel, native Swing prompting, explicit user approval, cancellation, and operation when the companion is unavailable.
That companion must keep responses outside the terminal stream and must not require a privileged daemon or become mandatory for ordinary SSH use.

### A02a. Precise terminal capture

Provide stable keyboard and mouse selection of ranges, rectangles, the viewport, and bounded scrollback while output continues.
Offer deliberate soft-wrap joining, whitespace handling, plain or rich text, and a preview before file export.
Verify capture fidelity across resize, continuing output, and alternate-screen transitions without weakening OSC 52 approval or retaining raw transcripts in settings or logs.

### B13. Semantic command navigation

Extend the OSC 133, OSC 7, and bounded transcript foundations from [ADR 0014](adr/0014-phase-6-7-foundation-slices.md) and `TERM-WL-002`, `TERM-WL-003`, and `TERM-WL-015`.
Identify command/output boundaries, exit status, duration, and working directory, and support navigation between commands and failures.
Preserve source, confidence, freshness, and unknown outcomes when integration is missing or markers are incomplete.
Remote shell integration is optional and explicit, and ordinary terminals must remain usable without it.

### A02b. Command-aware capture

Build on B13 to copy or export one command, its output, or a selected group of command blocks with clear boundaries and a review preview.
Distinguish marker-backed boundaries from heuristics and retain manual selection when a reliable command range is unavailable.
Reuse A02a's capture and redaction behavior rather than introducing a separate transcript capture path.

### A05. Enterprise authentication interoperability

Add encrypted private keys, keyboard-interactive MFA, and agent-backed identities through the shared authentication contract before their consumers expand profile coverage.
Extend that contract to SSH certificates and fleet-required FIDO2, smart-card, or GSSAPI methods in compatible slices.
Show the identity and authentication destination at each step, and require explicit scope for agent forwarding.
A03 initially needs explicit identity selection and an independently verifiable key login, not completion of every hardware or SSO adapter.
Validate cancellation, retries, and separation of SSH login identity from credentials requested later by remote programs.

### A03. Verified public-key enrollment and rotation

Select or generate a key and install only its public part through an authorized connection, preserving existing entries and checking permissions and concurrent changes.
Verify a separate login using the selected key before removing an old key, and retain a recovery path while verification is incomplete.
Distinguish user-managed authorized_keys from centrally managed access and stop when installation is outside the operator's authority.
Start with one host and supported identity methods; B18 owns the later canary-first batch deployment and rotation workflow.

### A04. Multi-hop and proxy-aware connection routes

Extend `SSH-WL-005` with reusable SSH bastion chains, SOCKS and HTTP proxy traversal, and approved command-based transports.
Bind credentials, host-key checks, failures, and lifecycle ownership to each hop, and show the complete path to the destination.
Offer named alternatives for VPN-dependent environments and explicit route selection or suggestions based on network availability.
Never silently weaken trust, change destination identity, or forward a credential capability to an unrelated nested shell connection.

### A06. Explainable OpenSSH configuration compatibility

Expand the existing virtual source with an explicit compatibility matrix for Host patterns, Include, relevant Match conditions, identities, and routing directives.
Explain resolved values, ignored or unsupported settings, and local overlays without modifying externally owned definitions.
Support routing and authentication directives only when their runtime behavior is implemented and verified, and review directives that execute local commands separately.
Preserve known-host identity and existing profile launch behavior across each compatibility slice.

### A07. Actionable connection diagnostics

Extend `SSH-WL-020` and the connection-path model with per-stage and per-hop evidence for DNS, connection, proxy negotiation, host trust, authentication, channel creation, and forwarding failures.
Separate transport health from terminal rendering health and show measurement location, source, freshness, and uncertainty.
Use observed facts without hidden shell probes or guessed packet-loss claims; explicit remote measurements belong to B16.
Keep diagnostics bounded and redacted, and validate useful failure reports without exposing authentication material.

### A08. Persistent execution context and production guardrails

Extend `SSH-WL-003`, `SSH-WL-007`, `TERM-WL-006`, and `TERM-WL-016` with persistent destination, environment, account, route, and observed privilege indicators.
Distinguish verified connection facts from advisory shell observations and stale or unknown context.
Apply environment-specific paste and terminal policies through the common policy boundary, with visible target and scope before execution.
Keep identity and policy checks tied to the current session and connection attempt through review, retargeting, and reconnect.

### A09. Scalable, explainable session inventory

Extend `APP-WL-005` and the compatible configuration slices with fuzzy search, tags, favorites, inherited settings, and source-qualified profiles.
Show effective values, provenance, winning overrides, policy locks, source freshness, and offline availability.
Add read-only inventories from selected Ansible, CMDB, file, or cloud sources after the local workflow is stable, and share connection definitions independently of personal credential bindings.
Verify deterministic conflict handling, source failure, duplicate display names, and legacy profile migration before broadening sources or editing scope.

### A10. Named services and a live tunnel manager

Extend `SSH-WL-004` with named forwarding services whose lifecycle is independent of a terminal tab.
Provide start, stop, status, dependency visibility, and port-conflict handling for local, remote, and dynamic forwarding through the selected route.
Open the resulting endpoint in a browser, database tool, or external RDP/VNC client only after the tunnel is ready.
Verify ownership and cleanup across failed setup, reconnect, terminal closure, and application shutdown.

### A11. Workspace recovery after interruption

Restore named session, split, view, and tunnel layouts using source-qualified profile identities and current authorization.
Keep bounded in-memory scrollback when a session disconnects or reconnects, and persist only non-sensitive workspace metadata for application restart.
Reconnect through the intended route with understandable progress and never replay commands whose outcome is uncertain.
Distinguish restoring local workspace state from preserving remote processes, and keep native tmux session management deferred under ADR 0018.

### A12. Host trust and key lifecycle management

Extend the milestone 1 verification baseline with a known-hosts manager, host-CA support, and authenticated key rollover.
Explain changed identities using the previous key, route, verification source, and available rollover evidence.
Integrate supported OpenSSH trust data without silently accepting changed keys or replacing per-destination checks with route-level trust.
Verify legitimate rebuild and rotation workflows alongside rejection of unverified changes.

### B14. Search and attention across sessions

Search bounded terminal buffers, command blocks, session names, and tags from one view, with results linked to their exact host, session, and location.
Add temporary keyword or regex highlighting and completion or error indicators when semantic evidence supports them.
Extend `APP-WL-006` previews without exposing hidden or unauthorized sessions through search results.
Bound indexing and search work and verify useful navigation under sustained output.

### B15. Integrated remote file and editing workflow

Extend SFTP and `APP-WL-001` with reviewed working-directory following, drag-and-drop transfers, progress and resume where supported, and local editing with a reviewed upload.
Reuse the established route, trust policy, and identity while keeping the remote destination visible.
Detect remote changes before replacement and preserve existing files across failed, cancelled, or conflicting transfers.
Treat shell-reported directories as advisory and retain manual navigation when provenance or host identity does not match.

### B16. Structured probes and change comparisons

Extend `SSH-WL-009` and `SSH-WL-016` with explicit bounded checks for service state, versions, configuration facts, and resource health.
Use no-PTY execution and compare structured results with previous observations or another explicitly selected host.
Retain timestamp, source, scope, and uncertainty, with byte, count, and age limits for result history.
Do not retain raw probe output in settings or logs, and validate cancellation, timeouts, parse failures, and unknown outcomes before expanding probe catalogs.

### B17. Parameterized operational procedures

Combine `APP-WL-001` and `APP-WL-004` into shared snippets, typed parameters, reusable input sequences, and controlled expect-style interactions.
Preview the command and destination, keep secrets as scoped references, and pin execution to the reviewed session.
Support appliance menus and repeated runbooks while keeping every execution step visible and subject to the same paste and authorization policies.
Verify quoting, cancellation, changed context, and partial execution without turning prompt matching into permission to release a credential.

### B18. Canary-first multi-host operations

Deliver `SSH-WL-014` by freezing and reviewing the target set, running a canary, inspecting structured results, and then proceeding with bounded concurrency.
Reuse B17 procedures and B16 evidence, and apply the same model to A03 key enrollment and rotation.
Track each host separately, stop on defined conditions, and distinguish completed, failed, and unknown outcomes.
Require explicit recovery decisions after partial completion rather than blind replay or unrestricted keystroke broadcasting.

### B19. Enterprise access-gateway adapters

Add fleet-selected integrations such as Teleport, AWS SSM, Azure Bastion, GCP IAP, or Boundary through their supported connection and credential mechanisms.
Reuse route, authentication, host-trust, and diagnostic contracts while making login expiry, prerequisites, and connection ownership visible.
Keep transport and identity differences explicit instead of assuming that every gateway supplies SSH certificates or unrestricted channels.
Qualify each adapter against its actual permitted operations before advertising it for shell, file, probe, or forwarding workflows.

### B20. Containers and Kubernetes as explicit destinations

Deliver `SSH-WL-018` with visible host, cluster/context, namespace, pod, and container identity for shells, logs, and service forwards.
Reuse inventory, named services, and bounded probes while distinguishing discovered facts from operator-selected destinations.
Revalidate ephemeral workload identity before acting and treat replacement as a new destination rather than a continuation of the old instance.
Keep privilege changes and nested contexts visible without requiring any particular access-gateway adapter.

### B21. Operator-controlled MCP assistance

Extend the existing [ADR 0017](adr/0017-comprehensive-mcp-agent-control-surface.md) foundation only after milestone 2's authority checks and each exposed human workflow are verified.
Expose useful structured inspection, probes, procedures, file operations, and forwarding through app facades with the same destination checks, paste policy, redaction, and bounded results.
Require short-lived scoped control grants, visible ownership, revocation before queued actions execute, and structured audit metadata.
Keep credential release operator-mediated and configuration mutation subject to its own future ADR, and verify that denied or expired operations cannot reach their execution boundary.

### B22. Reviewed incident evidence and handoff

Assemble selected commands, reviewed output excerpts, connection context, diagnostic and probe summaries, timestamps, and operator notes into an export preview.
Reuse the capture and semantic boundaries, and require deliberate review and redaction before sharing or writing the selected artifact.
Keep operation audit metadata separate from terminal content and retain the prohibition on unrestricted raw transcript logging.
Bound retained evidence and verify that credentials and unrelated or unauthorized sessions cannot enter an export through automatic collection.

### B23. Command-line and deep-link entry points

Open saved connections, named services, or workspaces from scripts, tickets, documentation, and IDEs through the same configuration resolution and app facades as desktop navigation.
Make the destination visible and treat command-bearing links as execution requests requiring deliberate review.
Preserve normal authentication and host-key checks, and reject stale or ambiguous profile references without silently retargeting.
Verify URI and argument handling, existing-instance dispatch, cancellation, and workspace restoration without introducing a second execution-policy path.

## Delivery boundaries

Each slice must retain the existing module separation, update affected configuration documentation, and provide focused success, failure, cancellation, and stale-session evidence before dependent work ships.
Stop dependent delivery on an identity, authorization, secret-handling, or migration regression and retain the last verified behavior without weakening policy as a fallback.
Keep legacy configuration and launch parity until a migration is explicitly validated, with recovery and backup handling consistent with milestone 1.
This roadmap orders proposed work and does not mark any new feature or deferred ADR as implemented or accepted.
Priority C features remain outside this queue, including native tmux integration in the later phase defined by [ADR 0018](adr/0018-deferred-tmux-roadmap-and-next-wave.md).
