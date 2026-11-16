# Swing terminal module

## Overview

Renders terminal state, encodes Swing input, and mediates selection, paste, and display mirroring.

## Package Contracts

- [Swing terminal](../../doc/components/terminal/swing.md) covers rendering, input, and paste review.

## Interface

`TerminalPanel` accepts backend output and emits encoded input, and `TerminalMirrorPanel` displays an existing screen. [`TerminalPanel`](./src/main/java/cz/auderis/audatty/terminal/swing/TerminalPanel.java)

## Invariants

The paste path checks current target and permission and re-inspects text modified in review. [`TerminalPanel`](./src/main/java/cz/auderis/audatty/terminal/swing/TerminalPanel.java)

## Side Effects

`TerminalPanel` schedules repaints, accesses the clipboard, and dispatches authorized input to the host. [`TerminalPanel`](./src/main/java/cz/auderis/audatty/terminal/swing/TerminalPanel.java)

## Verification

From the repository root, run `bash ./gradlew :terminal:swing:test` or `./gradlew.bat :terminal:swing:test` in PowerShell.
