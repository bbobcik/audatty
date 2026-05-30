---
name: audatty-swing-gui
description: "Use this skill when changing Audatty Swing GUI architecture, main-window composition, dialogs, configuration panels, toolbar/palette components, layout persistence, or app GUI package structure."
---

# Audatty Swing GUI Architecture

Use logical Swing components instead of assembling raw widgets in top-level factories.

## Component Boundaries

- Keep top-level windows composed from named components such as shell panels, manager panels, workspace panels, status
  bars, palettes, and menus.
- Put each component's internal layout inside that component.
- Use MigLayout for form-like and toolbar-like components unless a standard Swing container is the correct component,
  such as `JSplitPane`, `JScrollPane`, or a terminal host panel.
- Keep component-owned Swing models near the component that owns them.
- Expose component state through small methods and listener/event APIs instead of letting parent windows inspect child
  widgets directly.
- Prefer `Action` objects for commands that appear in menus, toolbars, palettes, and shortcuts.

## Dependency Injection

- Prefer Guice construction for shared GUI components, component factories, services, and reusable models.
- Direct construction is acceptable only for private child panels whose lifetime is fully owned by the parent component.
- Keep dependency injection at architectural seams; do not inject every label, button, or private helper panel.

## Layout And Persistence

- Centralize recurring visual constants, fonts, borders, and repeated MigLayout strings in GUI helper classes.
- Keep unique, component-specific layout definitions next to the component that owns them.
- Persist implicit layout state through settings records, not ad hoc local files.
- Treat persisted layout state as implicit configuration and do not add preferences-dialog controls unless explicitly
  requested.
- Keep window position out of persisted settings unless a task explicitly handles multi-monitor and DPI behavior.
- Persist split divider locations, component sizes, tree expansion, and restored selections only through stable logical
  keys.
- Never persist Swing row numbers, `TreePath.toString()`, component object identities, raw terminal output, or
  runtime-only session identities as durable configuration.

## Package Structure

- Place main-window shell composition under `cz.auderis.audatty.app.gui.shell`.
- Place connection-manager components, tree models, node keys, and renderers under
  `cz.auderis.audatty.app.gui.connection`.
- Place configuration GUI adapters under `cz.auderis.audatty.app.gui.config`.
- Place dialog-only UI under `cz.auderis.audatty.app.gui.dialog` when it is moved out of the root package.
- Place presentation-mode operator UI under `cz.auderis.audatty.app.gui.presentation`.
- Do not move MCP operations, SSH transport, terminal core, or settings logic merely to clean up GUI packages.

## Validation

- Add focused model tests for tree keys, selection restore, expansion restore, and action-state rules.
- Add settings tests for implicit layout settings defaulting and JSON compatibility.
- Add lightweight GUI assembly tests that verify high-level components are used.
- Run `.\gradlew.bat build` and the app smoke test after GUI wiring changes.

## Configuration Editors

- Do not place Save buttons inside individual configuration tabs.
- Let the containing dialog or modeless panel provide central Save and Revert actions.
- Tab models should expose pending edits through explicit save and revert operations so editors can share one action
  surface.
- Prefer model-driven binding between settings values and Swing components over direct ad hoc field reads inside each
  tab.

## Keyboard Actions

- Prefer Swing `InputMap` and `ActionMap` registration for keyboard control.
- Keep command actions centralized so menus, palettes, toolbars, and input maps reuse the same `Action` instances.
- Treat hardcoded key bindings as the initial default map only, so a future settings-backed keymap can replace it.

## Library Choices

- Consider SwingX when a task needs mature Swing extensions such as prompt text fields, sorting/filtering helpers, task
  panes, or richer tables.
- Add SwingX only through `gradle/libs.versions.toml` after checking maintenance state, Java compatibility, transitive
  dependencies, look-and-feel fit, and whether the same result is simpler with standard Swing.
