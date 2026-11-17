# ADR 0022: Corusco Swing Presentation Models

## Status

Accepted

## Date

2026-06-17

## Context

Audatty is a Swing desktop application with a growing set of hand-built dialogs, tables, action sets, configuration
tabs, and model adapters.
Recent GUI work has already moved toward named components, shared models, centralized layout helpers, reusable actions,
and modular configuration tabs.
That direction remains sound, but several screens still duplicate Swing field state, radio-button groups, document
listeners, table column metadata, save and revert plumbing, command enabled-state updates, and test-only component
lookup.

Corusco is an Auderis Swing presentation library that provides typed presentation models, generated form and table
metadata, lifecycle-aware Swing bindings, command adapters, dialog helpers, table-state support, and Swing MVP testing
helpers.
It is already published to Maven Central under the `cz.auderis.corusco` group.
Audatty already declares Corusco coordinates in `gradle/libs.versions.toml`, so adoption should use the normal published
artifacts rather than a local composite build or local publication requirement.
The Corusco source tree is useful as reference material for current APIs, examples,
and generated-source review, but it is not the dependency source for Audatty.

Corusco overlaps with the SwingX evaluation in ADR 0020 only at the level of Swing convenience.
SwingX is a component library evaluation.
Corusco is a presentation-model and binding framework that keeps UI identity, validation, commands, and table metadata
typed and testable without JavaBeans property paths or runtime annotation scanning.

## Decision

Adopt Corusco as Audatty's preferred helper library for Swing presentation models, bindings, commands, dialogs, table
descriptors, table-state controllers, and Swing MVP tests.
Adoption is limited to presentation-layer simplification in `:app` and `:terminal:swing`.
Do not add Corusco to `:terminal:core`, `:ssh`, `:settings`, or `mcp:*` unless a later ADR explicitly justifies that
boundary change.

Corusco-generated sources are compile-time artifacts.
Audatty should review generated sources directly during code review and should avoid runtime annotation scanning,
reflective JavaBeans property lookup, and string property paths for new Corusco-backed UI wiring.
Annotations describe stable UI contracts, while business behavior, persistence, authorization, redaction, and
cross-field workflow logic remain ordinary Audatty Java code.

The first migration candidates are:

1. [x] Diagnostics log tables and command/button bindings.
   This behavior is local, testable, and can replace hand-written `AbstractTableModel` column metadata and repeated
   button action wiring with Corusco table descriptors and commands.
   The current log table uses generated column descriptors and typed commands, covered by `DiagnosticsLogTableModelTest`.
2. Preferences and configuration forms.
   `PreferencesDialog` and configuration tabs contain duplicated field state, radio maps, validation loops, and
   save/revert plumbing that fit generated `@SwingForm` edit records, form models, and dialog bindings.
   **Application preferences slice completed.** `PreferencesDialog` and the generated `Application*PreferencesEdit` bindings cover this slice.
   Saved-profile and group editors still use their own draft models.
3. SFTP and saved input-sequence workflows.
   These screens mix lists, commands, background work, transactional edits, and local validation, so they should follow
   after simpler Corusco patterns are established.
4. Main-window action metadata.
   `MainWindowFactory`, menus, toolbars, and key bindings can move toward `@UiAction`, `CommandSet`, and Swing action
   adapters, but this wave must preserve terminal accelerator reservation and selected-state behavior exactly.

`ConnectDialog`, `InputSequenceDialog`, and `CommandEditorDialog` are valid Corusco form, command, dirty-cancel, and
component-key test candidates when their transactional editing behavior is being changed or cleaned up.
`SftpTransferDialog` may use Corusco observable list or table adapters and command state, but SSH and SFTP transfer
logic remains in `:ssh` and app orchestration.

Keep dependency versions and aliases in `gradle/libs.versions.toml`.
Use the existing Maven Central coordinates for `corusco-core`, `corusco-swing`, `corusco-annotations`, and
`corusco-processor`.
Add `corusco-glazedlists` only if an Audatty screen adopts Glazed Lists row pipelines.

## Consequences

New Swing presentation code should prefer Corusco typed keys, generated descriptors, form models, command sets,
binding scopes, dialog controllers, and Swing MVP tester support when they reduce duplicated local infrastructure.
Existing Swing code does not need an immediate bulk rewrite.
Migrate one screen or subsystem at a time, and include before-or-after simplification evidence in the adopting change.

Audatty security and subsystem boundaries remain unchanged.
Corusco adoption must not bypass host-key verification, authentication policy, paste inspection, sensitive-input
handling, MCP authorization gates, redaction, audit behavior, or bounded diagnostics policies.
MCP protocol handlers must continue to depend on MCP-facing facades and DTOs rather than Swing widgets, SSH sessions,
or mutable terminal internals.
Terminal core remains free of Swing, SSH, MCP, settings, platform runtime details, and Corusco.

Corusco can make UI tests more stable by replacing private Swing-field assertions with component keys, command keys,
problem targets, and table descriptors.
That benefit depends on consistently marking components and exposing presenter commands through typed contracts.

## Validation

This ADR-only change does not require a Gradle test run.
The first implementation slice should run the AudEnv-recommended compact test command for affected modules, normally an
`:app:test` slice or the full `test` task when shared UI behavior changes.

Migration tests should be focused at the behavior owner:

- form-model tests for parse, validation, dirty, reset, and commit behavior;
- table descriptor and model tests for column names, classes, values, sorting, selection mapping, and table-state
  persistence;
- command tests for enabled state, selected state, shared menu or toolbar entry points, and key-binding behavior;
- Swing MVP or component-key tests where presenter and view wiring replaces direct private-field assertions.
