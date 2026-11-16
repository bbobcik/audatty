# Connection Tree Models

## Overview

This package models the connection manager tree and translates Swing selections into application-facing events.

## Interface

- [`ConnectionManagerModel`](../../../../app/src/main/java/cz/auderis/audatty/app/gui/connection/ConnectionManagerModel.java) exposes the tree, selection, and expansion restoration.
- [`ConnectionNodeKey`](../../../../app/src/main/java/cz/auderis/audatty/app/gui/connection/ConnectionNodeKey.java) parses and serializes typed node identities.
- [`ConnectionTreeActions.install`](../../../../app/src/main/java/cz/auderis/audatty/app/gui/connection/ConnectionTreeActions.java) installs activation and context menu handlers.

## Invariants

- `ConnectionManagerModel.expandedKeys` excludes runtime-only nodes when collecting persistable expansion keys.
- `ConnectionNodeKey` rejects a missing ID for node kinds that require one.

## Side Effects

- `ConnectionManagerModel.publishSelection` notifies [`ConnectionManagerListener`](../../../../app/src/main/java/cz/auderis/audatty/app/gui/connection/ConnectionManagerListener.java) callbacks.
- The restore methods update the Swing tree's selection and expansion state.

## Verification

From the repository root, run `bash ./gradlew :app:test` on Linux or `./gradlew.bat :app:test` on Windows.
