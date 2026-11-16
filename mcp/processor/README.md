# MCP annotation processor module

## Overview

Generates MCP descriptors and typed contribution adapters at Java compile time.

## Package Contracts

- [MCP annotation processor](../../doc/components/mcp/processor.md) covers annotation validation and contribution generation.

## Interface

`McpAnnotationProcessor` processes `@McpResource` and `@McpTool` methods. [`McpAnnotationProcessor`](./src/main/java/cz/auderis/audatty/mcp/processor/McpAnnotationProcessor.java)

## Invariants

An endpoint accepts at most one annotated record DTO and cannot declare both endpoint annotations. [`McpAnnotationProcessor`](./src/main/java/cz/auderis/audatty/mcp/processor/McpAnnotationProcessor.java)

## Side Effects

The processor writes contribution Java sources and reports validation failures through the compiler. [`McpAnnotationProcessor`](./src/main/java/cz/auderis/audatty/mcp/processor/McpAnnotationProcessor.java)

## Verification

From the repository root, run `bash ./gradlew :mcp:processor:test` or `./gradlew.bat :mcp:processor:test` in PowerShell.
