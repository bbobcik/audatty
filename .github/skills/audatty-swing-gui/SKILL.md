---
name: audatty-swing-gui
description: "Use when changing Audatty Swing GUI architecture, main-window composition, dialogs, configuration panels, toolbar or palette components, layout persistence, or app GUI package structure."
---

# Audatty Swing GUI

Use named logical components; avoid raw widget assembly in top-level factories.

## Boundaries

- Keep blocking SSH, SFTP, probe, and MCP work off the EDT.
- Do not move MCP, SSH, terminal core, or settings logic just to clean GUI packages.
- Keep component-owned Swing models near their component.
- Expose component state through small methods, listeners, or model APIs.
- Reuse `Action` instances across menus, toolbars, palettes, and key bindings.

## Layout And Packages

- Use MigLayout for forms/toolbars unless a standard Swing container fits better.
- Centralize repeated visual constants, borders, fonts, and MigLayout strings.
- Keep unique layout details next to the component.
- `cz.auderis.audatty.app.gui.shell`: main-window shell composition.
- `cz.auderis.audatty.app.gui.connection`: connection manager components, tree models, keys, renderers.
- `cz.auderis.audatty.app.gui.config`: configuration GUI adapters.
- `cz.auderis.audatty.app.gui.dialog`: extracted dialog-only UI.
- `cz.auderis.audatty.app.gui.presentation`: presentation-mode operator UI.

## Configuration UI

- No Save buttons inside individual configuration tabs.
- Containing dialogs/panels own Save and Revert.
- Tab models expose explicit save/revert for pending edits.
- Prefer model-driven binding over ad hoc Swing field reads.

## Layout Persistence

- Initialize dialogs from their preferred dimensions and allow the user to resize them without application-imposed window size limits.
- Use the shared resizable Swing option pane for confirmations, messages, and text input.
- Persist implicit layout state through settings records.
- Do not add preferences controls for implicit layout unless requested.
- Use stable logical keys for dividers, component sizes, tree expansion, and restored selections.
- Never persist Swing row numbers, `TreePath.toString()`, component identities, raw terminal output, or runtime session identities.

## Validation

- Add focused model/settings/assembly tests for changed GUI behavior.
- Run AudEnv-recommended narrow tests first.
- Run the normal Gradle build and app smoke test only for app startup, look-and-feel, shell composition, or cross-module GUI wiring changes.
