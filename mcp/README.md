# MCP

## Overview

The MCP modules define endpoint contracts, generate typed contribution adapters during compilation, and serve registered contributions over local HTTP.

## Subdirectories & Boundaries

- [API](./api/README.md) defines the annotations, endpoint contracts, descriptors, and request authority model.
- [Annotation processor](./processor/README.md) generates the Java adapters that publish descriptors and dispatch into endpoint owners.
- [Server](./server/README.md) wires the HTTP listener, authorization, protocol handling, and contribution registry.

## Interface

Endpoint owners expose methods through the [contribution contract](./api/src/main/java/cz/auderis/audatty/mcp/api/McpEndpointContribution.java#L10).

## Invariants

The server dispatches resource reads and tool calls through the registry's [request authority checks](./server/src/main/java/cz/auderis/audatty/mcp/server/ContributionMcpMethodRegistry.java#L101).

## Side Effects

The [annotation processor](./processor/src/main/java/cz/auderis/audatty/mcp/processor/McpAnnotationProcessor.java#L97) generates sources during compilation, and the [runtime](./server/src/main/java/cz/auderis/audatty/mcp/server/DefaultMcpRuntime.java#L70) can open the local MCP listener.

## Verification

From the repository root, run `bash ./gradlew :mcp:api:test :mcp:processor:test :mcp:server:test` or `./gradlew.bat :mcp:api:test :mcp:processor:test :mcp:server:test` in PowerShell.
