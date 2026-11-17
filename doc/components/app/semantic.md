# Session Semantics

## Overview

This package maintains advisory session observations for diagnostics and policy decisions.

## Interface

- [`SessionSemanticEventSink.acceptTerminalEvent`](../../../app/src/main/java/cz/auderis/audatty/app/semantic/SessionSemanticEventSink.java) accepts parser observations.
- [`DefaultSessionSemanticModel`](../../../app/src/main/java/cz/auderis/audatty/app/semantic/DefaultSessionSemanticModel.java) records terminal observations, connection state, and local activity.
- [`SessionSemanticStateSource.snapshot`](../../../app/src/main/java/cz/auderis/audatty/app/semantic/SessionSemanticStateSource.java) returns a [`SessionSemanticSnapshot`](../../../app/src/main/java/cz/auderis/audatty/app/semantic/SessionSemanticSnapshot.java).
- [`SessionSemanticHeuristicRegistry.observe`](../../../app/src/main/java/cz/auderis/audatty/app/semantic/SessionSemanticHeuristicRegistry.java) collects observations from registered heuristics.

## Invariants

- [`SessionSemanticProvenance`](../../../app/src/main/java/cz/auderis/audatty/app/semantic/SessionSemanticProvenance.java) requires a source, confidence, and observation time.
- [`SessionCommandTranscriptEntry`](../../../app/src/main/java/cz/auderis/audatty/app/semantic/SessionCommandTranscriptEntry.java) requires a positive sequence and a finish time at or after the start when a finish is known.
- `DefaultSessionSemanticModel` synchronizes access and enforces the recent-event limit.
- [`ShellSemanticObservations`](../../../app/src/main/java/cz/auderis/audatty/app/semantic/ShellSemanticObservations.java) maintains shell transitions and command history, and [`SessionHyperlinkObservations`](../../../app/src/main/java/cz/auderis/audatty/app/semantic/SessionHyperlinkObservations.java) pairs hyperlink markers under the same model lock.
- Policy consumers derive their context from a single snapshot without introducing a policy dependency into this package.

## Side Effects

- `DefaultSessionSemanticModel` updates in-memory session state and retains a bounded recent observation history as events arrive.

## Verification

From the repository root, run `bash ./gradlew :app:test` on Linux or `./gradlew.bat :app:test` on Windows.
