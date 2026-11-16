# Terminal core module

## Overview

Parses terminal output into screen state and exposes operations, semantic events, capture, and paste inspection.

## Package Contracts

- [Terminal core](../../doc/components/terminal/core.md) covers the screen, parser, and paste inspection contracts.

## Interface

`TerminalStreamParser` accepts byte chunks, and `TerminalScreen` exposes the mutable grid and terminal modes. [`TerminalStreamParser`](./src/main/java/cz/auderis/audatty/terminal/core/TerminalStreamParser.java)

## Invariants

The screen bounds scrollback, and the parser discards over-limit string-control payloads. [`TerminalParser`](./src/main/java/cz/auderis/audatty/terminal/core/TerminalParser.java)

## Side Effects

The parser mutates terminal state, emits events, and can deliver protocol replies through the supplied responder. [`TerminalHostResponder`](./src/main/java/cz/auderis/audatty/terminal/core/TerminalHostResponder.java)

## Verification

From the repository root, run `bash ./gradlew :terminal:core:test` or `./gradlew.bat :terminal:core:test` in PowerShell.
