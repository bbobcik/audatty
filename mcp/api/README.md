# MCP API module

## Overview

Defines MCP endpoint contributions, descriptors, application-facing contracts, and request authority.

## Package Contracts

- [MCP API](../../doc/components/mcp/api.md) covers endpoint descriptors, contribution contracts, and request context.

## Interface

`McpEndpointContribution` provides descriptors and dispatch hooks, while `McpRuntime` and `McpProtocolService` expose lifecycle and protocol contracts. [`McpEndpointContribution`](./src/main/java/cz/auderis/audatty/mcp/api/McpEndpointContribution.java)

## Invariants

Resource DTOs must be redacted for their URI, and request control requires current authenticated authority. [`McpRequestContext`](./src/main/java/cz/auderis/audatty/mcp/api/McpRequestContext.java)

## Side Effects

`McpRequestContext.call` binds the request identity in a scoped value for the supplied operation. [`McpRequestContext`](./src/main/java/cz/auderis/audatty/mcp/api/McpRequestContext.java)

## Verification

From the repository root, run `bash ./gradlew :mcp:api:test` or `./gradlew.bat :mcp:api:test` in PowerShell.
