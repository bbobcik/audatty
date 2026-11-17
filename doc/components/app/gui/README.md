# Shared Swing Presentation

## Overview

This package groups shared visual defaults, labels, layouts, and the main Swing presentation packages.

## Interface

- [`GuiDefaults.install`](../../../../app/src/main/java/cz/auderis/audatty/app/gui/GuiDefaults.java) supplies shared Swing defaults.
- [`GuiLayouts`](../../../../app/src/main/java/cz/auderis/audatty/app/gui/GuiLayouts.java) provides common MigLayout constraints.
- [`SettingsLabels.choice`](../../../../app/src/main/java/cz/auderis/audatty/app/gui/SettingsLabels.java) formats settings choices, and [`WorkspaceIcon`](../../../../app/src/main/java/cz/auderis/audatty/app/gui/WorkspaceIcon.java) paints the workspace icons.
- [Configuration views](./config.md) build and display configuration editors.
- [Connection tree models](./connection.md) publish tree selection and activation.
- [Diagnostic views](./diagnostics.md) display live communication.
- [Shared dialogs](./dialog.md) provide search, chooser, and option dialog behavior.
- [Session overview](./presentation.md) presents session selection.
- [`gui.mcp`](../../../../app/src/main/java/cz/auderis/audatty/app/gui/mcp/package-info.java) presents MCP approval requests, desktop attention, and one-time token display.
- [`gui.forwarding`](../../../../app/src/main/java/cz/auderis/audatty/app/gui/forwarding/package-info.java) manages reviewed named forwarding connections independently of terminal sessions.
- [`gui.probe`](../../../../app/src/main/java/cz/auderis/audatty/app/gui/probe/package-info.java) presents reviewed single-target and canary probe workflows.
- [Main window shell](./shell.md) mounts the application workspace.

## Invariants

- `GuiLayouts` centralizes shared form spacing and column constraints.
- `WorkspaceIcon.paintIcon` uses a copied graphics context for its drawing.

## Side Effects

- `GuiDefaults.install` updates the application-wide Swing UI defaults.

## Verification

From the repository root, run `bash ./gradlew :app:test` on Linux or `./gradlew.bat :app:test` on Windows.
