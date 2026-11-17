# Main Window Shell

## Overview

This package composes the main work area, connection panel, menus, and session views.

## Interface

- [`MainWindowShellPanel`](../../../../app/src/main/java/cz/auderis/audatty/app/gui/shell/MainWindowShellPanel.java) composes the connection manager and [`WorkspacePanel`](../../../../app/src/main/java/cz/auderis/audatty/app/gui/shell/WorkspacePanel.java) with the workspace visibility controls.
- [`MainMenuFactory`](../../../../app/src/main/java/cz/auderis/audatty/app/gui/shell/MainMenuFactory.java) and [`MainWindowKeyBindings`](../../../../app/src/main/java/cz/auderis/audatty/app/gui/shell/MainWindowKeyBindings.java) attach application actions to menus and keyboard shortcuts.
- [`SessionTerminalView`](../../../../app/src/main/java/cz/auderis/audatty/app/gui/shell/SessionTerminalView.java) hosts a terminal component and its session header controls.
- [`DetachedSessionWindow`](../../../../app/src/main/java/cz/auderis/audatty/app/gui/shell/DetachedSessionWindow.java) mounts a session view in a separate frame.
- [`WorkspaceArrangementController`](../../../../app/src/main/java/cz/auderis/audatty/app/gui/workspace/WorkspaceArrangementController.java) owns display-transition capture, placement decisions, recovery, and deferred workspace saves while the desktop wiring supplies Swing and persistence effects.

## Invariants

- `MainWindowShellPanel.setChromeVisibility` preserves the expanded divider location when the connection pane is hidden.
- [`WindowPlacementSupport.restoreBounds`](../../../../app/src/main/java/cz/auderis/audatty/app/gui/shell/WindowPlacementSupport.java) calculates bounds against the chosen display's work area.
- Workspace placement retains the last stable arrangement across display recovery and parks detached sessions only when their windows can safely be docked.

## Side Effects

- `WorkspacePanel.showContent` replaces the mounted Swing content and revalidates the workspace.
- `DetachedSessionWindow` delegates return and close requests to the supplied actions.

## Verification

From the repository root, run `bash ./gradlew :app:test` on Linux or `./gradlew.bat :app:test` on Windows.
