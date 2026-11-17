# Terminal Feature Policy

## Overview

This package translates terminal observations and paste findings into application policy decisions.

## Interface

- [`TerminalFeaturePolicyService`](../../../app/src/main/java/cz/auderis/audatty/app/policy/TerminalFeaturePolicyService.java) evaluates paste, clipboard, and hyperlink events.
- [`DefaultTerminalFeaturePolicyService`](../../../app/src/main/java/cz/auderis/audatty/app/policy/DefaultTerminalFeaturePolicyService.java) implements the default decisions.
- [`SessionPolicyContext`](../../../app/src/main/java/cz/auderis/audatty/app/policy/SessionPolicyContext.java) supplies session metadata and recent activity, and [`TerminalFeaturePolicyDecision`](../../../app/src/main/java/cz/auderis/audatty/app/policy/TerminalFeaturePolicyDecision.java) carries the outcome and reason.
- `SessionPolicyContext.from` projects a single semantic snapshot into redacted policy metadata.

## Invariants

- `DefaultTerminalFeaturePolicyService.decidePaste` denies multiline paste under the rejection preference and requests review for findings under the confirmation preference.
- `decideClipboardRequest` emits a decision whose reason identifies the need for review, and `decideHyperlink` defers activation.
- `SessionPolicyContext` copies its observation lists.
- The projection retains distinct activity types and heuristic kinds in encounter order.

## Side Effects

- `DefaultTerminalFeaturePolicyService` logs the decision, safe event attributes, and counts or finding codes where applicable.

## Verification

From the repository root, run `bash ./gradlew :app:test` on Linux or `./gradlew.bat :app:test` on Windows.
