# File Inventory

## Overview

This package reads file-backed SSH inventory profiles and maintains a cache for browsing when the source is unavailable.

## Interface

- [`FileInventoryReader.read`](../../../settings/src/main/java/cz/auderis/audatty/settings/inventory/FileInventoryReader.java) turns one UTF-8 inventory document into a [`FileInventorySnapshot`](../../../settings/src/main/java/cz/auderis/audatty/settings/inventory/FileInventorySnapshot.java) of immutable [`FileInventoryProfile`](../../../settings/src/main/java/cz/auderis/audatty/settings/inventory/FileInventoryProfile.java) rows.
- [`FileInventoryCache.load`](../../../settings/src/main/java/cz/auderis/audatty/settings/inventory/FileInventoryCache.java) retrieves a snapshot for a matching source declaration, and [`FileInventoryCache.save`](../../../settings/src/main/java/cz/auderis/audatty/settings/inventory/FileInventoryCache.java) stores a snapshot for later browsing.
- [`FileInventoryException`](../../../settings/src/main/java/cz/auderis/audatty/settings/inventory/FileInventoryException.java) identifies failures with predefined reasons and a row number when applicable.
- [`SavedProfileExport.of`](../../../settings/src/main/java/cz/auderis/audatty/settings/inventory/SavedProfileExport.java) copies the ID, name, host, port, optional account and environment mark of selected saved profiles, and never their authentication, key paths or commands.
- [`FileInventoryWriter.write`](../../../settings/src/main/java/cz/auderis/audatty/settings/inventory/FileInventoryWriter.java) writes such an export within the reader's limits, and leaves an existing destination unchanged when it refuses or fails.

## Invariants

- [`FileInventoryReader.read`](../../../settings/src/main/java/cz/auderis/audatty/settings/inventory/FileInventoryReader.java) requires schema version 1, limits the source to 4 MiB and 10,000 profiles, and rejects unknown fields and duplicate profile IDs.
- [`FileInventorySnapshot`](../../../settings/src/main/java/cz/auderis/audatty/settings/inventory/FileInventorySnapshot.java) owns the shared 10,000-profile limit, which the reader checks before decoding rows.
- [`FileInventoryReader.readMetadata`](../../../settings/src/main/java/cz/auderis/audatty/settings/inventory/FileInventoryReader.java) marks invalid values for known facets separately from valid facet values.
- [`FileInventoryCache.cacheKey`](../../../settings/src/main/java/cz/auderis/audatty/settings/inventory/FileInventoryCache.java) binds each cache entry to its source ID and location.

## Side Effects

- [`FileInventoryReader.readBytes`](../../../settings/src/main/java/cz/auderis/audatty/settings/inventory/FileInventoryReader.java) reads regular files without following a symbolic link at the supplied file path.
- [`FileInventoryCache.write`](../../../settings/src/main/java/cz/auderis/audatty/settings/inventory/FileInventoryCache.java) stages a bounded cache file and atomically publishes it in the cache directory.

## Verification

From the repository root, run `bash ./gradlew :settings:test` on Linux or macOS, or `./gradlew.bat :settings:test` on Windows.
