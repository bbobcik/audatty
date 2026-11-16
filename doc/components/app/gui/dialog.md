# Shared Desktop Dialogs

## Overview

This package provides common resizing behavior, terminal search, and font selection for application dialogs.

## Interface

- [`ResizableOptionPane`](../../../../app/src/main/java/cz/auderis/audatty/app/gui/dialog/ResizableOptionPane.java) and [`ResizableFileChooser`](../../../../app/src/main/java/cz/auderis/audatty/app/gui/dialog/ResizableFileChooser.java) create resizable Swing dialogs.
- [`FontChooserDialog.choose`](../../../../app/src/main/java/cz/auderis/audatty/app/gui/dialog/FontChooserDialog.java) selects a [`FontChoice`](../../../../app/src/main/java/cz/auderis/audatty/app/gui/dialog/FontChoice.java) through native Windows or Swing controls.
- [`TerminalFindDialog`](../../../../app/src/main/java/cz/auderis/audatty/app/gui/dialog/TerminalFindDialog.java) searches text retained by a terminal panel.

## Invariants

- `FontChooserDialog.choose` attempts the native chooser on Windows when a showing owner exists and uses the Swing fallback if the native chooser is unavailable.
- `TerminalFindDialog` searches the main screen in bounded event-dispatch turns.

## Side Effects

- `FontChooserDialog` shows the appropriate chooser and logs recoverable native failures.
- `TerminalFindDialog` reveals matches in the terminal panel and closes its action bindings on disposal.

## Verification

From the repository root, run `bash ./gradlew :app:test` on Linux or `./gradlew.bat :app:test` on Windows.
