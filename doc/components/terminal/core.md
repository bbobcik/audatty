# Terminal core

## Overview

This package provides the transport-independent terminal model, streaming parser, and operation and semantic event contracts.

## Interface

- Feed backend output incrementally through [`TerminalStreamParser.accept`](../../../terminal/core/src/main/java/cz/auderis/audatty/terminal/core/TerminalStreamParser.java#L11) or construct a parser through [`TerminalParserPlugin`](../../../terminal/core/src/main/java/cz/auderis/audatty/terminal/core/TerminalParserPlugin.java#L9) and [`TerminalParserPluginRegistry`](../../../terminal/core/src/main/java/cz/auderis/audatty/terminal/core/TerminalParserPluginRegistry.java#L14).
- Use [`TerminalScreen`](../../../terminal/core/src/main/java/cz/auderis/audatty/terminal/core/TerminalScreen.java#L31) for cell, cursor, mode, scrollback, and resize state, and [`TerminalCapture.sample`](../../../terminal/core/src/main/java/cz/auderis/audatty/terminal/core/TerminalCapture.java#L23) for bounded cell snapshots.
- Observe protocol operations and higher-level facts through [`TerminalOperationListener`](../../../terminal/core/src/main/java/cz/auderis/audatty/terminal/core/TerminalOperationListener.java#L7) and [`TerminalSemanticEventListener`](../../../terminal/core/src/main/java/cz/auderis/audatty/terminal/core/TerminalSemanticEventListener.java#L8), and replay supported operations through [`TerminalOperationApplier`](../../../terminal/core/src/main/java/cz/auderis/audatty/terminal/core/TerminalOperationApplier.java#L13).
- [Paste inspection](./paste.md) provides local findings and suggested actions for consumers that make paste policy decisions.
- The incremental parser dispatches completed OSC controls to [`TerminalOscHandler`](../../../terminal/core/src/main/java/cz/auderis/audatty/terminal/core/TerminalOscHandler.java) and derives SGR style changes through [`TerminalSgr`](../../../terminal/core/src/main/java/cz/auderis/audatty/terminal/core/TerminalSgr.java).
- [`TerminalCsiHandler`](../../../terminal/core/src/main/java/cz/auderis/audatty/terminal/core/TerminalCsiHandler.java) applies completed CSI controls and emits ordered replies and semantic events through the parser's callbacks.
- [`TerminalTabStops`](../../../terminal/core/src/main/java/cz/auderis/audatty/terminal/core/TerminalTabStops.java) owns default and custom stops across screen resizes.

## Invariants

- [`TerminalScreen`](../../../terminal/core/src/main/java/cz/auderis/audatty/terminal/core/TerminalScreen.java#L78) bounds retained scrollback by the configured non-negative line limit, with zero disabling retention in [`TerminalScrollback.add`](../../../terminal/core/src/main/java/cz/auderis/audatty/terminal/core/TerminalScrollback.java#L35).
- [`TerminalScreen.setAlternateScreen`](../../../terminal/core/src/main/java/cz/auderis/audatty/terminal/core/TerminalScreen.java) preserves the main buffer, cursor, style, and pending wrap on entry and restores them on exit.
- [`TerminalParser`](../../../terminal/core/src/main/java/cz/auderis/audatty/terminal/core/TerminalParser.java) discards an over-limit string-control payload and stays in string-control parsing until termination or cancellation.
- [`TerminalCapture.sample`](../../../terminal/core/src/main/java/cz/auderis/audatty/terminal/core/TerminalCapture.java#L23) returns an empty result for unavailable endpoints or an over-budget selection and omits wide-cell continuation cells from the captured rows.

## Side Effects

- `TerminalParser.accept` consumes output bytes and mutates the attached screen as it dispatches protocol data.
- The parser notifies registered operation and semantic event listeners and sends query replies through [`TerminalHostResponder.reply`](../../../terminal/core/src/main/java/cz/auderis/audatty/terminal/core/TerminalHostResponder.java#L27).
- [`TerminalOperationApplier.onTerminalOperation`](../../../terminal/core/src/main/java/cz/auderis/audatty/terminal/core/TerminalOperationApplier.java#L32) mutates its target screen when replaying operations.

## Verification

From the repository root, run `bash ./gradlew :terminal:core:test` or `./gradlew.bat :terminal:core:test` in PowerShell.
