# Session Overview Window

## Overview

This package presents a desktop overview of current sessions for selecting which session to display.

## Interface

- [`SessionOverviewWindow`](../../../../app/src/main/java/cz/auderis/audatty/app/gui/presentation/SessionOverviewWindow.java) takes a supplier of `Entry` values and an activation callback.
- [`PresentationWindow`](../../../../app/src/main/java/cz/auderis/audatty/app/gui/presentation/PresentationWindow.java) mirrors the active terminal with presentation appearance and input indicators.
- `SessionOverviewWindow.setPlacement` and `placement` restore and capture the window placement.

## Invariants

- `SessionOverviewWindow` preserves the current selection by session ID across list refreshes when the session remains present.
- The overview hides after selection only when its activation callback reports success.

## Side Effects

- `SessionOverviewWindow.open` shows the overview and starts periodic in-memory updates.
- The selection action invokes the supplied activation callback with the selected session ID.

## Verification

From the repository root, run `bash ./gradlew :app:test` on Linux or `./gradlew.bat :app:test` on Windows.
