# Application Settings

## Overview

This package models Audatty preferences, saved connections, and configuration sources and provides the JSON store for application settings.

## Interface

- [`ApplicationSettings`](../../../settings/src/main/java/cz/auderis/audatty/settings/ApplicationSettings.java) aggregates application preferences, and [`SettingsModule`](../../../settings/src/main/java/cz/auderis/audatty/settings/SettingsModule.java) binds defaults and the configured JSON mapper.
- [`ApplicationSettingsStore`](../../../settings/src/main/java/cz/auderis/audatty/settings/ApplicationSettingsStore.java) loads and saves the profile settings and provides an explicit legacy-credential review and migration API.
- [`ConfigurationTree`](../../../settings/src/main/java/cz/auderis/audatty/settings/ConfigurationTree.java) holds source declarations and overlays, and [`GroupEdits`](../../../settings/src/main/java/cz/auderis/audatty/settings/GroupEdits.java) returns revised trees for local group and profile edits.
- [`ConnectionGroup`](../../../settings/src/main/java/cz/auderis/audatty/settings/ConnectionGroup.java) and [`SavedServerProfile`](../../../settings/src/main/java/cz/auderis/audatty/settings/SavedServerProfile.java) model the local connection tree.
- [`EffectiveConnectionSettings`](../../../settings/src/main/java/cz/auderis/audatty/settings/EffectiveConnectionSettings.java) resolves application, ancestor, and optional profile settings, including ancestor-only values for editors.
- [`EffectiveConnectionExplainer.explain`](../../../settings/src/main/java/cz/auderis/audatty/settings/EffectiveConnectionExplainer.java) reports effective connection values with their origins.
- [`SshConfigParser`](../../../settings/src/main/java/cz/auderis/audatty/settings/SshConfigParser.java) parses supported OpenSSH configuration text, and [`SshConfigVirtualSource`](../../../settings/src/main/java/cz/auderis/audatty/settings/SshConfigVirtualSource.java) loads and reviews virtual hosts from disk.
- [`OrganizationSettings`](../../../settings/src/main/java/cz/auderis/audatty/settings/OrganizationSettings.java), [`ViewOrganization`](../../../settings/src/main/java/cz/auderis/audatty/settings/ViewOrganization.java), and [`InventoryIndex`](../../../settings/src/main/java/cz/auderis/audatty/settings/InventoryIndex.java) model tag memberships, saved views, favorites, and structured matching.
- [`PlatformCatalog`](../../../settings/src/main/java/cz/auderis/audatty/settings/PlatformCatalog.java) holds the names and paths of the Linux platforms that a tag can state, per release, and [Platform values](./platforms.md) records how they were verified.
- [`ScopedInputSequences`](../../../settings/src/main/java/cz/auderis/audatty/settings/ScopedInputSequences.java) models and resolves the application, group, tag, and connection layers for input sequences.
- [File inventory](./inventory.md) handles externally owned inventory snapshots and their local cache.

## Invariants

- [`ApplicationSettings`](../../../settings/src/main/java/cz/auderis/audatty/settings/ApplicationSettings.java) normalizes missing settings and converts a legacy local root to a configuration tree when necessary.
- [`GroupEdits`](../../../settings/src/main/java/cz/auderis/audatty/settings/GroupEdits.java) restricts structural changes to enabled local sources and rejects missing or ambiguous edit targets.
- Effective values and their origins are selected together, including explicit overrides equal to inherited values and font family overrides that reset the inherited face.
- Effective explanations redact configured private key paths while preserving their source attribution.
- [`InventoryIndex`](../../../settings/src/main/java/cz/auderis/audatty/settings/InventoryIndex.java) rejects cycles in tag hierarchy and named predicate relationships.
- [`ScopedInputSequences.Entry`](../../../settings/src/main/java/cz/auderis/audatty/settings/ScopedInputSequences.java) stores sensitive entries as vault references without sequence text.
- [`ApplicationSettingsStore.save`](../../../settings/src/main/java/cz/auderis/audatty/settings/ApplicationSettingsStore.java) rejects an ordinary save while legacy credentials remain in the document.
- A save also fails when the stored settings cannot be loaded, so that it never replaces settings that the user has not seen.
- `keepStoredSettings` blocks saves until a restart, and the desktop calls it when it continues with default settings after a failed load.
- [`SettingsJsonMapper`](../../../settings/src/main/java/cz/auderis/audatty/settings/SettingsJsonMapper.java) rejects duplicate JSON keys and trailing tokens.

## Side Effects

- [`ApplicationSettingsStore`](../../../settings/src/main/java/cz/auderis/audatty/settings/ApplicationSettingsStore.java) reads local settings and atomically replaces the settings file on successful save or reviewed credential migration.
- [`SshConfigVirtualSource.inspect`](../../../settings/src/main/java/cz/auderis/audatty/settings/SshConfigVirtualSource.java) reads OpenSSH configuration and applicable include files to compute virtual-host reviews.
- [`FileInventoryCache`](../../../settings/src/main/java/cz/auderis/audatty/settings/inventory/FileInventoryCache.java) writes snapshots in the configured local cache directory.

## Verification

From the repository root, run `bash ./gradlew :settings:test` on Linux or macOS, or `./gradlew.bat :settings:test` on Windows.
