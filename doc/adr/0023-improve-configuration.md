# ADR 0023: Improved Configuration

## Status

Proposed

## Date

2026-06-27

## Context

Audatty is growing from a personal SSH client into an operator workspace that can be used in enterprise conditions.
Enterprise use implies many configured hosts, centrally managed host definitions, local user customizations, different operational roles, and strong safety expectations.
The current model already moved beyond a single persisted tree in ADR 0019.
It has a versioned `configurationTree`, an Audatty-owned internal source, a read-only OpenSSH virtual source, Audatty-owned overlays for virtual servers, configuration scopes, and modular configuration tabs.

That baseline is useful, but it is still field-oriented and tree-oriented.
It cannot yet express that the same host belongs to production, database, customer-facing, incident-response, and personal-workflow groupings at the same time.
It cannot explain every effective value by source, priority, lock state, and target.
It has no common descriptor model for the growing set of terminal, SSH, presentation, MCP, policy, and metadata options.
It also does not yet have a durable model for enterprise-managed read-only settings, source trust, cached source failures, or future credential references.

Audatty needs a configuration model that remains safe for SSH and MCP boundaries while becoming flexible enough for large operator environments.
The model must preserve existing settings files and ADR 0019 behavior while defining the next architecture target.

The primary enterprise input is not one canonical Audatty settings file.
A company may have several centrally managed host inventories, such as plain lists, Ansible inventory, LDAP records, REST endpoints, Git repositories with Audatty configuration files, or OpenSSH configuration.
Those inventories provide basic profile sources.
They normally own host identity, network location, service metadata, customer association, environment classification, and operational policy.
Credentials remain the local user's responsibility.
Local Audatty settings bind the user's preferred identity, authentication method, key reference, terminal preferences, presentation preferences, MCP exposure, and workflow-specific grouping on top of managed inventory.

## Relationship To Prior ADRs

ADR 0019 remains the migration baseline.
The `configurationTree` shape, OpenSSH virtual source, virtual server overlays, scope predicates, and modular tab assembler are not discarded.
This ADR generalizes them into a layered, tag-aware, explainable effective-configuration model.

ADR 0015 keeps stored passwords and private-key passphrases out of Audatty JSON settings.
This ADR may define non-secret credential references, but it does not choose a credential-store backend.
A separate credential-storage ADR must accept the backend, lookup keys, consent model, deletion behavior, migration behavior, and failure behavior before Audatty stores real secrets.

ADR 0017 keeps MCP configuration mutation deferred.
This ADR permits read-only MCP summaries and effective-value explanations, but MCP mutation remains out of scope until authorization, audit, preview, operator confirmation, and rollback behavior are designed.

ADR 0022 keeps Corusco as a Swing presentation helper in `:app` and `:terminal:swing`.
Configuration descriptors and resolution belong in `:settings`.
Swing forms may bind to those contracts, but Corusco must not become a settings, SSH, terminal-core, or MCP protocol dependency.

## Decision

Audatty configuration will evolve into a source-aware, tag-aware, layered model with deterministic effective-value resolution.
The persisted model remains compatible with the existing `configurationTree`.
New implementation slices should add the generalized contracts alongside current records first, then migrate field-specific inheritance logic onto the common resolver.

The configuration system has five central concepts:

- `ConfigurationEntryDescriptor` defines one configurable option.
- `ConfigurationLayer` contributes values from one source to one target.
- `EffectiveConfiguration` exposes resolved values, provenance, and conflict diagnostics.
- `ConfigurationTarget` identifies where a layer applies.
- `CredentialReference` points at a future secret without containing the secret.

### Entry Descriptors

Each configurable option has a stable `ConfigurationEntryDescriptor`.
The descriptor contains a stable id, human-readable label, value type, validation constraints, default value, applicable scopes, merge semantics, and secret classification.
The descriptor is the authoritative contract for UI placement, import/export, documentation, validation, and MCP redaction.

Entry ids are stable public contracts.
They should use package-like names such as `terminal.font.size`, `ssh.keepalive.enabled`, `presentation.title`, or `mcp.access.preset`.
Renames require a migration alias and documentation in `doc/configuration/options.md`.

Merge semantics are explicit.
Most scalar values use first-winning resolution after priority ordering.
Collection values must choose replacement, append, keyed merge, or deny-merge behavior in the descriptor.
Sensitive or dangerous options may declare that they cannot be set by remote sources or exposed through MCP summaries.

The descriptor distinguishes these value states:

- unset: no layer contributed a value;
- inherit: this target deliberately falls through to less specific layers;
- explicit value: this layer contributes a concrete value;
- blocked: a layer tried to contribute a value but a stronger lock prevented it;
- invalid: a source provided a value that failed descriptor validation.

### Layers And Targets

A `ConfigurationLayer` is a set of entry values from one source for one target.
It records source id, target id, target kind, priority, lock state, read/write capability, refresh timestamp when applicable, and a value map keyed by entry id.
Layers do not hold Swing components, SSH sessions, terminal buffers, MCP protocol objects, or mutable runtime internals.

`ConfigurationTarget` identifies where a layer applies.
Initial target kinds are application, tag, metatag, profile, virtual profile, and active session.
The existing scopes map onto these target kinds during migration.
Application and tag targets can provide inherited values.
Profile and virtual-profile targets provide direct values or Audatty-owned overlays.
Active-session targets remain runtime-only and are not persisted unless a later ADR introduces session restoration.
Transient workflow tags belong to persistent session state rather than durable configuration.
They survive application restart, but they are task state and should be easy to delete when an incident, change, or investigation ends.

`EffectiveConfiguration` is the read model produced by resolving descriptors and layers for a selected profile or session.
It exposes the resolved value, winning source, winning target, contributing layer, lock state, and diagnostics for ignored, invalid, or blocked candidates.
The app uses this object to open SSH sessions, configure terminal presentation, show configuration editors, and build safe read-only MCP summaries.

### Sources

Local Audatty JSON remains the first writable source.
It owns application settings, Audatty-managed tags, user-defined profiles, local overlays, and user customizations.
Local Audatty JSON also owns view definitions.
Views are local user preferences and are not imported from enterprise sources in the first implementation wave.

The OpenSSH source remains a virtual read-only source.
It exposes externally-owned connection fields and accepts Audatty-owned overlays without mutating `~/.ssh/config`.
Unsupported OpenSSH directives remain ignored or surfaced as read-only metadata until a compatibility ADR accepts behavior for them.

Remote or enterprise sources are read-only in the first implementation wave.
They may define profiles, tags, metadata, policy values, priorities, and locks.
Writable remote persistence requires a later ADR that defines authentication, authorization, conflict handling, audit, offline behavior, and rollback.
They may also define source-associated tags that provide inventory classification, stale-entry policy, or policy defaults for all profiles from the source.
External source contents are locally cached.
The cache keeps profiles and metadata browsable when the source is offline, slow, or temporarily unavailable.
Cached source data remains read-only and must be clearly marked with source health and freshness.

Several enterprise source adapters should normalize into the same internal model.
Near-term source shapes include plain host lists, Ansible inventory, LDAP-backed inventory, REST-backed inventory, Git-hosted Audatty configuration, and OpenSSH configuration.
Adapters may preserve source-specific metadata, but the effective-configuration resolver consumes normalized descriptors, layers, targets, tags, and metadata.

Profiles from different sources are never merged automatically.
The stable profile identity is source-qualified.
When two sources expose the same host name or display name, Audatty must distinguish the profiles in UI and diagnostics by source or another source-provided qualifier.
Automatic hostname-based correlation is intentionally rejected because enterprise inventories can describe the same host through different responsibilities, routes, tenants, or operational scopes.

Every source declaration must define:

- stable source id;
- source type;
- display name;
- enabled state;
- trust level;
- read/write capability;
- refresh behavior;
- failure behavior;
- cache policy;
- whether the source may lock values;
- whether the source may contribute credential references;
- stale-entry cleanup policy.

Source failures must fail closed for security-sensitive values.
If a cached enterprise source is unavailable, Audatty may show cached profiles and read-only metadata when the source declaration permits cache use and the UI clearly marks them stale.
Connection opening must refuse profiles whose required connection fields are unavailable, invalid, or blocked by failed policy resolution.
Connection opening may use cached connection fields only when the source cache policy allows offline use and the effective policy can still be resolved safely.

Stale-entry cleanup is itself configuration.
The global default defines whether stale profiles are kept, hidden, archived, or offered for local overlay cleanup after confirmation.
Source-associated tags or source declarations may override the global default when the source is responsible for short-lived infrastructure.
Destructive cleanup of local overlays must require explicit confirmation unless a later ADR accepts unattended cleanup.

### Tags And Metatags

Audatty will introduce hierarchical tags as first-class configuration targets.
A tag has a stable id, label, optional parent id, optional sort key, priority, presentation metadata, and an optional configuration layer.
The label is user-facing and may change.
The id is stable and is used for membership, persistence, imports, exports, and effective-value diagnostics.

A profile may belong to multiple tags.
Tag membership may be contributed by any source.
Audatty-owned local membership is writable in local JSON.
Enterprise source membership is read-only unless a later ADR accepts writable source support.
Tags are not required to hold configuration.
Many tags are pure grouping or filtering aids.
Incident tags, change tags, and investigation tags usually live in persistent session state and normally have no configuration layer.
They may be dropped after the task is resolved without changing durable profile configuration.

Tag priority controls configuration resolution.
Root tags default to priority `1000`.
Child tags inherit priority unless they explicitly set one.
When multiple matched tags contribute the same entry, resolution sorts by priority, specificity, and stable id.
Specificity is derived from the distance between the profile and the contributing tag, with direct membership more specific than inherited ancestor membership.

A metatag is a named predicate over tags.
It contains include and exclude tag sets and may be used as a view root, filter, or configuration target when explicitly permitted.
Every tag has an implicit metatag with the same id that includes only that tag and excludes nothing.
Metatag predicates must be acyclic and deterministic.

Deleting a tag removes local membership and local tag-layer values after user confirmation.
Read-only source tags cannot be deleted from Audatty.
Renaming a tag changes only the label and does not affect memberships, overlays, history, or MCP summaries.
Moving a tag changes hierarchy and may change effective configuration, so the UI must preview impacted profiles before committing the move.

### Metadata, Facet Tags, And Views

Audatty distinguishes tags from profile metadata.
Tags group profiles and may optionally hold configuration layers.
Metadata qualifies profiles and drives filtering, sorting, warnings, policy, and view predicates.

Profile metadata is represented as typed key-value data with source provenance and freshness.
Keys are stable descriptor ids such as `inventory.customer`, `inventory.environment`, `system.role`, `operations.maintenanceWindow`, or `source.lastSeenAt`.
Values may be strings, enums, booleans, numbers, timestamps, time intervals, lists, or structured values when a descriptor justifies that complexity.
Metadata descriptors declare value type, validation, cardinality, redaction, freshness expectations, and whether local overlays are allowed.

Facet tags are a compact syntax for common string metadata facets.
The term is Audatty-specific and intentionally avoids GitLab scoped-label terminology.
For example, `customer::acme` maps to `inventory.customer = acme`, `env::prod` maps to `inventory.environment = prod`, and `role::database` maps to a multi-valued role facet.
Each supported facet-tag namespace should map to a metadata descriptor.
Unknown facet tags may be treated as local custom metadata only when the source or import mode permits open metadata.

Metadata descriptors define cardinality.
Some facets are single-valued, such as environment, customer, or lifecycle.
Other facets are multi-valued, such as role, capability, incident, or technology.
If a source provides multiple values for a single-valued facet, Audatty reports a source diagnostic instead of guessing.

Views are local predicates over tags, metadata, source ids, profile ids, and profile fields.
Example views include production database servers, servers associated with a customer, hosts in an incident, hosts in a maintenance window, or profiles from one source that have stale overlays.
Views do not change durable configuration.
If the same profile appears through several views, its effective configuration remains identical unless a later ADR introduces explicit runtime-only view layers.

### Time-Bounded Operational Metadata

Enterprise operation depends on time-bounded context.
ADR 0023 therefore treats maintenance windows, change freezes, incidents, change tickets, support hours, and source freshness as first-class metadata concerns.

Initial operational metadata descriptors should include maintenance windows, change-freeze state, active incident ids, approved change id, planned change interval, on-call team, service owner, customer-impact rating, risk level, lifecycle state, and last inventory refresh.
Maintenance windows use typed time intervals rather than string labels.
Incident and change metadata may be source-provided or locally tagged for short-term work.

Views and policy checks may use operational metadata.
For example, an operator can show production database servers for a customer that are currently inside a maintenance window.
Audatty can also warn when a production profile is opened outside an active maintenance window or during a change freeze.

Freshness is part of the value.
A stale maintenance-window or incident value can be dangerous in both directions.
When stale operational metadata affects warnings, policy, or profile visibility, the UI and MCP summaries must show freshness and source health.

### Resolution Algorithm

Effective configuration is resolved per target and descriptor.
Resolution is deterministic and must not depend on collection iteration order, GUI tree order, or source load timing.

The resolver applies candidates in this order:

1. Built-in descriptor default.
2. Application/global layers.
3. Matched tag and metatag layers sorted by priority, specificity, and stable id.
4. Source-owned profile layers and Audatty-owned virtual-profile overlays.
5. Direct profile values.
6. Runtime active-session layers.

Higher-priority managed layers may lock an entry.
A locked winning layer prevents lower-priority or less specific layers from overriding that entry.
Blocked candidates are retained in diagnostics so the editor can explain why a user-visible value cannot be changed.

Grouping-only tags do not participate in configuration resolution unless they explicitly carry a configuration layer.
Transient session-state tags are grouping-only by default.
Classification tags and policy tags may contribute configuration or policy when their descriptors allow it.

Direct profile values normally win over inherited tags and application defaults.
They do not win over a higher-priority locked managed layer.
This lets enterprise policy prevent unsafe local overrides while preserving local customization for ordinary preferences.

Invalid candidate values are ignored for resolution and reported as diagnostics.
If a required descriptor has no valid resolved value, the effective configuration is incomplete and the caller must refuse the operation that needs it.
For example, SSH connection opening must not proceed without valid host, port, username policy, authentication policy, and host-key policy inputs.

### Credential References

Audatty configuration may contain `CredentialReference` values only as non-secret pointers.
A credential reference identifies a vault provider, credential key, intended use, optional display label, and source provenance.
It must not contain passwords, passphrases, private key contents, tokens, PINs, or raw secret material.

Vault providers are deferred.
Until a credential-storage ADR chooses one, Audatty continues to use transient sensitive-input prompts and JSON-backed sensitive text entries with explicit warnings that they are not a protected vault.
MCP summaries must never reveal credential reference internals beyond bounded non-sensitive labels and availability state.

## UI And Workflow Consequences

The connection manager tree becomes a projection, not the storage model.
Audatty may show trees rooted at the internal source, an OpenSSH virtual source, a tag, or a metatag.
A profile may appear in multiple projected views while still resolving to one effective configuration for session launch.
Profiles from different sources with the same host or display name appear as separate source-qualified profiles.
The UI must make that qualification visible enough that operators do not accidentally use the wrong inventory source.

The active profile list can switch to a local view that fits the task being solved.
Typical views include production database servers, all servers for one customer, profiles affected by an incident, profiles assigned to the current change, and servers whose maintenance window is active now.
Views are local and may be created, renamed, deleted, and reordered without changing source data.

Configuration editors must show enough provenance to explain important values.
For each editable group, the UI should be able to display effective value, source, target, lock state, read-only state, validation problems, and pending local edits.
Editors must distinguish "inherit", "set locally", "blocked by policy", and "source read-only".
Editors must also distinguish durable configuration tags from transient session-state tags and metadata predicates.

The existing modular tab model remains the presentation entry point.
Tabs should be selected by descriptor scope and target kind rather than hard-coded source types as the generalized model matures.
Corusco-generated forms may reduce Swing binding boilerplate, but save, revert, validation, authorization, and persistence remain Audatty application behavior.

`doc/configuration/options.md` becomes the option inventory for descriptors, scope rules, inheritance behavior, validation, UI placement, and open design questions.
Any implementation change that adds or changes a descriptor must update that document in the same change.
Operational metadata descriptors and stale-entry cleanup descriptors must be documented there as they are introduced.

## Module Boundaries

The descriptor, layer, target, source declaration, resolver, effective-configuration, and provenance DTOs belong in `:settings`.
They must stay independent of Swing, SSH transport, MCP protocol handlers, terminal buffers, and platform runtime details.

The `:app` module loads configured sources, coordinates source refresh, builds projected connection views, owns local editing workflows, persists Audatty JSON changes, and passes effective settings to runtime services.
It also owns persistent session state for transient tags and task-local view state.

The `:ssh` module consumes already-resolved connection parameters.
It must not load configuration sources, inspect tags, or implement precedence logic.
It must continue enforcing host-key verification and authentication policy through the existing SSH boundary.

The `mcp:*` modules consume app facade DTOs.
MCP may expose read-only configuration summaries, profile discovery, descriptor metadata, and effective-value explanations after redaction.
MCP must not access vault contents, private key paths, raw terminal contents, raw probe output, or mutable settings internals.

The `:terminal:core` module remains free of settings persistence.
It may consume resolved terminal-policy or parser settings through narrow runtime value objects only.

## MCP Posture

The first MCP-facing configuration capability is read-only introspection.
Useful read-only outputs include descriptor metadata, source health, profile list filters, view summaries, effective-value explanations, operational metadata freshness, and redacted policy summaries.

Configuration mutation through MCP remains deferred.
Before MCP mutation is accepted, a later ADR must define preview payloads, authorization levels, operator confirmation, audit records, conflict reporting, dry-run validation, rollback expectations, and source write capabilities.

All MCP configuration summaries must be redacted by descriptor classification and source policy.
They must not include secrets, private key paths, raw terminal data, raw probe output, cached remote secrets, or vault lookup material.

## Implementation Start Contract

The first implementation slice must be intentionally narrow.
It introduces the typed configuration explanation model without changing persisted JSON, source loading, UI behavior, SSH launch behavior, or MCP behavior.
The goal is to make the current application, group, server, virtual-server, and session settings explainable through the future model before replacing inheritance or persistence internals.

The first slice adds these `:settings` contracts:

- `ConfigurationEntryDescriptor<T>` with id, label, value type, scope set, default value, merge strategy, secret classification, and validator.
- `ConfigurationValue<T>` with descriptor id, value state, value, and optional validation problem.
- `ConfigurationLayer` with source id, target id, target kind, priority, lock flag, capability flags, refresh timestamp, and values keyed by descriptor id.
- `EffectiveConfiguration` with resolved entries keyed by descriptor id and a diagnostic list.
- `EffectiveConfigurationEntry<T>` with descriptor, resolved value, winning source id, winning target id, lock state, and candidate summary.
- `ConfigurationDiagnostic` with descriptor id, source id, target id, severity, reason code, and redacted message.
- `ConfigurationDescriptorRegistry` as the stable registry for built-in descriptors.

The first slice should model value states as explicit data, not as `null`.
Initial states are unset, inherit, explicit, blocked, and invalid.
JSON-specific representation is not part of the first slice because no new persisted shape is introduced.

The first built-in descriptor set is deliberately small:

- `terminal.font.family`;
- `terminal.font.size`;
- `terminal.scrollback.size`;
- `terminal.paste.policy`;
- `ssh.authentication.method`;
- `ssh.privateKey.reference`;
- `profile.host`;
- `profile.port`;
- `profile.username`;
- `mcp.access.preset`;
- `inventory.environment`;
- `inventory.customer`;
- `system.role`;
- `operations.maintenanceWindow`;
- `source.lastSeenAt`;
- `source.lifecycle`.

The first current-record mapping is:

- `ApplicationSettings.terminalPreferences()` becomes an application layer for terminal descriptors.
- `ConnectionGroup.terminalPreferences()` and `ConnectionGroup.authenticationSettings()` become inherited group-compatible layers.
- `SavedServerProfile` becomes a direct profile layer for connection, authentication, terminal, MCP, keepalive, anti-idle, presentation, and forwarding descriptors that already exist in current records.
- `VirtualServerOverlay` becomes a virtual-profile overlay layer for Audatty-owned virtual-server descriptors.
- `ConfigurationSourceSettings` becomes the source declaration for existing internal and OpenSSH sources.
- `EffectiveConnectionSettings.resolve(...)` remains the behavior baseline that the first explainer must match for terminal and authentication values.

The first resolver implementation must be read-only.
It may create layers from existing records and produce `EffectiveConfiguration`, but it must not write back through the new contracts.
It must emit diagnostics for invalid, blocked, and ignored candidates, even when the first implementation only exercises invalid and ignored candidates.

Equal-priority tie handling must be deterministic.
When two candidates have the same priority and specificity, the resolver sorts by source declaration order, then target id, then descriptor id.
If two otherwise equivalent candidates provide different explicit values, the resolver keeps the deterministic winner and emits a conflict diagnostic.

Source cache and session-state storage are not part of the first slice unless an implementation stage explicitly targets them.
When introduced, durable configuration stays in the existing application settings file, transient tags and local view state go into a versioned session-state file, and external inventory snapshots go into a versioned source-cache area.
The exact filenames and directory layout are implementation details of the storage slice and must be documented with that slice.

Implementation must proceed as separate coherent commits.
Each commit should leave the repository compiling and should include the code, tests, and documentation needed for that stage.
Suggested commit-sized stages are:

1. `ATY-23 Add configuration descriptor contracts`.
   Add descriptor, value, layer, target, diagnostic, registry, and focused `:settings` tests.
2. `ATY-23 Explain current effective settings`.
   Add adapters from existing settings records to layers and prove terminal/authentication explanation matches `EffectiveConnectionSettings`.
   **Current-settings explanation completed.** `EffectiveConnectionExplainer` provides the read-only saved-profile view and has parity tests for the current resolver.
   The proposed generalized layer adapters remain pending.
3. `ATY-23 Register initial descriptors and docs`.
   Add the first descriptor registry entries and update `doc/configuration/options.md` for descriptor ids, scope, merge behavior, and redaction.
4. `ATY-23 Add local view and transient tag state`.
   Add the versioned session-state model, local view definitions, transient tag persistence, and tests proving views do not alter effective configuration.
   **Saved views completed.** `ViewOrganization` and `SavedInventoryView` persist personal filters in the configuration tree.
   The separate session-state store for transient tags remains pending.
5. `ATY-23 Add source cache contracts`.
   Add source cache policy enums, cached-source DTOs, offline browsing behavior, and tests for stale source health.
   **File inventory cache completed.** `FileInventoryCache` and `FileInventorySources` support last-known-good snapshots, stale browsing, and refusal to open stale profiles.
   The proposed generic cache contracts remain pending.
6. `ATY-23 Add metadata and facet tags`.
   Add metadata descriptors, facet-tag parsing, cardinality validation, and view predicates over metadata.
   **Inventory facets completed.** `InventoryFacet`, `InventoryFacets`, and `InventoryQuery` support typed inventory metadata and filter predicates.
   General facet tags remain pending.
7. `ATY-23 Add operational metadata policy`.
   Add maintenance-window, incident, change-freeze, freshness, stale-entry cleanup descriptors, and warning/blocking policy tests.

## Migration Strategy

Implementation should proceed in compatibility-preserving slices.
The first slice introduces descriptors and effective-configuration explanation for existing application, group, internal-server, virtual-server, and session scopes.
It should keep current persisted JSON readable and writable.

The second slice introduces tag metadata and projected views without changing SSH launch behavior.
Existing groups can be represented as internal-source tree nodes and may also be mirrored into local tags if a migration needs tag-based views.
This slice should also introduce persistent session-state storage for transient tags and local view definitions.

The third slice migrates field-specific inheritance helpers onto the common resolver.
Terminal preferences and authentication inheritance are the first candidates because they already have deterministic tests and visible UI behavior.

The fourth slice introduces read-only enterprise or remote sources.
Those sources should contribute metadata, tags, and policy first.
Writable remote settings, credential storage, and MCP mutation remain later ADR topics.

The fifth slice introduces operational metadata descriptors and stale-entry cleanup policy.
Maintenance windows, change freezes, incident scopes, source freshness, and stale profile visibility are the first candidates.

## Validation

Automated tests must cover legacy `rootGroup` and ADR 0019 `configurationTree` migration.
They must prove that existing settings files continue to load and save in the supported current format.

Resolver tests must cover deterministic conflict resolution across built-in defaults, application layers, tag layers, source layers, overlays, profile layers, and runtime layers.
They must cover lock and priority behavior, including diagnostics for blocked local overrides.

Tag tests must cover hierarchy, membership, implicit metatags, explicit metatag include/exclude predicates, cycle rejection, rename behavior, delete behavior, move impact, and stable ordering.
They must also cover transient session-state tags that survive restart, remain grouping-only by default, and can be deleted without changing durable configuration.

View tests must cover local view predicates over tags, metadata, source ids, profile ids, and profile fields.
They must prove that a view changes profile visibility but does not change effective configuration.

Metadata tests must cover typed descriptors, facet-tag parsing, single-valued facet conflicts, multi-valued facets, freshness, source provenance, and unknown metadata handling.
Operational metadata tests must cover maintenance-window interval matching, change-freeze warnings, incident membership, and stale operational values.

Source tests must cover OpenSSH virtual overlays without mutating OpenSSH files.
They must cover disabled sources, stale cached sources, failed refresh, read-only sources, invalid source values, source-qualified profile identity, profile display-name collisions, and the absence of automatic merging.
They must cover stale-entry cleanup policy at global and source-associated tag levels.
They must prove that cached external profiles remain browsable while the source is offline and that connection opening follows the source cache policy.

Security tests must prove that passwords, passphrases, private key contents, tokens, raw terminal contents, raw probe output, and vault contents are not written to Audatty JSON, logs, MCP output, provenance diagnostics, or effective-configuration summaries.

UI tests must cover effective value display, source/provenance display, read-only state, lock state, validation problems, pending edits, save, and revert.
They must cover source-qualified duplicate names, local view switching, transient tag cleanup, metadata filtering, and operational freshness warnings.
MCP tests must cover read-only introspection, redaction, source-health reporting, operational metadata freshness, view summaries, and failure results for attempted mutation while mutation remains unsupported.

Documentation validation must include `doc/configuration/options.md` updates for descriptor additions or semantic changes.
Markdown changes should preserve the repository convention of one sentence per line.

## Consequences

Audatty gets a flexible model for enterprise-scale configuration without immediately committing to writable remote configuration or stored secrets.
The model makes value provenance explainable and testable.
It also creates a stable contract for UI, MCP introspection, documentation, and future import/export tooling.

The cost is a larger settings architecture.
Implementation must avoid a risky bulk rewrite by adding descriptors, layers, and resolver behavior incrementally beside the current records.
The first useful implementation should be explanation and validation over existing settings, not a complete replacement of all configuration UI.

## Open Questions

- Which enterprise source formats should be considered first after OpenSSH: local JSON bundle, signed remote JSON, Git-managed repository, HTTP endpoint, or directory-service-backed inventory?
- Should profile membership in tags be editable from the profile editor, the tag editor, or both?
- Should metatag configuration layers be allowed in the first tag implementation, or should metatags initially be views only?
- Which descriptor merge semantics are needed for port forwarding, environment variables, policy lists, and future probe catalogs?
- What source trust levels are sufficient for the first enterprise source wave?
- Which credential-store backend should a future vault ADR evaluate first on Windows, Linux, and macOS?
- What is the minimum read-only MCP configuration explanation that is useful without exposing operationally sensitive metadata?
- Which facet-tag namespaces should be built in: environment, customer, role, service, technology, incident, lifecycle, or owner?
- Which operational metadata should block connection opening, which should warn, and which should only affect filtering?
- Should stale-entry cleanup ever delete local overlays automatically, or should cleanup remain confirm-only in all user-facing modes?
