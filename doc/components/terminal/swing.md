# Swing terminal

## Overview

This package renders terminal state and converts Swing interaction into terminal input bytes.

## Interface

- [`TerminalPanel`](../../../terminal/swing/src/main/java/cz/auderis/audatty/terminal/swing/TerminalPanel.java) accepts backend bytes through `acceptOutput` and exposes the outbound input stream through `addInputListener`.
- [`TerminalInputEncoder`](../../../terminal/swing/src/main/java/cz/auderis/audatty/terminal/swing/TerminalInputEncoder.java#L19) and [`TerminalMouseEncoder`](../../../terminal/swing/src/main/java/cz/auderis/audatty/terminal/swing/TerminalMouseEncoder.java#L19) encode key, paste, and mouse input using the applicable terminal modes.
- [`TerminalPastePolicyEvaluator`](../../../terminal/swing/src/main/java/cz/auderis/audatty/terminal/swing/TerminalPastePolicyEvaluator.java#L8) and [`TerminalPasteReviewRequest`](../../../terminal/swing/src/main/java/cz/auderis/audatty/terminal/swing/TerminalPasteReviewRequest.java#L14) carry paste decisions and review between the panel and its host.
- [`TerminalMirrorPanel`](../../../terminal/swing/src/main/java/cz/auderis/audatty/terminal/swing/TerminalMirrorPanel.java#L23) provides a display-only view of an existing screen, and [`TerminalPanelPreferences`](../../../terminal/swing/src/main/java/cz/auderis/audatty/terminal/swing/TerminalPanelPreferences.java#L10) supplies its appearance settings.
- [`TerminalSelection`](../../../terminal/swing/src/main/java/cz/auderis/audatty/terminal/swing/TerminalSelection.java) owns gesture endpoints, current and previous captures, and selection hit testing.
- [`TerminalKeyboardHandler`](../../../terminal/swing/src/main/java/cz/auderis/audatty/terminal/swing/TerminalKeyboardHandler.java) and [`TerminalMouseHandler`](../../../terminal/swing/src/main/java/cz/auderis/audatty/terminal/swing/TerminalMouseHandler.java) route Swing input, and [`TerminalViewport`](../../../terminal/swing/src/main/java/cz/auderis/audatty/terminal/swing/TerminalViewport.java) owns the scrollback viewport and scrollbar.

## Invariants

- `TerminalPanel.emitPasteText` checks target and permission before inspection, after review, and at the write boundary, and it inspects edited text again before sending.
- `TerminalPanel.acceptOutput` defers rendering during synchronized output until the mode clears or its repaint timer fires.
- [`TerminalMirrorPanel`](../../../terminal/swing/src/main/java/cz/auderis/audatty/terminal/swing/TerminalMirrorPanel.java#L36) uses the source terminal grid to choose a font and leaves the source grid dimensions unchanged.

## Side Effects

- `TerminalPanel.acceptOutput` mutates the screen via the parser and schedules Swing repaint work.
- `TerminalPanel.copyVisibleTextToClipboard` and `TerminalPanel.pasteClipboardText` access the clipboard.
- `TerminalPanel.emitPasteText` can invoke a reviewer, publish paste activity, and send encoded bytes through an authorized writer.

## Verification

From the repository root, run `bash ./gradlew :terminal:swing:test` or `./gradlew.bat :terminal:swing:test` in PowerShell.
