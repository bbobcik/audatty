# ADR 0020: SwingX Evaluation

## Status

Proposed

## Date

2026-05-30

## Context

Audatty is intentionally a Swing desktop application.
Recent GUI work is moving the app toward named components, shared models, centralized layout helpers, and reusable
actions.
Standard Swing remains stable, but some missing conveniences create repeated local code in forms, tables, search fields,
trees, and task-style panels.
SwingX extends Swing with richer components and helpers that may reduce boilerplate in these areas.

## Decision

Do not add SwingX as part of the current cleanup slice.
Evaluate it as a focused dependency proposal before adopting it.

SwingX advantages are real for this codebase.
It offers mature Swing-native components, richer table and tree helpers, prompt fields, highlighters, task panes, and
established interaction patterns without replacing Swing.
It would fit better than a different GUI framework when the goal is to keep Swing input maps, action maps, look-and-feel
behavior, and existing MigLayout forms.

SwingX also carries risks.
Its maintenance pace and modern Java compatibility need verification.
It adds another UI dependency and may bring look-and-feel inconsistencies if mixed carelessly with plain Swing.
Some SwingX helpers overlap with small Audatty-specific models that are already clearer than a general-purpose library
abstraction.
Adopting it opportunistically could fragment GUI style unless component usage rules are defined first.

## Consequences

Future GUI work may introduce SwingX only through `gradle/libs.versions.toml`.
The adopting change should include a small usage target, compatibility check, and before-or-after simplification
evidence.
Good first candidates are searchable lists, sortable/filterable diagnostics tables, prompt fields, and task-pane style
configuration group navigation.
Do not add SwingX merely because a component exists when standard Swing plus existing Audatty helpers is already simple.

## Validation

Before adoption, run the normal Gradle build on the active Java version.
Verify that SwingX components render acceptably with the installed look and feel.
Add focused GUI-model tests for any behavior that moves from local code into SwingX-backed components.
