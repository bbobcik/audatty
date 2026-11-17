# Audatty Dependency Refactoring Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Move workflow state and decisions behind their existing owners, remove the identified reverse dependencies, and make the Gradle project rules executable.

**Architecture:** Keep all ten Gradle projects and refactor each workflow through its existing production entry points. Complete workspace placement, session lifecycle, and saved connection admission in that order, with independent SSH, settings, and verification tracks.

**Tech Stack:** Java 25, Swing, Guice, Apache MINA SSHD, Gradle, JDK `jdeps`, JUnit Jupiter, and AssertJ.

**Spec:** [ADR 0028 — Gradle boundaries and internal dependency refactoring](../../../doc/adr/0028-gradle-boundaries-and-internal-dependency-refactoring.md).

## Global Constraints

- Preserve the existing Gradle projects and their allowed dependency directions.
- Keep behavior, persisted formats, protocol contracts, authorization, and diagnostics stable during each structural change.
- Make behavior changes and CI adoption separately reviewable.
- Preserve SSH host verification and authentication, paste inspection, sensitive input, MCP authorization, redaction, and audit.
- Keep Swing operations on the EDT, SSH and file I/O off it wherever the existing flow runs them in the background, and existing attempt and generation checks at dispatch.
- Keep `:app` → `:mcp:processor` in `annotationProcessor`, `:app` → `:support:test-utils` in `testImplementation`, and `:ssh` → `:terminal:swing` in `integrationTestImplementation`.
- Keep Java 25 and the existing wrapper, dependency catalog, main class, and configuration cache behavior.
- Keep changed component contracts and their source links current under `doc/components/` and use one sentence per line in Markdown.

## Review Focus

1. A transient monitor unplug returns to the prior setup while a save waits, and only stable recovered geometry may be saved (Task 1).
2. Closing one of two same-profile sessions fails asynchronously, and the failed row must keep its identity without restoring MCP access or disturbing the sibling (Task 2).
3. Effective settings change while a saved-connection review is open, and connector dispatch must reject the stale target even if the profile ID stays the same (Task 3).
4. A new connection attempt starts while an old tmux cancellation awaits acknowledgement, and its state and input guard must survive the old callback (Task 12).
5. A copy loses its pinned endpoint in the review dialog or the pane navigates after enqueue, and only a job with an invalid endpoint may be rejected (Task 13).

---

## File map and execution order

Use the prefixes below to resolve the exact paths in each task.

| Prefix | Path |
| --- | --- |
| `app`, `app-test`, `app-swing` | `app/src/main/java/cz/auderis/audatty/app`, `app/src/test/java/cz/auderis/audatty/app`, `app/src/acceptanceTest/java/cz/auderis/audatty/app` |
| `ssh`, `ssh-test` | `ssh/src/main/java/cz/auderis/audatty/ssh`, `ssh/src/test/java/cz/auderis/audatty/ssh` |
| `settings`, `settings-test` | `settings/src/main/java/cz/auderis/audatty/settings`, `settings/src/test/java/cz/auderis/audatty/settings` |
| `mcp-server`, `mcp-test` | `mcp/server/src/main/java/cz/auderis/audatty/mcp/server`, `mcp/server/src/test/java/cz/auderis/audatty/mcp/server` |
| `swing`, `swing-test` | `terminal/swing/src/main/java/cz/auderis/audatty/terminal/swing`, `terminal/swing/src/test/java/cz/auderis/audatty/terminal/swing` |

| Track | Tasks | Ownership and integration |
| --- | --- | --- |
| Desktop | 1 → 2 → 3 → 4, then 5 and 6 | Workspace/display state, runtime session identity, admitted connection targets, configuration UI, logging, and semantic policy inputs. |
| SSH | 7 → 8 | Connection/authentication dependencies, then SFTP filesystem and copy dependencies. |
| Settings | 9 and 10 | Resolution and inventory are independent, but land Task 9's `MainWindowFactory` edits after Task 3. |
| MCP | 11 | Listener settings input and verifier persistence. |
| Desktop follow-ups | 12, 13, and 14 | Keep changes to `TerminalSessionCoordinator` serial with Tasks 6 and 14, and keep Task 13 serial with Task 8 if their SFTP validation changes overlap. |
| Enforcement | 15 → 16, then 17 | The Java-aware project gate is independent of the refactors. Add internal direction rules only after the corresponding fixes land. |

### Execution and evidence

- Run `audenv recommend test --project .` and use the current `project-compact` route with the listed Gradle arguments. For targeted Windows runs, the repository's compact wrapper supports `.\.machine_env\run-compact.ps1 <label> .\gradlew.bat <arguments>`.
- Run `:app:swingAcceptanceTest` with the stated filters on a live desktop. Run `:ssh:integrationTest` through the current verified container context for the transport slice and retain any physical monitor or live SSH checks separately.
- Use existing tests first for characterization. For a new interface, the first run can fail because the interface is absent. For an existing behavior that already passes, record the green baseline and keep the same assertions through the move.
- If a new characterization exposes a pre-existing behavior bug, record it and keep its repair and its regression test separately reviewable from the structural commit.
- A passing run shows `BUILD SUCCESSFUL`, at least one executed test for each requested filter, and no unexplained skips. Keep the complete log path and test counts for each task.
- For before-and-after structure checks, run `classes` for the reviewed checkout, then JDK 25 `jdeps -verbose:class -filter:none --ignore-missing-deps` with all ten `build/classes/java/main` directories as inputs. Compare the targeted class edges and, where called for, group nested class edges by `SourceFile` and recompute strongly connected source groups as in the ADR. Record generated classes separately. Use Ripwire as supporting evidence where it resolves the edges.
- Before changing an owner, record its current state and ordering contract in a focused test. Stop a slice if equivalent behavior cannot be shown at a live transport, authorization, or persistence seam. Revert that slice's commit independently and rerun its focused tests.
- Stage only task-owned paths or hunks and commit each task with the executing ticket prefix, for example `<ticket> Move workspace placement decisions`. Preserve the existing root `build.gradle` version edit if it is still present, including when Task 15 stages Gradle wiring.

## Desktop workflow track

### Task 1: Consolidate workspace placement

**Files** — Modify `app/WorkspaceArrangementController.java` and `app/MainWindowFactory.java`. Test `app-test/WorkspaceArrangementControllerTest.java`, `app-swing/WindowPositionRecoveryAcceptanceTest.java`, `app-swing/WorkspaceLayoutRestoreAcceptanceTest.java`, and `app-swing/WorkspaceStartupAcceptanceTest.java`.

**Interfaces** — Keep `WorkspaceArrangement` and `DisplaySetupMonitor` as inputs. Add package-private `void captureStable(DisplaySetup setup, boolean immediate)`, `void switchSetup(DisplaySetup previous, DisplaySetup current)`, `void recoverStableSetup()`, `void resetWindowPositions()`, `void saveWhenSettled(boolean settled, Runnable save)`, and `void apply(WorkspaceArrangement arrangement, boolean showMain, boolean selectMain)` to `WorkspaceArrangementController`. Supply current display observations, window and dialog effects, and anonymous persistence from the desktop wiring. Keep the existing `activate`, `destination`, `acknowledge`, and `prepareSave` contracts.

- [ ] Add `savesOnceAfterRecoveryAndTwoMatchingCaptures` with a mutable fake display sample and logged effects. Capture the original arrangement, queue a save while unsettled, recover the original setup, and provide two matching captures. Assert `assertThat(saveCount.get()).isEqualTo(1)` after the second capture and `assertThat(savedArrangement.get()).isEqualTo(original)`. Before the second capture assert zero saves.
- [ ] Run `:app:test --tests '*WorkspaceArrangementControllerTest'` and record the missing placement seam or the characterization baseline.
- [ ] Move `lastStableArrangement`, `pendingArrangement`, the pending save, deferred dock decisions, and the manual recovery sequence to the controller. Preserve the pre- and post-capture display checks, cached/saved/fallback preference, one deferred save slot, and focus-safe parking. Keep `MainWindowFactory` responsible for wiring the display monitor, recovery shortcut, and Swing effects.
- [ ] Rerun the unit filter and run `:app:swingAcceptanceTest --tests '*WindowPositionRecoveryAcceptanceTest' --tests '*WorkspaceLayoutRestoreAcceptanceTest' --tests '*WorkspaceStartupAcceptanceTest'`. Confirm startup opens zero sessions and modal recovery and reparenting retain the same live transport.
- [ ] Record reduced placement ownership in `doc/components/app/gui/shell.md` and commit `Move workspace placement decisions`.

### Task 2: Move session lifecycle to SessionWorkspace

**Files** — Modify `app/SessionWorkspace.java`, `app/MainWindowFactory.java`, and `app/SwingSessionLifecycleDelegate.java`. Test `app-test/SessionWorkspaceTest.java`, `app-swing/SessionFocusAcceptanceTest.java`, `app-swing/DetachedSessionAcceptanceTest.java`, and `app-swing/SessionWorkspaceToolsAcceptanceTest.java`. Check `app/MultiSessionCoordinator.java` and `app-test/MultiSessionCoordinatorTest.java` for retirement after parity.

**Interfaces** — Add `void register(ActiveSessionNode session)`, `Optional<ActiveSessionNode> findSession(String runtimeId)`, `boolean activate(ActiveSessionNode session, boolean requestKeyboardFocus)`, `boolean detach(ActiveSessionNode session, WindowPlacement placement, boolean requestKeyboardFocus)`, `boolean reattach(ActiveSessionNode session, boolean requestKeyboardFocus)`, and `CompletionStage<Void> retire(ActiveSessionNode session)` to `SessionWorkspace`. Supply editor, window, registry, and tree effects from desktop wiring. Keep the mounted/committed session queries and provide `List<CompletionStage<Void>> retiring()` to shutdown. Keep the authorized MCP delegate contract `run(Action, String, String, BooleanSupplier)`.

- [ ] Add `failedRetirementKeepsOnlyTheFailedRowAndDoesNotReselectIt` using two active nodes for one saved profile and a controllable close future. Assert `assertThat(workspace.findSession(first.id)).isEmpty()`, `assertThat(workspace.findSession(second.id)).contains(second)`, and no row-removal effect for `first` after its future fails. Assert the existing failure state and `SESSION_CLEANUP_FAILED` reach the visible status and log.
- [ ] Run `:app:test --tests '*SessionWorkspaceTest'` and confirm the new lifecycle test awaits the workspace interface.
- [ ] Move the live session set, retirement stages, activation, and dock/detach ordering with the mounted and committed state. Keep cleanup idempotent and finish UI effects on the EDT. Install the MCP delegate using the shared workspace and narrow open/reconnect callbacks to remove its dependency on `MainWindowFactory`. Keep the operator's close confirmation in its existing path and refresh action state after retirement is requested. Retain no-focus selection, reports from transport readiness, full-screen exit, and per-session draft ownership.
- [ ] Rerun the unit filter and run `:app:swingAcceptanceTest --tests '*SessionFocusAcceptanceTest' --tests '*DetachedSessionAcceptanceTest' --tests '*SessionWorkspaceToolsAcceptanceTest'`. Before deleting `MultiSessionCoordinator`, recheck production and published consumers and map its independent-session and disposal cases to the actual lifecycle. Delete its separate model/test only after parity and zero consumers are confirmed.
- [ ] Update `doc/components/app/README.md` for the new owner and commit `Move desktop session lifecycle ownership`.

### Task 3: Share saved connection admission

**Files** — Create `app/SavedConnectionAdmission.java` and `app-test/SavedConnectionAdmissionTest.java`. Modify `app/MainWindowFactory.java` and `app/SwingSessionLifecycleDelegate.java`. Reuse `app-test/AppMcpLifecycleAuthorityTest.java`, `app-test/FileInventorySourcesTest.java`, `app-swing/WorkspaceLayoutRestoreAcceptanceTest.java`, and `app-swing/FileInventoryAcceptanceTest.java`.

**Interfaces** — Add `Decision resolve(ConnectionNodeKey key, BooleanSupplier permitted)` and `Status revalidate(Target target)` to `SavedConnectionAdmission`. Use `Decision(Status status, Optional<Target> target)`, `Status` values `CURRENT`, `UNAVAILABLE`, `STALE`, `CHANGED`, and `DENIED`, and a target containing the resolved server identity, saved profile, effective settings, environment, and permit. Resolve the same source-qualified row on every recheck. Retain `MainWindowFactory.reviewConnection(JFrame, ConnectionOpenIntent, boolean)` for existing Swing workflows.

- [ ] Add parameterized `rejectsStaleOrRevokedTargets` using real admission with fake source lookups. Call `revalidate` after changing an effective ancestor, the inventory generation, or the permit, and assert `CHANGED`, `STALE`, or `DENIED` respectively. In `WorkspaceLayoutRestoreAcceptanceTest`, add `rejectsChangedEffectiveSettingsBeforeConnectorDispatch` using a pending review and the existing connector counter. Change an ancestor while retaining the same profile ID, accept review, and assert `assertThat(connectorCalls.get()).isZero()`.
- [ ] Run `:app:test --tests '*SavedConnectionAdmissionTest'` and confirm the new interface is the missing piece.
- [ ] Move source-qualified lookup and snapshot revalidation from the factory into admission. Pass only an admitted target plus caller permission to saved-profile opening. Recheck around review, asynchronous authentication, and the existing connector dispatch. Keep origin-specific review, authorization, diagnostic messages, and temporary/explicit connection handling in their existing paths.
- [ ] Run `:app:test --tests '*SavedConnectionAdmissionTest' --tests '*FileInventorySourcesTest' --tests '*AppMcpLifecycleAuthorityTest'` and `:app:swingAcceptanceTest --tests '*WorkspaceLayoutRestoreAcceptanceTest' --tests '*FileInventoryAcceptanceTest'`. Verify available profile and source diagnostics retain the same safe reason and recovery text in the relevant log.
- [ ] Update `doc/components/app/gui/connection.md` and commit `Centralize saved connection admission`.

### Task 4: Remove configuration UI dependencies back to composition

**Files** — Move `app/gui/config/SettingsTabs.java` to `app/gui/SettingsTabs.java`. Modify `app/config/ConfigurationEditorPanel.java`, `app/config/ConfigurationPanelAssembler.java`, `app/gui/config/MainWindowConfigurationController.java`, `app/gui/config/MainWindowConfigurationPanelFactory.java`, `app/InputSequenceCatalogEditor.java`, `app/PreferencesDialog.java`, and `app/MainWindowFactory.java`. Test `app-test/config/ConfigurationPanelAssemblerTest.java`, `app-swing/ConfigurationDraftAcceptanceTest.java`, and `app-swing/InputSequenceDraftAcceptanceTest.java`.

**Interfaces** — `ConfigurationEditorPanel.SequenceEditor` exposes `JComponent view()`, `boolean hasDraft()`, `void discardDraft()`, and `boolean canLeave()`. Use `setSequenceEditor(SequenceEditor editor)` and return that type from `MainWindowConfigurationController.inputSequences(JFrame)`. Preserve the existing nullable no-catalog result. The root catalog implements the contract and returns its current panel from `view()`.

- [ ] Add `sequenceDraftVetoKeepsTheCurrentEditor` to the assembler test using the sequence editor contract. Assert `assertThat(editor.isDirty()).isTrue()` and `assertThat(editor.canLeave()).isFalse()` while the fake rejects leaving.
- [ ] Run `:app:test --tests '*ConfigurationPanelAssemblerTest'` and record the missing interface or current behavior coverage.
- [ ] Supply the catalog through the composition callback and move `SettingsTabs` to the shared GUI package. Retain tab order, accessibility names, scroll behavior, and the single Save/Revert controls.
- [ ] Run `:app:test --tests '*ConfigurationPanelAssemblerTest' --tests '*ConfigurationEditTest'` and `:app:swingAcceptanceTest --tests '*ConfigurationDraftAcceptanceTest' --tests '*InputSequenceDraftAcceptanceTest'`. Verify `app.config` and `app.gui.config` have no new references to the root catalog type.
- [ ] Update `doc/components/app/config.md` and `doc/components/app/gui/config.md` and commit `Decouple configuration drafts from desktop composition`.

### Task 5: Supply the log directory at startup

**Files** — Modify `app/logging/AudattyLogging.java` and `app/AudattyApplication.java`. Test `app-test/SshTelemetrySinksTest.java` and `app-swing/LauncherFailureAcceptanceTest.java`.

**Interfaces** — `public static synchronized void AudattyLogging.bootstrap(Path logDirectory)`. `AudattyApplication` supplies `ApplicationPaths.audattyHome().resolve("logs")`.

- [ ] Adapt the telemetry test to pass `@TempDir` and assert exactly one `audatty-*.log` in the supplied directory on bootstrap, with the existing redaction assertions for the file and buffer sinks. Use an isolated JVM if another test has bootstrapped logging.
- [ ] Run `:app:test --tests '*SshTelemetrySinksTest'` and record the current bootstrap contract or characterization result.
- [ ] Move path selection to startup composition. Preserve the existing file naming, bootstrap idempotence, and sanitized sinks.
- [ ] Run `:app:test --tests '*SshTelemetrySinksTest' --tests '*LogRedactorTest' --tests '*InternalLogBufferTest'` and `:app:swingAcceptanceTest --tests '*LauncherFailureAcceptanceTest'`. Verify the compiled `AudattyLogging` → `ApplicationPaths` edge is absent.
- [ ] Update `doc/components/app/logging.md` and commit `Supply the log directory from startup`.

### Task 6: Project semantic observations into policy

**Files** — Modify `app/semantic/DefaultSessionSemanticModel.java`, `app/policy/SessionPolicyContext.java`, and `app/TerminalSessionCoordinator.java`. Remove `app/policy/SessionPolicyContextSource.java` after moving its sole implementation and callers. Update tests in `app-test/semantic/DefaultSessionSemanticModelTest.java` and `app-test/policy/DefaultTerminalFeaturePolicyServiceTest.java`.

**Interfaces** — Add `public static SessionPolicyContext from(SessionSemanticSnapshot snapshot)` in `SessionPolicyContext`. Keep `SessionSemanticStateSource.snapshot()` and existing policy methods. Preserve distinct local-activity and heuristic kinds in encounter order.

- [ ] Move the existing policy context assertions onto the new adapter and add `mapsHostMismatchAndDistinctLocalActivityKinds`. Assert `assertThat(context.currentDirectoryHostMismatch()).isTrue()` and `assertThat(context.recentLocalActivityTypes()).containsExactly(activityType.name())` for a snapshot containing two events of that type.
- [ ] Run `:app:test --tests '*DefaultTerminalFeaturePolicyServiceTest' --tests '*DefaultSessionSemanticModelTest'` and confirm the missing projection interface.
- [ ] Move context projection into the policy package. Have the session coordinator hand one coherent semantic snapshot to the adapter for paste, hyperlink, and remaining policy calls. Keep the observed values, policy defaults, and recorded decisions stable.
- [ ] Rerun those filters with `--tests '*TerminalSessionCoordinatorTest'`. Verify there are no compiled `app.semantic` → `app.policy` edges.
- [ ] Update `doc/components/app/semantic.md` and `doc/components/app/policy.md` and commit `Project semantic observations into feature policy`.

## SSH and settings tracks

### Task 7: Break SSH connection and authentication back-dependencies

**Files** — Create `ssh/SshConnectionPurpose.java` and `ssh/SshInterruption.java`. Modify `ssh/SshAuthPrompt.java`, `ssh/SshSessionAuthentication.java`, `ssh/SshConnectionBinding.java`, `ssh/SshKeyEnrollmentService.java`, `ssh/ApacheMinaSshConnectionSetup.java`, `ssh/ApacheMinaSshShellSessionConnector.java`, and `ssh/SshPrivateKeyValidator.java`. Migrate purpose references in `ssh-test/SshPurposeConnectionTest.java`, `ssh-test/SshSessionAuthenticationTest.java`, `ssh-test/SshKeyboardInteractiveTest.java`, `app-test/IncidentEvidenceTest.java`, `app-test/TerminalSessionCoordinatorTest.java`, `app-swing/McpTriageProtocolAcceptanceTest.java`, `app-swing/McpStagedCommandAcceptanceTest.java`, and `app-swing/SwingSshAuthPromptAcceptanceTest.java`.

**Interfaces** — Public `SshConnectionPurpose` has `SHELL`, `SFTP`, `PROBE`, `KEY_VERIFICATION`, and `FORWARDING`. Use it in `SshAuthPrompt.Destination`, `SshConnectionBinding`, and authentication parameters in place of `SshSessionAuthentication.Purpose`. Add package-private `static void SshInterruption.check() throws InterruptedIOException` with the existing cancellation message and interrupt semantics.

- [ ] Recheck symbol consumers and distribution metadata before moving the public enum. If there is an external library consumer, stop this slice and review a compatibility strategy before migrating the public type.
- [ ] Migrate the purpose-parameterized `honorsTrustAndSelectedPublicKeyForEveryPurpose` in `SshPurposeConnectionTest` to the new enum. Add `interruptCheckRetainsTheInterruptFlag` in `SshSessionAuthenticationTest` and assert `assertThatThrownBy(SshInterruption::check).isInstanceOf(InterruptedIOException.class)` and `assertThat(Thread.currentThread().isInterrupted()).isTrue()`, clearing the flag in the test's `finally` block.
- [ ] Run `:ssh:test --tests '*SshPurposeConnectionTest' --tests '*SshSessionAuthenticationTest'` and confirm the new types are missing.
- [ ] Move the purpose and interruption logic together with their callers. Keep public behavior and serialized purpose names stable. Preserve the reviewed route, host verification, challenge prompts, and terminal state and transport cleanup ordering.
- [ ] Run `:ssh:test --tests '*SshPurposeConnectionTest' --tests '*SshSessionAuthenticationTest' --tests '*SshKeyboardInteractiveTest' --tests '*SshReviewedRouteTest'`, `:ssh:integrationTest`, and `:app:compileTestJava :app:compileAcceptanceTestJava`. Compare the 15-file group and verify the targeted prompt-to-authentication and authentication-to-setup edges are gone. Record any remaining cycle before defining further work.
- [ ] Update `doc/components/ssh/README.md` and commit `Separate SSH purpose and interruption from connection setup`.

### Task 8: Remove SFTP dependencies back to the entry point and planner

**Files** — Create `ssh/MinaSftpFileEntry.java` and `ssh/SftpContentFingerprint.java`. Modify `ssh/ApacheMinaSftpTransferService.java`, `ssh/SftpFileSystem.java`, `ssh/SftpCopyPlanner.java`, and `ssh/SftpCopyEngine.java`. Test `ssh-test/SftpFileEntryTest.java`, `ssh-test/SftpCopyPlannerTest.java`, `ssh-test/SftpCopyEngineTest.java`, and `ssh-test/ApacheMinaSftpTransferServiceTest.java`.

**Interfaces** — Package-private `static SftpFileEntry MinaSftpFileEntry.from(String name, String path, SftpClient.Attributes attributes, String account)` accepts the existing nullable account. `SftpContentFingerprint` exposes package-private `static MessageDigest newDigest()`, `static String sha256(byte[] bytes)`, and `static byte[] readLimited(SftpFileSystem filesystem, String path) throws IOException`. Move `MAX_COMPARE_BYTES = 256 * 1024` with `readLimited`. Keep public copy planning and execution signatures stable.

- [ ] Add `sharedFingerprintMatchesStreamedDigest` for UTF-8 `abc` in `SftpCopyPlannerTest`. Assert that both digest entry points yield `ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad`. Assert that a source longer than 262,145 bytes returns exactly 262,145 bytes from `readLimited`, and preserve the metadata tests covering account readability and file kind.
- [ ] Run `:ssh:test --tests '*SftpCopyPlannerTest' --tests '*SftpFileEntryTest'` and confirm the shared fingerprint entry point is absent.
- [ ] Move the existing metadata conversion, digest logic, and bounded comparison read to their common owners. Keep account-dependent metadata, staged publication, final comparison checks, and cancellation behavior stable.
- [ ] Run `:ssh:test --tests '*SftpFileEntryTest' --tests '*SftpCopyPlannerTest' --tests '*SftpCopyEngineTest' --tests '*ApacheMinaSftpTransferServiceTest'`. Verify the filesystem-to-entry-point and engine-to-planner edges are absent and record the change to the six-file group.
- [ ] Update `doc/components/ssh/README.md` and commit `Decouple SFTP metadata and copy fingerprinting`.

### Task 9: Resolve effective settings and origins together

**Files** — Create `settings/ConnectionSettingField.java`. Modify `settings/EffectiveConnectionSettings.java`, `settings/EffectiveConnectionExplainer.java`, `settings/InheritableTerminalPreferences.java`, `settings/InheritableAuthenticationSettings.java`, and `app/MainWindowFactory.java`. Reuse `app/ConnectionGroupChange.java` as a trusted comparison caller. Test `settings-test/EffectiveConnectionSettingsTest.java`, `settings-test/EffectiveConnectionExplainerTest.java`, `app-test/ConnectionGroupChangeTest.java`, `app-test/EffectiveSettingsProjectionTest.java`, and `app-swing/gui/config/EffectiveSettingsAcceptanceTest.java`.

**Interfaces** — Preserve `EffectiveConnectionSettings.resolve(ApplicationSettings, List<ConnectionGroup>, SavedServerProfile)` and `EffectiveConnectionExplainer.explain(...)`. Add public `EffectiveConnectionSettings resolveAncestors(ApplicationSettings settings, List<ConnectionGroup> ancestors)` as a static method. Internally carry `Resolution(EffectiveConnectionSettings effective, Map<ConnectionSettingField, Integer> overrides)` where an absent entry means application/default, zero-based indexes address ancestor groups, and `ancestors.size()` is the saved profile. Package-private inheritance overloads accept `Consumer<ConnectionSettingField>` while the existing `applyTo` methods preserve their public signatures.

- [ ] Add `keepsExplicitEqualValueAndFontResetOrigins` with an explicit saved-profile size equal to its inherited size and a saved-profile family that resets the inherited custom face. Assert the runtime size is equal, the explanation reports profile origin for size and style, style is `Regular`, and `resolveAncestors(...).terminalPreferences().fontFace()` retains the ancestor face. Keep `reportsInheritedOriginChangesEvenWhenTheResolvedValuesMatch` and the configured-key redaction test.
- [ ] Run `:settings:test --tests '*EffectiveConnectionSettingsTest' --tests '*EffectiveConnectionExplainerTest'` and confirm the missing ancestor resolver.
- [ ] Select values and record the winning fields in the same inheritance operations. Map those winners to the existing public explanation labels, imported/overlay attribution, and redacted output. Replace the editor's synthetic profile with `resolveAncestors`. Keep the shell timeout inheritance rule and current explanation surface stable.
- [ ] Rerun the settings filters, then run `:app:test --tests '*ConnectionGroupChangeTest' --tests '*EffectiveSettingsProjectionTest'` and `:app:swingAcceptanceTest --tests '*EffectiveSettingsAcceptanceTest'`. Check that two different configured key paths still appear as a redacted change in the group preview.
- [ ] Update `doc/components/settings/README.md` and commit `Resolve effective settings and their origins together`.

### Task 10: Own the inventory row limit in the snapshot

**Files** — Modify `settings/inventory/FileInventorySnapshot.java` and `settings/inventory/FileInventoryReader.java`. Test `settings-test/inventory/FileInventoryTest.java`.

**Interfaces** — Move package-private `static final int MAX_PROFILES = 10_000` to `FileInventorySnapshot`. Use it in `FileInventoryReader` before decoding rows. Preserve the snapshot constructor and `FileInventoryReader` read and cache behavior.

- [ ] Add `enforcesTheSameInventoryLimitThroughSnapshotAndReader` with 10,000 uniquely identified profiles and an over-limit fixture of 10,001. Assert both admitted counts equal 10,000, the oversized snapshot throws `IllegalArgumentException`, and the oversized read reports `TOO_MANY_ROWS` with `rowNumber()` equal to `0`. Keep serialized input below the independent 4 MiB limit.
- [ ] Run `:settings:test --tests '*FileInventoryTest'` for the characterization baseline.
- [ ] Move the limit and preserve the exact validation ordering, failure reason, and recovery text. Keep the early reader check before profile materialization.
- [ ] Run the same test filter and verify there is no compiled `FileInventorySnapshot` → `FileInventoryReader` edge.
- [ ] Update `doc/components/settings/inventory.md` and commit `Give the inventory snapshot ownership of the row limit`.

## MCP and desktop follow-up tracks

### Task 11: Narrow MCP listener configuration input

**Files** — Create `mcp-server/McpListenerSettingsSource.java`. Modify `mcp-server/DefaultMcpRuntime.java`, `app/AppMcpModule.java`, `mcp-test/DefaultMcpRuntimeTest.java`, and `app/src/acceptanceTest/java/cz/auderis/audatty/mcp/server/SyntheticMcpRuntime.java`. Reuse `mcp-test/DefaultMcpHttpAuthorizationServiceTest.java`, `mcp-test/DefaultMcpProtocolServiceTest.java`, and `app-test/AppMcpResourceProtocolTest.java`.

**Interfaces** — Public `McpListenerSettingsSource` exposes `McpSettings load() throws IOException`. Inject `DefaultMcpRuntime(McpListenerSettingsSource, McpTokenVerifierStore, McpProtocolService, McpHttpAuthorizationService, ObjectMapper)`. Bind the loader and existing verifier store in `AppMcpModule` with `ApplicationSettingsStore` as the adapter. Keep `McpRuntime` and the settings project dependency.

- [ ] Adapt the runtime fixture to the new source and add `reloadsListenerSettingsAfterStopWithoutReloadingLiveRequests`. Assert one load on initial `start()`, no additional load while serving the bound listener, and two loads after the next `start()`. Use the existing loopback fixture and keep the permanent verifier and revocation tests.
- [ ] Run `:mcp:server:test --tests '*DefaultMcpRuntimeTest'` and confirm the missing source contract.
- [ ] Move settings loading out of the runtime into app composition. Preserve the loopback address check, disabled and failed startup paths, listener authorization and resets, verifier format, and byte clearing. Treat a later removal of the whole `:settings` edge as a separate decision after the remaining settings and verifier dependencies are gone.
- [ ] Run `:mcp:server:test --tests '*DefaultMcpRuntimeTest' --tests '*DefaultMcpHttpAuthorizationServiceTest' --tests '*DefaultMcpProtocolServiceTest'` followed by `:app:test --tests '*AppMcpResourceProtocolTest'` and `:app:compileAcceptanceTestJava`. Verify `DefaultMcpRuntime` no longer references `ApplicationSettings` or `ApplicationSettingsStore`.
- [ ] Update `doc/components/mcp/server.md` and commit `Narrow the MCP runtime settings input`.

### Task 12: Scope shell timeout state to the connection attempt

**Files** — Create `app/ShellTimeoutProtection.java`. Modify `app/SessionConnectionAttempt.java`, `app/TerminalSessionCoordinator.java`, and `app/ShellTimeout.java` where ownership changes. Test `app-test/TerminalSessionCoordinatorTest.java`, `app-test/ShellTimeoutTest.java`, and `app-swing/SessionFocusAcceptanceTest.java`.

**Interfaces** — Each `SessionConnectionAttempt` owns one `ShellTimeoutProtection` installed before it consumes terminal events. That class exposes package-private `void onSignal(ShellTimeoutSignal signal)`, `void cancel(Runnable continuation)`, and `Optional<ShellTimeout.Warning> warning()`, using the existing clock, write guards, and `TmuxTimeoutControl` adapter. Keep the coordinator's desktop timeout methods and the terminal parser event unchanged.

- [ ] Add `lateTmuxCancellationCannotClearReplacementAttemptProtection` with two attempt identities and a controllable old cancellation completion. Install one warning for the replacement, deliver the old acknowledgement, and assert that the replacement warning and armed-pane count are unchanged and the old continuation runs exactly once.
- [ ] Run `:app:test --tests '*TerminalSessionCoordinatorTest' --tests '*ShellTimeoutTest'` against the current behavior. If a late callback already corrupts the replacement state, record the regression and land the smallest explicit attempt guard as a separate behavior fix before the structural commit.
- [ ] Move the tracker, hold request, input guard lifetime, tmux generation, watchdog, and cancellation continuation ownership together. Keep existing hold timing, typed status and recovery messages, and final guarded writes. Complete an old attempt's cleanup without letting it publish state for a replacement attempt.
- [ ] Run `:app:test --tests '*TerminalSessionCoordinatorTest' --tests '*ShellTimeoutTest'`, `:terminal:core:test --tests '*ShellTimeoutProtocolTest'`, and `:app:swingAcceptanceTest --tests '*SessionFocusAcceptanceTest'`. Verify both success and failure paths release the relevant attempt's guard only.
- [ ] Update the timeout ownership description in `doc/components/app/README.md` and commit `Own shell timeout protection per connection attempt`.

### Task 13: Own SFTP copy admission and queue handoff

**Files** — Create `app/SftpCopyWorkflow.java` and `app-test/SftpCopyWorkflowTest.java`. Modify `app/SftpTransferDialog.java` and reuse `app/SftpCopyReview.java`, `app/SftpCopyQueue.java`, and `app/SftpPaneState.java`. Reuse `app-test/SftpTransferDialogTest.java`, `app-test/SftpCopyQueueTest.java`, and `app-swing/SftpPaneAcceptanceTest.java`.

**Interfaces** — `void SftpCopyWorkflow.prepare(Request request)` owns prepare → display review → enqueue. `Request` carries source and destination `SftpLocation`, immutable `List<SftpFileEntry>`, endpoint labels, `BooleanSupplier listingCurrent`, `BooleanSupplier endpointsCurrent`, and the activity callbacks needed by `SftpCopyQueue.Target`. Supply the existing `SftpTransferService`, queue, and asynchronous review/display adapters from the dialog.

- [ ] Add `endpointLossDuringReviewRejectsTheJobAndLaterNavigationDoesNotCancelAnAcceptedJob` as two parameterized cases. After loss with review outstanding assert `assertThat(enqueuedJobs).isEmpty()`. After a valid review, invalidate only the pane generation and assert `assertThat(enqueuedJobs).hasSize(1)` and that the already-queued job retains a true current-endpoint guard.
- [ ] Run `:app:test --tests '*SftpCopyWorkflowTest'` and confirm the new workflow seam is missing.
- [ ] Move preparation, both review-time checks, queue target construction, and diagnostic/activity attribution out of the dialog. Use listing and endpoint checks before enqueue, then only the pinned endpoint checks at job start. Preserve closure and EDT checks across asynchronous handoff.
- [ ] Run `:app:test --tests '*SftpCopyWorkflowTest' --tests '*SftpTransferDialogTest' --tests '*SftpCopyQueueTest'` and `:app:swingAcceptanceTest --tests '*SftpPaneAcceptanceTest'`. Confirm dialogs still own their queues and stale review uses the existing safe diagnostic.
- [ ] Update `doc/components/app/README.md` and commit `Move SFTP copy review and queue handoff out of the dialog`.

### Task 14: Localize reviewed paste in terminal Swing

**Files** — Create `swing/ReviewedPaste.java`. Modify `swing/TerminalPanel.java`, `swing-test/TerminalPanelTest.java`, and `app-test/TerminalSessionCoordinatorTest.java`. Reuse `swing/TerminalPasteReviewRequest.java`, `swing/TerminalInputEncoder.java`, and `app/TerminalSessionCoordinator.java` as existing production contracts.

**Interfaces** — `boolean ReviewedPaste.submit(String text, boolean enter, BooleanSupplier isCurrent, Predicate<String> allowedText, Predicate<byte[]> writer)`. The panel supplies its current policy, editable reviewer, sanitized activity sink, and composition encoder. Preserve the public `TerminalPanel.emitPasteText(...)` overloads and `sendEditorText(String, boolean)`.

- [ ] Add `editedPasteIsReinspectedAndEnterFollowsTheClosingBracket` to `TerminalPanelTest`. Assert an accepted edited `ok` writes `\u001b[200~ok\u001b[201~\r` and a denied edit or permission lost after review produces no write. Use `setEditablePasteReviewer` and record the sanitized activity already expected by the existing tests.
- [ ] Run `:terminal:swing:test --tests '*TerminalPanelTest'` for the characterization baseline.
- [ ] Move inspection, editable review, reinspection, transforms, and activity production behind `ReviewedPaste`. Preserve target checks through dispatch, bracketed encoding, byte clearing, and Command Editor's separate explicit submit path. Move remaining reviewer tests to the editable seam and remove alternate setters only after rechecking outside and production consumers.
- [ ] Run `:terminal:swing:test --tests '*TerminalPanelTest' --tests '*TerminalInputEncoderTest'` and `:app:test --tests '*TerminalSessionCoordinatorTest' --tests '*AppMcpTerminalControlTest'`. Check that edited text reaches the caller's final allowed-text check and never reaches the writer after loss of authority.
- [ ] Update `doc/components/terminal/paste.md` and commit `Localize the reviewed paste workflow`.

## Architecture enforcement track

### Task 15: Add the Java-aware architecture check

**Files** — Modify `support/test-utils/build.gradle`. Create `gradle/architecture/project-dependencies.properties`, `support/test-utils/src/architectureTest/java/cz/auderis/audatty/test/ArchitectureRules.java`, and `support/test-utils/src/architectureTest/java/cz/auderis/audatty/test/ArchitectureRulesTest.java`.

**Interfaces** — Add `:support:test-utils:architectureTest` to run the checker and its controls outside the regular unit suite. `ArchitectureRules` exposes `List<Violation> check(Set<GradleEdge> declared, Set<ClassEdge> compiled)`. `GradleEdge` holds consumer project, configuration, and dependency project. `ClassEdge` holds consumer project and class, and dependency project and class. A violation prints consumer, dependency, scope, and the failing rule.

- [ ] Add parameterized `rejectsForbiddenDependencies` for a production `:terminal:core` → `:app` edge, an `implementation` edge from `:app` to `:support:test-utils`, and a `javax.swing.SwingUtilities` reference from `:ssh`. Assert each violation includes the consumer and dependency. Add `acceptsScopedProjectEdges` for the three special edges in Global Constraints and `currentCheckoutRespectsProjectAndDesktopRules` for actual Gradle and compiled inputs.
- [ ] Register the dedicated JUnit source set and test task using the existing `testImplementation` and `testRuntimeOnly` inheritance. Run `:support:test-utils:architectureTest` and confirm the check is missing.
- [ ] Capture declared `ProjectDependency` entries after project configuration and pass them as task inputs with the compiled main outputs for all ten projects. Wire the test task to those `classes` tasks. Use JDK `jdeps` via `ToolProvider`, resolve project class ownership from the output directories, fail on analysis errors, and treat only mapped project classes and the specified desktop package prefixes as policy inputs. Apply the ADR's project allowlist and explicit configuration exceptions from the properties file. Include generated classes in production rule checks and keep the ordinary support utility artifact and test task independent of the architecture source set.
- [ ] Run `:support:test-utils:architectureTest` twice with the configuration cache enabled. Expect positive and negative tests to pass, the checkout to report zero violations, and the second run to reuse the configuration cache. Verify `:support:test-utils:jar` has no architecture-test classes.
- [ ] Document the command and one example diagnostic in `doc/components/README.md` and commit `Check declared and compiled project dependencies`.

### Task 16: Run the project check in CI

**Files** — Modify `.github/workflows/acceptance.yml`. Reuse `gradle/architecture/project-dependencies.properties` and the Task 15 checker tests.

**Interfaces** — CI calls `:support:test-utils:architectureTest` after wrapper verification using the existing JDK 25 setup. Keep the existing build, Swing acceptance, and SSH integration commands.

- [ ] Add the architecture task to the Windows build invocation and to the Linux SSH integration invocation so both runners check compiled project scopes once per job.
- [ ] Verify the exact Windows task invocation locally, then inspect a workflow run on both runners before treating the gate as active. Require the two production-edge controls and the desktop control to execute and the live graph to have zero violations. Record the workflow run and log.
- [ ] Commit `Enforce project dependency rules in acceptance CI` as a change independent of Task 15 so the workflow wiring can be reverted without losing local verification.

### Task 17: Enforce corrected internal directions

**Files** — Modify `gradle/architecture/project-dependencies.properties` and the two architecture-test sources from Task 15. Depends on Tasks 2 and 4–8 plus Task 15.

**Interfaces** — Extend `ArchitectureRules.check` with exact package and outer-class rules for compiled class edges. Match nested classes through their outer class, and match the root app package exactly where it is the dependency target.

- [ ] Add parameterized `rejectsReintroducedInternalBackEdges` for `SwingSessionLifecycleDelegate` → `MainWindowFactory`, `app.config` → `app.gui.config`, `app.gui.config` → root `InputSequenceCatalogEditor`, `app.logging` → root `ApplicationPaths`, `app.semantic` → `app.policy`, `SshAuthPrompt` → `SshSessionAuthentication`, `SshSessionAuthentication` → `ApacheMinaSshConnectionSetup`, `SftpFileSystem` → `ApacheMinaSftpTransferService`, and `SftpCopyEngine` → `SftpCopyPlanner`. Assert each error includes the matched source and target. Keep the valid reverse edges where the owning implementation depends on a contract.
- [ ] Run `:support:test-utils:architectureTest` and confirm the new forbidden-edge cases are initially accepted by the project-only check.
- [ ] Add rules only for the listed directions and verify each against the actual graph before enforcing it. If a narrowly scoped edge is still justified by a caller, fix the direction or record the exception in review before enabling the rule.
- [ ] Rerun `:support:test-utils:architectureTest` and compare the architecture evidence against ADR 0028. Record remaining authored cycles separately from regressions. Confirm the `:mcp:server` → `:settings` edge is still allowed after Task 11.
- [ ] Commit `Protect corrected internal dependency directions`.

## Integration checkpoint

- [ ] Run `test :support:test-utils:architectureTest :app:swingAcceptanceTest :ssh:integrationTest` through the verified project routes. Run `:ssh:tuiAcceptanceTest` for changes to terminal input or SSH shell behavior. Keep the Windows and Linux evidence distinct.
- [ ] Record the final app factory fan-out, the SSH connection and copy cycle sizes, the settings inventory edge result, and the production project gate result. Compare against the ADR's baseline with the same counting scope.
- [ ] Review the updated component contracts and record any behavior fixes, residual cycles, deferred retirement of an exposed type, or unrun physical acceptance in the handoff. Roll back individual task commits if their focused behavior or architecture checks regress.
