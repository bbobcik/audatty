# Desktop Application Module

## Overview

The application module assembles the Swing desktop with local settings, SSH transport, terminal rendering, and MCP integration.

## Package Contracts

- [Desktop application](../doc/components/app/README.md) describes application assembly and session workflows.
- [Bundled server snippets](../doc/components/app/server-snippets.md) describe the packaged shell templates.

## Interface

- [`AudattyApplication.main`](./src/main/java/cz/auderis/audatty/app/AudattyApplication.java#L30) dispatches startup through the desktop command line.
- [`AudattyApplication.createInjector`](./src/main/java/cz/auderis/audatty/app/AudattyApplication.java#L46) constructs the desktop runtime bindings.
- [`MainWindowFactory.create`](./src/main/java/cz/auderis/audatty/app/MainWindowFactory.java#L278) creates the main Swing workspace.

## Invariants

- [`AudattyCommand.call`](./src/main/java/cz/auderis/audatty/app/AudattyCommand.java#L44) holds the profile lock while the launched operation runs.
- [`AppMcpModule.configure`](src/main/java/cz/auderis/audatty/app/mcp/AppMcpModule.java#L23) binds application-owned MCP sources and contributions.

## Side Effects

- [`AudattyLogging.bootstrap`](./src/main/java/cz/auderis/audatty/app/logging/AudattyLogging.java#L38) sets up diagnostic sinks and creates the log directory as needed.
- [`AudattyLauncher.launch`](./src/main/java/cz/auderis/audatty/app/AudattyLauncher.java#L31) opens the desktop and returns a future for the window lifetime.

## Verification

From the repository root, run `bash ./gradlew :app:test` on Linux or `./gradlew.bat :app:test` on Windows.
