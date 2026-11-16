# Settings Module

## Overview

This module provides persistent application preferences, saved connection configuration, and read-only external inventory sources.

## Package Contracts

- [Settings and inventory](../doc/components/settings/README.md) covers the settings package and its inventory readers.

## Interface

- [`ApplicationSettings`](./src/main/java/cz/auderis/audatty/settings/ApplicationSettings.java) and [`ApplicationSettingsStore`](./src/main/java/cz/auderis/audatty/settings/ApplicationSettingsStore.java) define and persist application preferences.
- [`ConfigurationTree`](./src/main/java/cz/auderis/audatty/settings/ConfigurationTree.java) holds local and virtual source declarations, overlays, and organization settings.
- [`SshConfigVirtualSource`](./src/main/java/cz/auderis/audatty/settings/SshConfigVirtualSource.java) and [`FileInventoryReader`](./src/main/java/cz/auderis/audatty/settings/inventory/FileInventoryReader.java) read external connection definitions.

## Invariants

- [`GroupEdits`](./src/main/java/cz/auderis/audatty/settings/GroupEdits.java) restricts structural edits to enabled local sources.
- [`ScopedInputSequences.Entry`](./src/main/java/cz/auderis/audatty/settings/ScopedInputSequences.java) represents sensitive sequences with vault references.
- [`ApplicationSettingsStore.save`](./src/main/java/cz/auderis/audatty/settings/ApplicationSettingsStore.java) refuses to write while legacy credentials remain.

## Side Effects

- [`ApplicationSettingsStore`](./src/main/java/cz/auderis/audatty/settings/ApplicationSettingsStore.java) reads and atomically replaces the profile settings file.
- [`SshConfigVirtualSource.inspect`](./src/main/java/cz/auderis/audatty/settings/SshConfigVirtualSource.java) reads OpenSSH configuration and applicable includes.
- [`FileInventoryCache`](./src/main/java/cz/auderis/audatty/settings/inventory/FileInventoryCache.java) reads and writes local inventory snapshots.

## Verification

From the repository root, run `bash ./gradlew :settings:test` on Linux or macOS, or `./gradlew.bat :settings:test` on Windows.
