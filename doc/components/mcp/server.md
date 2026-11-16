# MCP server

## Overview

This package wires local HTTP intake, request authorization, protocol dispatch, and registered contributions.

## Interface

- Install [`McpServerModule`](../../../mcp/server/src/main/java/cz/auderis/audatty/mcp/server/McpServerModule.java#L20) to wire the runtime, protocol service, method registry, authorization, and approval handler through Guice.
- Use [`DefaultMcpRuntime.startWithToken`](../../../mcp/server/src/main/java/cz/auderis/audatty/mcp/server/DefaultMcpRuntime.java#L70), [`DefaultMcpRuntime.stop`](../../../mcp/server/src/main/java/cz/auderis/audatty/mcp/server/DefaultMcpRuntime.java#L204), and [`DefaultMcpRuntime.status`](../../../mcp/server/src/main/java/cz/auderis/audatty/mcp/server/DefaultMcpRuntime.java#L236) to manage the settings-driven HTTP listener.
- [`DefaultMcpProtocolService.handle`](../../../mcp/server/src/main/java/cz/auderis/audatty/mcp/server/DefaultMcpProtocolService.java#L63) dispatches initialization, ping, resource listing and reads, and tool listing and calls.
- [`ContributionMcpMethodRegistry`](../../../mcp/server/src/main/java/cz/auderis/audatty/mcp/server/ContributionMcpMethodRegistry.java#L31) indexes contributions by resource URI and tool name and dispatches to their owners.

## Invariants

- HTTP intake bounds request size, concurrency, and response time through [`McpHttpRequestPolicy`](../../../mcp/server/src/main/java/cz/auderis/audatty/mcp/server/McpHttpRequestPolicy.java#L6), [`McpHttpIntake`](../../../mcp/server/src/main/java/cz/auderis/audatty/mcp/server/McpHttpIntake.java#L8), and [`DefaultMcpRuntime.handle`](../../../mcp/server/src/main/java/cz/auderis/audatty/mcp/server/DefaultMcpRuntime.java#L129).
- [`McpHttpRequestPolicy.accepts`](../../../mcp/server/src/main/java/cz/auderis/audatty/mcp/server/McpHttpRequestPolicy.java#L11) requires the exact local endpoint path and a recognized local host header and rejects requests that carry an Origin header.
- A resource read or tool call requires current read authority, and a tool whose read-only hint is false also requires current authenticated control, as enforced by [`ContributionMcpMethodRegistry.readResource`](../../../mcp/server/src/main/java/cz/auderis/audatty/mcp/server/ContributionMcpMethodRegistry.java#L101) and [`ContributionMcpMethodRegistry.callTool`](../../../mcp/server/src/main/java/cz/auderis/audatty/mcp/server/ContributionMcpMethodRegistry.java#L131).
- Contribution registration rejects duplicate resource URIs or tool names and contradictory read-only and destructive hints in [`ContributionMcpMethodRegistry.register`](../../../mcp/server/src/main/java/cz/auderis/audatty/mcp/server/ContributionMcpMethodRegistry.java#L43).

## Side Effects

- [`DefaultMcpRuntime.startWithToken`](../../../mcp/server/src/main/java/cz/auderis/audatty/mcp/server/DefaultMcpRuntime.java#L70) reads application settings and may open the HTTP listener and start request executors.
- [`DefaultMcpRuntime.stop`](../../../mcp/server/src/main/java/cz/auderis/audatty/mcp/server/DefaultMcpRuntime.java#L204) revokes active request authority, closes the token verifier, and shuts down the listener and executors.
- [`DefaultMcpHttpAuthorizationService.approvedIdentity`](../../../mcp/server/src/main/java/cz/auderis/audatty/mcp/server/DefaultMcpHttpAuthorizationService.java#L81) can ask for user approval during initialization and issue an expiring session credential.

## Verification

From the repository root, run `bash ./gradlew :mcp:server:test` or `./gradlew.bat :mcp:server:test` in PowerShell.
