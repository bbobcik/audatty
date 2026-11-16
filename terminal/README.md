# Terminal

## Overview

The terminal modules parse backend output, render the resulting state, and encode local input for the surrounding application.

## Subdirectories & Boundaries

- [Core](./core/README.md) owns the terminal model, parser, events, capture, and paste findings.
- [Swing](./swing/README.md) owns presentation, input encoding, selection, mirroring, and the paste policy boundary.
- [Simulator](./sim/README.md) provides an interactive harness, local scenario recording, and a throughput benchmark.

## Interface

The [stream parser](./core/src/main/java/cz/auderis/audatty/terminal/core/TerminalStreamParser.java#L7) accepts bytes, and [Swing's input listener](./swing/src/main/java/cz/auderis/audatty/terminal/swing/TerminalInputListener.java#L8) is the outbound byte boundary.

## Invariants

The [terminal model and parser](./core/src/main/java/cz/auderis/audatty/terminal/core/package-info.java#L1) remain independent of Swing, SSH, persistence, and MCP.

## Side Effects

Parsing updates the terminal model, and the [Swing panel](./swing/src/main/java/cz/auderis/audatty/terminal/swing/TerminalPanel.java#L282) schedules rendering and forwards input to listeners.

## Verification

From the repository root, run `bash ./gradlew :terminal:core:test :terminal:swing:test :terminal:sim:test` or `./gradlew.bat :terminal:core:test :terminal:swing:test :terminal:sim:test` in PowerShell.
