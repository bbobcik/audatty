# MCP API

## Overview

This package defines the value objects and service contracts shared by MCP endpoint implementations, the annotation processor, and the server.

## Interface

- Implement [`McpEndpointContribution`](../../../mcp/api/src/main/java/cz/auderis/audatty/mcp/api/McpEndpointContribution.java#L10) to describe and dispatch a set of resources and tools, and use [`McpMethodRegistry`](../../../mcp/api/src/main/java/cz/auderis/audatty/mcp/api/McpMethodRegistry.java#L10) to list and invoke them.
- Describe endpoints with [`@McpResource`](../../../mcp/api/src/main/java/cz/auderis/audatty/mcp/api/McpResource.java#L16), [`@McpTool`](../../../mcp/api/src/main/java/cz/auderis/audatty/mcp/api/McpTool.java#L17), and [`@McpArgument`](../../../mcp/api/src/main/java/cz/auderis/audatty/mcp/api/McpArgument.java#L13).
- Use [`McpRuntime`](../../../mcp/api/src/main/java/cz/auderis/audatty/mcp/api/McpRuntime.java#L7) for server lifecycle, [`McpProtocolService`](../../../mcp/api/src/main/java/cz/auderis/audatty/mcp/api/McpProtocolService.java#L9) for message handling, and [`McpAccessControl`](../../../mcp/api/src/main/java/cz/auderis/audatty/mcp/api/McpAccessControl.java#L6) to reset request authority.
- Host-facing interfaces supply application status, active sessions, saved connection profiles, and capability coverage through [`McpApplicationStatusSource`](../../../mcp/api/src/main/java/cz/auderis/audatty/mcp/api/McpApplicationStatusSource.java#L7), [`McpActiveSessionSource`](../../../mcp/api/src/main/java/cz/auderis/audatty/mcp/api/McpActiveSessionSource.java#L9), [`McpConnectionProfileSource`](../../../mcp/api/src/main/java/cz/auderis/audatty/mcp/api/McpConnectionProfileSource.java#L9), and [`McpCapabilityCoverageSource`](../../../mcp/api/src/main/java/cz/auderis/audatty/mcp/api/McpCapabilityCoverageSource.java#L9).

## Invariants

- Resource return values must already be redacted for their URI, as documented by [`McpResource`](../../../mcp/api/src/main/java/cz/auderis/audatty/mcp/api/McpResource.java#L8).
- Tool behavioral hints must match the operation's read, mutation, and remote effects, as documented by [`McpTool`](../../../mcp/api/src/main/java/cz/auderis/audatty/mcp/api/McpTool.java#L8).
- [`McpRequestContext.permitsControl`](../../../mcp/api/src/main/java/cz/auderis/audatty/mcp/api/McpRequestContext.java#L27) requires a bound identity whose authority is both authenticated and current according to [`McpClientIdentity.allowsControl`](../../../mcp/api/src/main/java/cz/auderis/audatty/mcp/api/McpClientIdentity.java#L20).
- [`McpRequestContext.permitsRead`](../../../mcp/api/src/main/java/cz/auderis/audatty/mcp/api/McpRequestContext.java#L23) permits unbound internal reads and requires current authority when an identity is bound.

## Side Effects

- [`McpRequestContext.call`](../../../mcp/api/src/main/java/cz/auderis/audatty/mcp/api/McpRequestContext.java#L11) binds request authority for the dynamic extent of the supplied operation.
- The caller owns and clears the array passed to [`McpRuntime.startWithToken`](../../../mcp/api/src/main/java/cz/auderis/audatty/mcp/api/McpRuntime.java#L10) after the call returns.

## Verification

From the repository root, run `bash ./gradlew :mcp:api:test` or `./gradlew.bat :mcp:api:test` in PowerShell.
