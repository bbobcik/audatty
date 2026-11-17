# ADR 0028: Gradle boundaries and internal dependency refactoring

## Status

Proposed

## Date

2026-11-17

## Context

The architecture review covered all ten Gradle projects at source revision `a8c19bf`.
The app contains 304 Java source files, with 191 directly in `cz.auderis.audatty.app`.
The 5,679-line `MainWindowFactory` assembles the desktop and still coordinates workspace placement, session activation and retirement, and saved connection admission.
These workflows already have supporting modules, but their state and the order in which it changes are spread between those modules and the factory.

The Gradle production dependency graph is acyclic.
Within the compiled main source sets, the review found 2,184 directed dependencies between 573 authored Java files and 15 groups of mutually dependent files.
All 15 groups are internal to `:app`, `:ssh`, or `:settings`.
The largest groups contain 15 SSH connection and authentication files and six SFTP files.
`MainWindowFactory` has the largest outgoing dependency count, with 234 direct and 472 transitive dependencies on other authored files.
The three largest incoming counts belong to `ResizableOptionPane` (36), `SshConnectionParameters` (29), and `OperationDiagnostics` (28), reflecting reuse of shared contracts or helpers.

Ripwire 0.6.10 marked 845 Java files as `no_file_edges` across the repository, including test source sets.
Its Java file cycle count, fan-in ranking, graph shape, normalized cumulative dependency count, and propagation cost are therefore unavailable for this review.
Gradle verified the main classes, and JDK 25 `jdeps` supplied the compiled class references for the Java graph.
The file metrics collapse nested classes into their authored source files and exclude generated files and 22 package descriptors without class output.
Reachability is the percentage of ordered pairs of distinct authored files connected by a directed path and was 4.75% across the full Java file graph.
The compiled graph excludes reflection and source-only relationships that leave no class reference.

## Decision

Preserve the existing Gradle projects and their allowed dependency directions.
Refactor one internal workflow at a time by moving its decisions and state to the same owner, then place implementation details near that owner and make them package-private where possible.
Keep behavior, persisted formats, protocol contracts, authorization, and diagnostics stable during each structural change.
Make behavior changes and CI adoption separately reviewable.

### Findings and mitigation by Gradle project

The dependency column lists permitted direct project edges on the main classpath of each project.
The cycle column counts strongly connected groups of authored files, with the largest group shown where relevant.

| Gradle project | Java source files | Internal cycle groups | Main project dependencies | Mitigation |
| --- | ---: | ---: | --- | --- |
| `:app` | 304 | 8, largest 3 files | `:mcp:api`, `:mcp:server`, `:settings`, `:ssh`, `:terminal:core`, `:terminal:swing` | Give workspace placement, session lifecycle, and saved connection admission explicit ownership. |
| `:mcp:api` | 44 | 0 | None | Keep DTOs, endpoint descriptors, and app facade contracts independent of desktop and runtime implementation types. |
| `:mcp:processor` | 2 | 0 | `:mcp:api` | Keep the processor on the compiler path and add compiler diagnostics coverage when schema validation next changes. |
| `:mcp:server` | 11 | 0 | `:mcp:api`, `:settings` | Narrow runtime configuration to MCP-specific settings and verifier persistence while preserving existing authorization behavior. |
| `:settings` | 73 | 3, largest 2 files | None | Resolve effective values and provenance together and give inventory snapshot validation a single owner. |
| `:ssh` | 80 | 4, largest 15 files | `:terminal:core` | Break connection and authentication back-dependencies, then remove the reverse dependencies in SFTP. |
| `:support:test-utils` | 2 | 0 | None | Keep the Swing EDT helper available to test and acceptance-test sources only. |
| `:terminal:core` | 41 | 0 | None | Keep the parser, model, and renderer-independent inspection together and preserve the existing terminal size contract. |
| `:terminal:swing` | 29 | 0 | `:terminal:core` | Keep the full reviewed-paste operation together and preserve the app's current-target and write guards. |
| `:terminal:sim` | 9 | 0 | `:terminal:core`, `:terminal:swing` | Keep the simulator and throughput benchmark as standalone developer tooling. |

`:app` uses `:mcp:processor` through `annotationProcessor` and `:support:test-utils` through `testImplementation`.
`:ssh` uses `:terminal:swing` through `integrationTestImplementation`.
Preserve those scopes and keep `:terminal:sim` out of production dependencies.
The `:ssh` production dependency on terminal core is currently confined to `TerminalSize` and is intentional.
The `:mcp:server` settings dependency is currently intentional even though the server reads a wider settings object than it needs.
See the [Gradle project inventory](../../settings.gradle#L44), [app build](../../app/build.gradle#L81), [SSH build](../../ssh/build.gradle#L27), and [MCP server build](../../mcp/server/build.gradle#L2).

### Desktop workflow ownership

1. **Workspace placement.** Move stable display capture, fallback selection, deferred docking, queued saves, and window recovery behind the existing workspace arrangement logic.
   Complete this slice when one owner holds the display transition state and a deterministic test can drive capture, recovery, and a pending save together.
   Keep startup geometry restoration connection-free, preserve live SSH transports during placement changes, and retain dirty draft protections.
   Reuse `WorkspaceArrangementControllerTest`, `WindowPositionRecoveryAcceptanceTest`, and `WorkspaceLayoutRestoreAcceptanceTest`.
   See [display transitions](../../app/src/main/java/cz/auderis/audatty/app/MainWindowFactory.java#L4691) and [ADR 0026](0026-session-workspace-and-windowing.md).
2. **Session lifecycle.** Give `SessionWorkspace` ownership of activation, dock and detach transitions, and retirement ordering around the exact runtime session ID.
   Keep tree selection, committed session selection, and keyboard focus distinct, including for authorized MCP selection and delayed connection readiness.
   Reuse `SessionFocusAcceptanceTest` and `DetachedSessionAcceptanceTest`, and exercise failed retirement cleanup through the production lifecycle.
   Recheck consumers of `MultiSessionCoordinator` before removing it and move relevant test coverage onto the actual desktop path.
   See [activation](../../app/src/main/java/cz/auderis/audatty/app/MainWindowFactory.java#L1435) and [retirement](../../app/src/main/java/cz/auderis/audatty/app/MainWindowFactory.java#L2792).
3. **Saved connection admission.** Centralize source-qualified resolution, inventory freshness, and revalidation of the effective target after review.
   Carry each caller's authority through the common path, including revocable MCP permissions and the distinct review rules for direct launches and workspace slots.
   Reuse `FileInventorySourcesTest`, `WorkspaceLayoutRestoreAcceptanceTest`, and `AppMcpLifecycleAuthorityTest` for stale sources, replaced profiles, and revoked permission.
   See [saved connection resolution](../../app/src/main/java/cz/auderis/audatty/app/MainWindowFactory.java#L4325), [ADR 0017](0017-comprehensive-mcp-agent-control-surface.md), and [ADR 0023](0023-improve-configuration.md).
4. **App package dependencies.** Let composition supply desktop configuration and logging inputs to remove dependencies back into the root package.
   Treat the configuration assembler and GUI as one workflow during that change, and give semantic observations a one-way path into feature policy.
   Validate draft handling, diagnostic output, and policy decisions through their existing callers.
   See [configuration assembly](../../app/src/main/java/cz/auderis/audatty/app/config/ConfigurationPanelAssembler.java) and [semantic observations](../../app/src/main/java/cz/auderis/audatty/app/semantic/DefaultSessionSemanticModel.java).

### Transport, settings, and MCP

- **SSH connection and authentication.** Place transport-neutral purpose and destination data with the prompt contract, and give the shared interruption check a lower-level owner.
  The current prompt contract refers to the authentication implementation, which also reaches back into connection setup for interruption handling.
  Recompute the 15-file cycle after each slice and verify reviewed routes, host verification, prompt cancellation, and transport cleanup with the existing SSH tests.
  See [prompt destination](../../ssh/src/main/java/cz/auderis/audatty/ssh/SshAuthPrompt.java#L12) and [authentication](../../ssh/src/main/java/cz/auderis/audatty/ssh/SshSessionAuthentication.java#L72).
- **SSH SFTP.** Give remote file metadata conversion a lower-level owner and share digest creation between planning and execution.
  The remote filesystem currently calls the top-level transfer implementation for metadata, and the copy engine calls the planner for its digest.
  Recompute the six-file cycle and retain the existing copy, staging, publication, access-preservation, and cancellation tests.
  See [remote filesystem](../../ssh/src/main/java/cz/auderis/audatty/ssh/SftpFileSystem.java#L164), [copy engine](../../ssh/src/main/java/cz/auderis/audatty/ssh/SftpCopyEngine.java#L122), and [ADR 0012](0012-phase-5-network-power-features.md).
- **Effective settings and inventory.** Resolve values and origins in one pass, derive the display-safe explanation from that result, and replace the app's synthetic profile for ancestor-only editor values.
  In a separate small slice, put the shared snapshot limit with the inventory data invariant so the snapshot need not depend on its reader.
  Verify precedence, explicit overrides equal to inherited values, font resets, group-move comparisons, inventory size limits, and private-key redaction before changing configuration semantics.
  See [effective settings](../../settings/src/main/java/cz/auderis/audatty/settings/EffectiveConnectionSettings.java), [explanation](../../settings/src/main/java/cz/auderis/audatty/settings/EffectiveConnectionExplainer.java), and [inventory snapshot](../../settings/src/main/java/cz/auderis/audatty/settings/inventory/FileInventorySnapshot.java).
- **MCP runtime and configuration.** Narrow the application settings read in `DefaultMcpRuntime` to the MCP-specific configuration the listener needs and preserve the verifier persistence seam.
  Keep settings-backed adapters in the existing app or settings composition until the narrower dependency is in use.
  Verify startup, restart, loopback authorization, verifier persistence, and denial diagnostics through the existing runtime and protocol tests.
  Consider tightening the `:mcp:server` project rule once the implementation no longer needs to reference `:settings` directly.
  See [MCP runtime](../../mcp/server/src/main/java/cz/auderis/audatty/mcp/server/DefaultMcpRuntime.java#L80) and [ADR 0006](0006-mcp-subsystem.md).

### Follow-up workflow slices

- **Shell timeout.** Keep deadlines, hold acknowledgement, and tmux cancellation with their owning connection attempt.
  Test a replacement attempt and late acknowledgement during teardown while preserving the protocol and guarded writes.
  See [timeout and hold handling](../../app/src/main/java/cz/auderis/audatty/app/session/ShellTimeoutProtection.java#L119) and [ADR 0027](0027-shell-timeout-prompt-protocol.md).
- **SFTP dialog.** Deepen the request, revalidation, and enqueue flow shared by button, keyboard, and drag entry points while keeping the queue dialog-owned and retaining independent authenticated SFTP transports.
  Exercise endpoint loss during review and navigation after enqueue through the copy workflow.
  See [copy request preparation](../../app/src/main/java/cz/auderis/audatty/app/gui/sftp/SftpTransferDialog.java#L207) and the [two-pane SFTP design](../../docs/superpowers/specs/2026-11-17-sftp-dialog-design.md).
- **Reviewed paste.** Localize inspection, editable review, reinspection, encoding, and sanitized activity in terminal Swing.
  Keep app authorization and final write validation and verify edited content, lost target authority, and bracketed paste through the real dispatch path.
  See [reviewed paste dispatch](../../terminal/swing/src/main/java/cz/auderis/audatty/terminal/swing/TerminalPanel.java#L823), [ADR 0008](0008-sensitive-password-entry.md), and [ADR 0010](0010-input-sequence-replay.md).

### Enforcement and rollout

Use the table as a direct Gradle project allowlist, check the special source-set scopes separately, and check compiled Java references for illegal project and desktop dependencies.
Disallow AWT, Swing, and JavaFX references from `:terminal:core`, `:ssh`, `:settings`, and `mcp:*`.
A draft check of 77 denied project pairs found zero production Gradle or compiled Java violations, and the desktop reference check found no violations.
Negative controls verified rejection of `:terminal:core` depending on `:app` and of `:app` using `:support:test-utils` in production.
Repeat the positive and negative checks when adopting a CI gate and require each failure to identify a concrete edge and its owner.
Introduce internal package rules after the corresponding reverse dependencies have been removed and the permitted directions are clear.

Start with workspace placement, followed by session lifecycle and saved connection admission in that order.
The SSH cycle work and effective settings work can proceed independently of those desktop changes.
For each change, compare the relevant cycle or dependency counts and run focused tests through the production entry points.
Keep each structural slice independently revertible while persisted data and protocols remain compatible.
Stop and revert a slice if it changes ownership or ordering at a live transport, authorization, or persistence seam without equivalent behavior tests.

## Consequences

The current Gradle split continues to express transport, settings, terminal, desktop, and MCP responsibilities.
The desktop factory should have a smaller dependency surface as workflows gain ownership, and the SSH and settings modules can be improved without adding projects.
A Java-aware check adds CI work and needs maintenance when project scopes or intended dependencies change.
The proposed refactors need no settings migration or protocol rollout.

## Validation

The review ran `classes --offline` with the Gradle wrapper and analyzed all ten `build/classes/java/main` directories using `jdeps -verbose:class -filter:none --ignore-missing-deps`.
To repeat the baseline, resolve classes back to `SourceFile`, group sources by Gradle project, and count directed edges and strongly connected groups across authored files.
Use the Gradle declarations in parallel to preserve compile-time, runtime, and test scope distinctions.
The review inspected existing tests without running them.
