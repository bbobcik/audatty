# Terminal paste inspection

## Overview

This package supplies local inspection before a paste is evaluated by UI or application policy.

## Interface

- Implement [`TerminalPasteInspector`](../../../terminal/core/src/main/java/cz/auderis/audatty/terminal/core/paste/TerminalPasteInspector.java#L11) to return structured [`PasteInspectionFinding`](../../../terminal/core/src/main/java/cz/auderis/audatty/terminal/core/paste/PasteInspectionFinding.java#L11) values and suggested actions without presenting a dialog.
- [`GenericTerminalPasteInspector.inspect`](../../../terminal/core/src/main/java/cz/auderis/audatty/terminal/core/paste/GenericTerminalPasteInspector.java#L38) detects line breaks, trailing line breaks, non-printing controls, and bidirectional text controls.
- [`TerminalPasteInspectorRegistry.select`](../../../terminal/core/src/main/java/cz/auderis/audatty/terminal/core/paste/TerminalPasteInspectorRegistry.java#L41) resolves the configured inspector ID or selects the first available inspector.
- [`ReviewedPaste`](../../../terminal/swing/src/main/java/cz/auderis/audatty/terminal/swing/ReviewedPaste.java) coordinates policy, editable review, selected transformations, reinspection, and sanitized activity before calling the panel's guarded composer.
- [`TerminalPanel.emitPasteText`](../../../terminal/swing/src/main/java/cz/auderis/audatty/terminal/swing/TerminalPanel.java) retains target and caller authorization checks and passes the final reviewed text to the caller's text policy.

## Invariants

- [`PasteInspectionRange`](../../../terminal/core/src/main/java/cz/auderis/audatty/terminal/core/paste/PasteInspectionRange.java#L7) uses a non-negative inclusive start and an exclusive end at or after the start.
- [`GenericTerminalPasteInspector.inspect`](../../../terminal/core/src/main/java/cz/auderis/audatty/terminal/core/paste/GenericTerminalPasteInspector.java#L38) returns no findings for null or empty input.
- The [`TerminalPasteInspectorRegistry`](../../../terminal/core/src/main/java/cz/auderis/audatty/terminal/core/paste/TerminalPasteInspectorRegistry.java#L16) copies a supplied list and installs the generic inspector when the list is absent or empty.
- [`PasteInspectionResult`](../../../terminal/core/src/main/java/cz/auderis/audatty/terminal/core/paste/PasteInspectionResult.java#L9) exposes an immutable findings list.
- Reviewed text is reinspected before dispatch, and the target is checked again immediately before writing.
- Bracketed paste encloses the reviewed text and an explicitly requested Enter follows the closing marker.
- Command Editor submission remains a separate explicit input path.

## Side Effects

- When findings exist, [`GenericTerminalPasteInspector.inspect`](../../../terminal/core/src/main/java/cz/auderis/audatty/terminal/core/paste/GenericTerminalPasteInspector.java#L67) logs character and finding counts without including paste text.
- Paste activity records decisions, counts, and finding codes without raw text.

## Verification

From the repository root, run `./gradlew.bat :terminal:swing:test --tests '*TerminalPanelTest' --tests '*TerminalInputEncoderTest'` and `./gradlew.bat :app:test --tests '*TerminalSessionCoordinatorTest' --tests '*AppMcpTerminalControlTest'` in PowerShell.
