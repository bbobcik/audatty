# ATY-23 configuration implementation plan

## Scope and authority

Deliver the Audatty configuration roadmap prepared in the forked configuration chat.
Start with groups and tags, then deliver saved views and favorites, typed metadata and reusable filters, and the first read-only inventory with refresh.
This plan also covers the overlapping [A09](roadmap.md#a09-scalable-explainable-session-inventory), [P19](roadmap-implementation-plan.md#p19--make-large-inventories-explainable), and [APP-WL-005](wishlist.md#app-wl-005-tags) requirements.
Accepted [ADR 0019](adr/0019-modular-configuration-sources-and-tabs.md) and [ADR 0022](adr/0022-corusco-swing-presentation-models.md) govern existing architecture.
[ADR 0023](adr/0023-improve-configuration.md) is Proposed on main and provides candidate designs.
Tag-based settings inheritance and enterprise policy locks remain a separate follow-on with the exit conditions recorded below.
Startup-command execution, additional inventory adapters, and changes to MCP authorization or mutation are outside this configuration delivery.

The inspected primary checkout was clean at main `4f00e261747ab3bae59a14b444c2e8ad71620099`.
Reference branch `codex/aty-23-configuration` was at `fc6b3cf14ac83a446be1db2a514b0e1f775214d7`.
Use the primary lineage for integration and recheck the base before dispatch.
The detached SSH host-CA checkout is outside the write scope.
This turn authorizes planning only.
For a later execution, record actual authority for changes, local integration, commits and any external action.
When commits are authorized, land cohesive `ATY-23` package changes and keep internal checkpoints out of commit history unless they stand independently.

### Requirement coverage

| ID | Source and outcome | Evidence |
| --- | --- | --- |
| R1 | Feature roadmap 1 and ADR 0019. Local groups own profiles and inherit settings, with rename, move and reviewed removal. | C03 nested move and removal acceptance, effective before/after comparison, restart and failure assertions. |
| R2 | Feature roadmap 1 and APP-WL-005. Multiple tags on profiles and groups, local annotation of imported profiles, bulk edits, configurable chip presentation, fuzzy search and alternative grouping. | C01, C02 and C03 tag model, fixture render, persistence, keyboard selection and mixed-source bulk-edit tests. |
| R3 | Feature roadmap 2 and A09/P19. Saved filters, favorites, source-qualified references and identical resolution across entry points. | C04 restart, deletion repair, duplicate-ID tests and launch-intent parity. |
| R4 | Feature roadmap 3. Typed facets, metadata provenance, freshness, tag hierarchy and named predicates. | C05 typed/invalid/stale cases, cycle rejection, deterministic evaluation and paste-guard parity. |
| R5 | Feature roadmap 4 and A09/P19. One read-only file inventory with explicit refresh, cache, freshness, offline behavior and recoverable failures. | C06 snapshot/refresh cases and rendered states, C07 integrated local and offline launch checks. |
| R6 | Feature roadmap migration checks, P10/P16 baseline and user decisions. Preserve legacy settings, aliases, overlays, launch/trust and sensitive-input behavior. | C01 round trips and reference compatibility, C02/C03/C04 alias and stale selection checks, C05 environment parity, C06/C07 launch and guardrail tests. |
| R7 | User UX and unattended constraints. Resizable dialogs, searchable safe diagnostics, concrete recovery and unattended verification. | C00 desktop route proof, early C02 render and recovery capture, failure assertions in C03–C06, final C07 rendered evidence and logs. |

### Reference branch findings and decisions

| Finding | Disposition |
| --- | --- |
| Trial merge reported 30 conflict records. | Resolved for planning. Adapt bounded contracts and regressions onto main. |
| `4111b1f` and the `configuration/tag` and `metadata` packages supply stable IDs, predicates, descriptors and reference rewriting. | Actionable in C01, C04 and C05. Adapt the useful semantics and tests to main's schema. Exact saved selections must store composite references. |
| `f68c3c8`, `982a9b6` and `f701404` supply cache and projection ideas. | Actionable in C06. The branch's source-type declarations and read-only MCP summaries do not establish working live adapters or desktop authoring. |
| `90540a6`, `4a2de4d` and `339022a` supply resolver, tie-breaking and launch-mapping examples. | Preserve the main resolver for this delivery. Use those examples to evaluate the separate follow-on for settings layers and locks. |
| `6c2fdb5` executes startup commands. | Outside scope, per the feature roadmap. Keep existing stored values inert. |
| The main window's broad save path can publish tree-derived state and MCP authority before writing settings. | Actionable in C01. Stage organization edits and publish only after a successful write. |
| The roadmap summary mentioned profile tags. APP-WL-005 also specifies group tags and configurable presentation. | Covered in C01–C03 as part of the first release. |

No deviations from the requirements above are proposed or approved.
The choices below specify the first adapter and initial interaction and filter semantics for execution.
If evidence requires changing an outcome, the coordinator records the requirement, proposed change, reason, observable impact and approval state in the execution ledger, then continues independent work.

## Shared implementation contracts

### Identity, data and edits

- Use the existing `EffectiveConnectionExplanation.ProfileIdentity(sourceId, profileId)` in settings as the composite profile address, or extract that record unchanged to package scope if its existing placement prevents reuse.
  The C01 owner makes this decision once and records the final import.
  Adapt existing `ConnectionNodeKey` in the app, preserving its external form for layout, launch links and `LocalEnvironmentSettings`.
  Address a group by source and existing group ID.
- Keep organization data in one optional, additive record under `ConfigurationTree`.
  Use `ApplicationSettingsStore` and the existing application profile lock.
  Keep stored IDs independent of labels, order and group paths, and preserve the exact OpenSSH alias identity.
  Retain local references to missing external entries for reappearance.
  Treat duplicate references within a source as ambiguous and reject open and edits through those references.
- Define an organization edit as a candidate derived from the current settings and, where source-backed data is relevant, the current inventory generation.
  The app revalidates the reviewed revision before applying.
  Serialize writes on the owning controller, save with the existing atomic store, then publish settings, update Swing on the EDT, and refresh any existing MCP authority affected by the edit.
  A failed or canceled operation retains the last committed state and user selection.
  Retrying revalidates and writes at most once.
  If publication fails after a durable write, rebuild from the committed snapshot and suppress subsequent writes from the outdated view until reconciliation succeeds.
  Keep I/O and large snapshot/filter work off the EDT, with superseded results discarded.
- Preserve current tree inheritance and launch provenance through `EffectiveConnectionExplainer`, `EffectiveConnectionSettings`, and the existing approved launch path.
  Keep launch/security comparisons focused on destination, account, authentication, key binding, transport and trust defaults, paste policy, supported terminal options, and current authorization.
  Present redacted inherited-value changes in move previews, including a change in the contributing parent when it matters to the operator.
  A finder result that vanished, became ambiguous or changed its reviewed target requires fresh selection or review.
  Display-only changes must never retarget an open request.

### Organization semantics

- Tags have immutable generated IDs and editable, nonblank short labels with optional palette colors.
  Prevent case-insensitive duplicate labels using locale-independent comparison and render chips with text and accessible color contrast.
  Assign any number of tags to a saved profile or a persisted or source-provided group with a stable address.
  Keep annotations of imported groups and profiles in Audatty-owned state.
  Runtime sessions and alias presentation rows are outside the tag-target set.
  A group tag is visible on the group and makes descendant profiles match the filter, with the origin shown as the group path.
  It changes neither credential/paste policy nor any inherited connection value.
- Quick filters use the existing fuzzy rank and deterministic display ordering.
  Selected include tags all must match, any selected exclude tag excludes, and source selections are alternatives within that filter.
  Apply groups and metadata as structured filters, retaining text as the existing fuzzy input.
  A saved view is a persisted filter with a stable ID and name.
  Favorites are personal composite profile references, using the same open route.
  Deletion of tags or predicates referenced by saved views or predicates requires explicit repair or deletion of each affected reference as part of the same transaction.
  Dormant or invalid clauses must never silently broaden a filter.
- Keep live source ownership distinct from personal organization data.
  Use named Swing components and existing `Action` bindings per the local Swing skill and ADR 0022.
  Launch views, dialogs and confirmation previews at preferred dimensions and allow resizing without remembering dialog sizes.
  Use `OperationDiagnostics` and existing diagnostics log plumbing.
  Log important effects and reason IDs with safe context, counts and recovery text.
  Keep arbitrary parser messages, raw settings, input content and credential material out of logs.
  For each recoverable UI failure, explain the next action, such as clearing a conflicting filter, reselecting a changed profile, restoring file access or retrying a save.

### Migration and rollback

- Load legacy root-only JSON and current tree/overlay fixtures with empty organization state.
  Persist additions on the next successful save, using the current schema read/write mechanisms.
  Keep current constructors and copy paths correct for preferences, ad hoc saves, Visual edits and layout shutdown saves.
  Verify repeated load/save and unrelated edits preserve organization state and effective settings.
  Never write the user's OpenSSH configuration or Include files.
- Keep credential migration protections and existing environment sidecars in place.
  In C05 derive the operator environment facet from `LocalEnvironmentSettings` plus source display metadata with provenance.
  Paste-guard decisions continue using the existing operator classification, never remote metadata.
- Use the existing staged replacement, size and credential checks in `ApplicationSettingsStore`.
  Roll back a failed edit by discarding the candidate, and an unintegrated package by parking its patch or worktree.
  For a release downgrade use a pre-upgrade copy of known credential-free settings, or retain the newer file for recovery and use a separate downgrade profile.
  Older builds may discard additive data on save.
  Tests use snapshots of disposable settings, with no automatic copy of legacy credentials.

## Work packages

Package file ownership below applies while a package is active.
Sequential consumers may modify earlier files only after the owning checkpoint is integrated.
Code anchors are under the modules' existing package roots.
New helper names are descriptive contracts and can follow local naming.

### C00 — Baseline and unattended acceptance routes

- **Prerequisite and owner**

  Coordinator, before code dispatch.
  Owns the execution ledger and disposable evidence directories.
  Reads the primary checkout, approved plan, current refs and existing Gradle/CI definitions.
- **Checkpoints**

  Reconcile source changes since the inspected base, establish an integration checkout and verify AudEnv project context and test recommendations for each selected checkout.
  Baseline narrow unit suites, then prove a focused `ConnectionInventoryAcceptanceTest` can run unattended on a display with isolated test home and synthetic OpenSSH file.
  The existing `swingAcceptanceTest` uses a real display, and test fixtures that change `user.home` or global Swing inputs must run serially within each process.
- **Evidence and recovery**

  Record tested commit, reason for any baseline failure, exact route and display, a rendered capture and log.
  For an unavailable display, qualify a managed display route already supported by the machine or an authorized runner without needing the user's RDP session.
  Queue only rendered checkpoints until a display works, and continue useful headless and independent work.
  A skipped/headless test cannot satisfy rendered acceptance.
  Preserve failing evidence and avoid changes to the user's profile or machine configuration.

### C01 — Organization state, identity and transactional edits

- **Prerequisite and owner**

  C00 source and test route confirmed.
  Owns settings `ConfigurationTree`, `ApplicationSettings`, `ApplicationSettingsStore` only where needed for the additive record and tests, the existing settings identity anchor, organization records and pure edit functions, and the app edit controller plus its `MainWindowFactory` persistence seams.
- **Checkpoints**

  Extract candidate preparation and commit/publish boundaries from the affected tree/profile save paths before adding organization behavior.
  Reuse the existing Visual edit approach as evidence for write-before-publication.
  Add stable tag records, source-qualified group/profile memberships, batch validation and snapshots.
  The snapshot exposes the committed revision, eligible references, tags and membership origins.
  Preview takes an edit intent and the snapshot revision and returns the reviewed candidate, effects and revision or a structured rejection.
  Commit accepts that review and returns committed, stale or failed, with no partial batch.
  Provide a preview and commit contract returning the affected references and safe user-facing outcome.
  Existing unrelated settings paths remain compatible.
- **Evidence and recovery**

  In `ConfigurationTreeTest`, `SettingsJsonMapperTest`, `ApplicationSettingsStoreTest` and focused controller tests, exercise old/current JSON, unrelated saves, duplicate IDs, two sources with the same raw profile ID, memberships surviving moves/rename, preserved imported overlays, rejected stale revisions and an injected store failure.
  Require unchanged saved state, visible state and MCP authority after an injected failure.
  If stable identity or durable publication is unproven, keep editing disabled for the affected target class and return the failing parity case before UI integration.

### C02 — Render the first complete finder slice

- **Prerequisite and owner**

  C01 snapshot, identity and commit contract integrated.
  Owns the finder and early workflow wiring in `ConnectionInventory`, `ConnectionInventoryDialog`, `MainWindowFactory`, tree chip presentation and `ConnectionInventoryAcceptanceTest`.
- **Checkpoints**

  Extract inventory projection/filter state from window wiring, keeping current canary and launcher consumers compatible.
  Use real Swing entry points to find two same-named profiles from different sources and apply an existing tag to one.
  Filter, inspect the exact destination and source, then invoke the existing open route using a controlled test boundary.
  Capture the same fixture at preferred dimensions and a smaller user-selected size, with long labels and an OpenSSH alias hidden by compact mode.
- **Evidence and recovery**

  Verify keyboard focus and navigation, a readable tag chip, source/path/destination discrimination, cancel, stale selection and a failed edit with matching diagnostic and recovery text.
  Save rendered captures and record observed key and selection behavior.
  Compare the launch target with the corresponding tree action.
  Correct clipping, ambiguous navigation or target discrepancies before broadening the inventory UI.
  If rendered verification is temporarily unavailable, retain the slice and work on headless contracts that do not depend on its layout.

### C03 — Deliver groups, tag management and bulk organization

- **Prerequisite and owner**

  C02 rendered interaction accepted by the coordinator.
  Owns `app/gui/connection` organization UI, existing group actions and finder integration in `MainWindowFactory`, and focused settings/app edit tests and options documentation for this release.
  Consumes C01 persistence and C02 finder projection.
- **Checkpoints**

  Add accessible actions for group create, rename, move and remove, using stable IDs and same-source local destinations.
  Allow empty group removal and require a visible destination for children before removing a nonempty group.
  Reject moves into descendants or external groups.
  Preview affected profiles and their effective changes before commit, with cancellation retaining the original tree and selection.
  For tree edits that reparent active sessions' parent nodes, retain runtime session objects and do not reconfigure the running session.
  Add the tag catalog in application settings with label and color, chip display on profiles and groups, batch assignment/removal through the finder and group tag filtering.
  Qualify group filters by source and path and let users browse a tag's matching profiles across ownership groups.
  Keep imported group structure read-only while allowing its personal tag annotations.
- **Evidence and recovery**

  Use the shared mixed fixture to show nested moves and removals with before/after provenance, two-source bulk changes including an imported group annotation, rename stability, restart persistence, source byte hashes, both alias modes and ambiguous-key recovery.
  Compare current sessions and next-open settings before and after a group move.
  Verify rejected or canceled operations change nothing and save failure offers retry or cancellation.
  If a preview cannot show the actual effective change, reject the edit with recovery guidance and return the failing case.

### C04 — Saved views and favorites

- **Prerequisite and owner**

  C03 integrated.
  Owns additive view and favorites data, filter evaluation and tag-reference repair, the finder/view commands, app and settings tests and the corresponding options documentation.
  Consumes the C03 finder/filter and C01 commit contract.
- **Checkpoints**

  Persist named filters as stable records and add create, update, rename, select and delete actions.
  Add a Favorites shortcut with add/remove and missing-profile state.
  Hold exact profile choices as composite keys.
  Implement atomic repairs when removing a referenced tag, with UI showing affected views and offering explicit replacement, clause removal or view deletion.
  Preserve current selection by key across query and view changes where still visible.
- **Evidence and recovery**

  Reload a saved view and favorites after restart.
  Include the same raw profile ID in different sources, renamed tags, unavailable favorites and tag deletion rejected, canceled and repaired.
  Check empty results and a reversible return to the full inventory.
  Assert opening from the tree, finder, view and Favorites uses the same validated profile and effective settings.
  If any unloaded or unresolved reference broadens results, retain the last valid view and show how to repair it.

### C05 — Typed facets, tag hierarchy and named predicates

- **Prerequisite and owner**

  C04 integrated.
  Owns typed descriptors, provenance/freshness state, facet and predicate evaluation plus finder/editor wiring, tests and corresponding options documentation.
  Reads `LocalEnvironmentSettings`, `ExecutionContext` and the production paste path.
- **Checkpoints**

  Add explicit descriptors for environment and site as single-valued fields and role as multi-valued.
  Use descriptor IDs `inventory.environment`, `inventory.site` and `system.role`.
  Environment accepts the existing environment enum values, site a normalized nonblank string, and role an unordered set of nonblank strings.
  Use typed values and stable descriptor IDs, with open-ended free-form metadata excluded from the initial editor.
  Map `env`, `site` and `role` shorthand to the respective descriptors.
  The operator-classified environment wins in the default facet when present, with the source value still visible alongside its provenance.
  Keep the descriptor contract usable by C06 source rows.
  Present value, origin and freshness, with separate unset, invalid/unknown and stale filter states.
  Include `namespace::value` as input shorthand for registered string-like facets where the branch grammar fits.
  Add parent/child tags and named include/exclude predicates using stable references.
  Evaluate transitive ancestor matches and predicate dependencies against an immutable snapshot, with cycle validation and a preview of affected memberships/views on hierarchy changes.
- **Evidence and recovery**

  Cover conflicting single-valued input, multi-value matching, absent versus unknown versus stale, stable ordering across reordered inputs, cycles in both graphs and repair on deletion.
  Compare a production-classified profile before/after facet edits and with conflicting, missing or stale source metadata.
  Verify the existing production paste guard and `LocalEnvironmentSettings` key are unchanged.
  Reject invalid edits atomically with a field-specific corrective action.
  If source freshness cannot be established, retain unknown state and surface it rather than using a fabricated timestamp.

### C06 — Read-only file inventory and refresh

- **Prerequisite and owner**

  The source refresh/cache portion can start after C01 integrates the profile address, without touching the main tree or metadata classes.
  C05 integration is required before source UI, typed metadata mapping and launch wiring.
  Owns new adapter/cache packages and tests first, then source declarations and app projection/refresh wiring, fixture tests and options documentation.
  Consumes C05 descriptors through a small mapper and reuses the reviewed launch entry point.
- **Checkpoints**

  Use a single explicitly configured local UTF-8 JSON file format, with `schemaVersion` and a profile list containing explicit ID, name, host, port, optional account and supported metadata.
  Source declaration supplies a stable Audatty-owned source ID and file location.
  Keep the adapter's parsed result independent of Swing and immutable.
  Start with schema version 1, a 4 MiB read limit and at most 10,000 rows per file.
  Require nonblank IDs, names and hosts, ports in 1–65535, and unique exact IDs within the source.
  Validate host and account using the direct-launch field rules and reject unknown structural fields.
  Reject invalid schema or connection rows for the snapshot as a whole because partial publication could hide removals.
  For an invalid facet value, surface an unknown facet and a source diagnostic without inventing a value.
  Use safe diagnostics that identify the relevant row without echoing it.
  Only support direct SSH fields that can use the existing review and authentication flow.
  Accept no imported commands, credential bindings, SSH option passthrough or executable source hooks.
- **Checkpoints continued**

  Add startup load and manual refresh for the new file source.
  Cache a bounded last-successful normalized snapshot under the Audatty profile, keyed by declaration identity and location, with atomic publication and recorded load time.
  Distinguish fresh, stale and unavailable states.
  A snapshot is fresh after a successful read in this process and stale when supplied by cache or held after a reported refresh failure.
  Show the last successful load time and provide Refresh as the recovery action.
  Show cache-write failure separately from source-read failure and keep the validated in-memory snapshot eligible in the current process.
  A stale snapshot may only be shown for the current enabled declaration and location.
  Recheck the selected source generation and reviewed endpoint through the actual launch admission path, so a refresh during a confirmation cannot change the target.
  A failed refresh retains eligible stale data for browsing and disables its launch until successful revalidation.
  Explicit source disablement or a changed file location cannot reuse the old snapshot for launch.
  Keep OpenSSH's existing startup snapshot and alias behavior.
  Reconcile removed/reappearing records by stable IDs, keep stale rows out of automatic target selection, and retain local tags and favorites.
- **Evidence and recovery**

  Exercise malformed or oversized files, duplicate IDs, same-named live profiles, blocked file access, failed refresh, overlapping refresh requests, app restart offline, valid removal, reappearance and a source moved to a new file.
  Check displayed freshness and recovery instructions and redacted diagnostics.
  Exercise direct review/local auth through controlled loopback or an injected connector and verify host trust and stale gating still run.
  Keep fresh file profiles view-only until the existing launch path is proven for them.
  If parity fails, the coordinator owns integrating a narrowly scoped source-to-review mapping within C06, with the failing fixture as its exit test.
  Accept this package once fresh eligible profiles can use the reviewed launch flow.

### C07 — Integrated acceptance and handoff

- **Prerequisite and owner**

  C03, C04, C05 and C06 accepted for their scoped behavior.
  The coordinator owns integration checks, ledger and evidence.
  Product code corrections return to the package owner or a coordinator-assigned bounded fix.
- **Checkpoints**

  Run the current AudEnv-recommended full unit test route and the existing `:app:swingAcceptanceTest` on an isolated display.
  Run `:app:installDist` and installed launcher smoke with an isolated home if startup/wiring changed, as expected here.
  Use one deterministic large fixture of about 2,000 mixed saved/imported entries, duplicate names and raw IDs, OpenSSH alias groups, nested local groups, tags, saved views and fresh/offline file source states.
  Use synthetic credentials/test doubles only.
- **Evidence and recovery**

  From the normal application entry points, exercise group edit, filter, save a view, favorite, open the exact selected profile, restart, refresh, fail offline, recover, and confirm important messages in Diagnostics.
  Retain captures of preferred/resized layouts, keyboard interactions, timings for finder filtering and refresh, and file/hash comparisons for settings fixtures and OpenSSH sources.
  Run focused SSH trust, authentication, paste and MCP profile authorization regressions against the integrated revision, including rejection paths.
  Reuse earlier evidence only for unchanged inputs.
  If a final gate fails, isolate the smallest affected invariant, correct it and rerun affected checks before reporting completion.

## Scheduling and execution evidence

```text
C00 -> C01 -> C02 -> C03 -> C04 -> C05 -> C06 integration -> C07
         +----> C06 adapter/cache implementation ---------^
```

C01 produces the identity/edit interfaces, C02 produces the first rendered finder flow, and C03–C06 integrate on the same desktop surfaces in order.
For early C06 work the coordinator assigns only new adapter/cache files and their tests, with file format and source identity details from this plan.
C06 consumes C05 descriptors only at integration, so parallel work can proceed without placeholder APIs or conflicting patches.

Use `gpt-6.1-sol` / `high` for delegated development.
Use `gpt-6-astra` / `xhigh` for bounded difficult architecture, identity or publication questions and recurrent failures with retained evidence.
The coordinator owns architecture, ordering, conflicts and final acceptance.
Run the main critical path and independent C06 work at most two workers concurrently as planned, with the coordinator controlling the real display slot.
Use isolated worktrees only where the independent files and checkout-specific test route are verified.
Serialize desktop inputs, any shared external fixture, and profile migration checks that use the same resources.
Keep evidence outside tracked files and do not rely on an open interactive RDP session.

The planning probe returned usable AudEnv context `59937ab45a8049b1` in native PowerShell and a `project-compact:` test recommendation for the primary checkout.
The only reported warning was a missing lint task.
Refresh this evidence during execution.
Use the verified `audenv recommend test --project .` route for broad tests and its verified Java and wrapper setup for targeted Gradle arguments.
Relevant checked-in task names are `:settings:test`, `:app:test`, `:app:swingAcceptanceTest` and `:app:installDist`.
Use `--tests` with established test classes or newly implemented focused suites, and use the CI launcher `app/build/install/app/bin/app.bat --smoke-test` through the existing isolated-launch convention.
Task execution and unattended display readiness are pending C00.
Discover a valid checkout-specific route before running tests in any new worktree.
Use one ledger entry per package and record tested base/result, changed paths, produced and consumed interfaces, covered requirements, command, fixture, environment, duration, exit status, retained log/captures and integration status.
An unattended retry addresses the smallest recoverable failure.
External authority and a specific requirement change are the only decisions reserved for the user.

### Follow-on boundary

Tag-based settings inheritance and enterprise policy locks require a separate design decision before any tag or source policy influences launch.
The coordinator should compare ADR 0023 and the branch resolver against the preserved main behavior when that follow-on is authorized.
Its required evidence is deterministic precedence and conflict reporting, effective-value provenance and lock display, field-by-field launch parity, and explicit stale/unknown policy behavior.
That decision does not gate any package in this plan.
