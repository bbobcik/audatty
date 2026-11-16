# MCP server module

## Overview

Runs the settings-driven local MCP HTTP listener, authorizes requests, and dispatches registered contributions.

## Package Contracts

- [MCP server](../../doc/components/mcp/server.md) covers request handling, authority checks, and runtime lifecycle.

## Interface

`McpServerModule` binds the runtime, protocol, registry, and access-control services. [`McpServerModule`](./src/main/java/cz/auderis/audatty/mcp/server/McpServerModule.java)

## Invariants

Request intake is bounded, and tools without the read-only hint require current authenticated control. [`ContributionMcpMethodRegistry`](./src/main/java/cz/auderis/audatty/mcp/server/ContributionMcpMethodRegistry.java)

## Side Effects

The runtime opens and stops the listener and executors, and resets request authority on startup and shutdown. [`DefaultMcpRuntime`](./src/main/java/cz/auderis/audatty/mcp/server/DefaultMcpRuntime.java)

## Verification

From the repository root, run `bash ./gradlew :mcp:server:test` or `./gradlew.bat :mcp:server:test` in PowerShell.
