# Diagnostic Views

## Overview

This package presents buffered application diagnostics and live SSH communication to the desktop operator.

## Interface

- [`LiveCommunicationDialog`](../../../../app/src/main/java/cz/auderis/audatty/app/gui/diagnostics/LiveCommunicationDialog.java) reads from a session capture buffer and supports pausing the live view, resuming, and clearing the displayed view.
- [`DiagnosticsDialog`](../../../../app/src/main/java/cz/auderis/audatty/app/gui/diagnostics/DiagnosticsDialog.java) shows filtered application log records using Corusco-generated table and action bindings.

## Invariants

- `LiveCommunicationDialog` bounds bytes rendered per update and the total character count of its Swing document.
- Its scroll handling pauses automatic following when the user moves away from the tail.

## Side Effects

- The dialog registers a capture listener while shown and removes the listener when hidden or closed.
- `resumeLive` returns the reading position to the end of the view.

## Verification

From the repository root, run `bash ./gradlew :app:test` on Linux or `./gradlew.bat :app:test` on Windows.
