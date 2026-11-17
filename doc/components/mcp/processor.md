# MCP annotation processor

## Overview

The processor converts annotated Java endpoint methods into runtime contributions during compilation.

## Interface

- [`McpAnnotationProcessor.process`](../../../mcp/processor/src/main/java/cz/auderis/audatty/mcp/processor/McpAnnotationProcessor.java#L45) groups methods annotated with `@McpResource` or `@McpTool` by their enclosing type.
- [`McpContributionSource`](../../../mcp/processor/src/main/java/cz/auderis/audatty/mcp/processor/McpContributionSource.java) renders resource and tool descriptors and invocation code for typed-record arguments.
- [`McpToolInputSchema`](../../../mcp/processor/src/main/java/cz/auderis/audatty/mcp/processor/McpToolInputSchema.java) renders the schema expressions from the declared argument metadata.

## Invariants

- Each annotated method must be non-private, declare at most one parameter, and carry only one endpoint annotation, as enforced by [`McpAnnotationProcessor.collect`](../../../mcp/processor/src/main/java/cz/auderis/audatty/mcp/processor/McpAnnotationProcessor.java#L53).
- A declared parameter must be a record whose components carry `@McpArgument` metadata with unique argument names, as enforced by [`McpAnnotationProcessor.validateArgumentDto`](../../../mcp/processor/src/main/java/cz/auderis/audatty/mcp/processor/McpAnnotationProcessor.java#L138).
- A tool cannot be both read-only and destructive, as enforced by [`McpAnnotationProcessor.collect`](../../../mcp/processor/src/main/java/cz/auderis/audatty/mcp/processor/McpAnnotationProcessor.java#L83).

## Side Effects

- [`McpAnnotationProcessor.generateContribution`](../../../mcp/processor/src/main/java/cz/auderis/audatty/mcp/processor/McpAnnotationProcessor.java#L97) writes one `<Owner>_McpContribution` Java source file in the owner's package through the compiler's `Filer`.
- [`McpAnnotationProcessor.error`](../../../mcp/processor/src/main/java/cz/auderis/audatty/mcp/processor/McpAnnotationProcessor.java#L117) emits compiler errors for unsupported declarations or failed generation.

## Verification

From the repository root, run `bash ./gradlew :mcp:processor:test` or `./gradlew.bat :mcp:processor:test` in PowerShell.
