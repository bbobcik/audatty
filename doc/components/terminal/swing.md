# Swing terminal

## Overview

This package renders terminal state and converts Swing interaction into terminal input bytes.

## Interface

- [`TerminalPanel.acceptOutput`](../../../terminal/swing/src/main/java/cz/auderis/audatty/terminal/swing/TerminalPanel.java#L282) accepts backend bytes and [`TerminalPanel.addInputListener`](../../../terminal/swing/src/main/java/cz/auderis/audatty/terminal/swing/TerminalPanel.java#L311) exposes the outbound input stream to the host application.
- [`TerminalInputEncoder`](../../../terminal/swing/src/main/java/cz/auderis/audatty/terminal/swing/TerminalInputEncoder.java#L19) and [`TerminalMouseEncoder`](../../../terminal/swing/src/main/java/cz/auderis/audatty/terminal/swing/TerminalMouseEncoder.java#L19) encode key, paste, and mouse input using the applicable terminal modes.
- [`TerminalPastePolicyEvaluator`](../../../terminal/swing/src/main/java/cz/auderis/audatty/terminal/swing/TerminalPastePolicyEvaluator.java#L8) and [`TerminalPasteReviewRequest`](../../../terminal/swing/src/main/java/cz/auderis/audatty/terminal/swing/TerminalPasteReviewRequest.java#L14) carry paste decisions and review between the panel and its host.
- [`TerminalMirrorPanel`](../../../terminal/swing/src/main/java/cz/auderis/audatty/terminal/swing/TerminalMirrorPanel.java#L23) provides a display-only view of an existing screen, and [`TerminalPanelPreferences`](../../../terminal/swing/src/main/java/cz/auderis/audatty/terminal/swing/TerminalPanelPreferences.java#L10) supplies its appearance settings.

## Invariants

- [`TerminalPanel.emitPasteText`](../../../terminal/swing/src/main/java/cz/auderis/audatty/terminal/swing/TerminalPanel.java#L763) checks target and permission before inspection, after review, and at the write boundary, and it inspects edited text again before sending.
- [`TerminalPanel.acceptOutput`](../../../terminal/swing/src/main/java/cz/auderis/audatty/terminal/swing/TerminalPanel.java#L282) defers rendering during synchronized output until the mode clears or its repaint timer fires.
- [`TerminalMirrorPanel`](../../../terminal/swing/src/main/java/cz/auderis/audatty/terminal/swing/TerminalMirrorPanel.java#L36) uses the source terminal grid to choose a font and leaves the source grid dimensions unchanged.

## Side Effects

- [`TerminalPanel.acceptOutput`](../../../terminal/swing/src/main/java/cz/auderis/audatty/terminal/swing/TerminalPanel.java#L282) mutates the screen via the parser and schedules Swing repaint work.
- [`TerminalPanel.copyVisibleTextToClipboard`](../../../terminal/swing/src/main/java/cz/auderis/audatty/terminal/swing/TerminalPanel.java#L649) and [`TerminalPanel.pasteClipboardText`](../../../terminal/swing/src/main/java/cz/auderis/audatty/terminal/swing/TerminalPanel.java#L661) access the clipboard.
- [`TerminalPanel.emitPasteText`](../../../terminal/swing/src/main/java/cz/auderis/audatty/terminal/swing/TerminalPanel.java#L763) can invoke a reviewer, publish paste activity, and send encoded bytes through an authorized writer.

## Verification

From the repository root, run `bash ./gradlew :terminal:swing:test` or `./gradlew.bat :terminal:swing:test` in PowerShell.
