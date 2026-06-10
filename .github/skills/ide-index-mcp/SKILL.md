---
name: ide-index-mcp
description: >
  Use when available JetBrains IDE Index MCP tools help with semantic code navigation,
  symbol lookup, hierarchy/call analysis, diagnostics, or safe IDE refactoring.
  Prefer shell tools for exact text search, docs, manifests, Git state, and simple reads.
---

# IDE Index MCP

Use IDE/index tools for semantic code questions when callable in this session.
Use the currently exposed tool schemas; callable names vary by session.

## Use For

- Classes, symbols, definitions, references.
- Type/call hierarchy, implementations, super methods.
- IDE diagnostics.
- IDE-backed rename, move, safe delete, or reformat when that tool is available.

## Do Not Use For

- Literal or regex search in docs, manifests, logs, generated output.
- Reading a known project file.
- Git status, diffs, history, or exact CLI workflows.
- Broad repo inventory where `rg --files` is enough.

## Workflow

1. Use relative project paths unless a tool requires `project_path`.
2. Use narrow scopes when supported.
3. If results look stale after external edits, sync when available or fall back to shell inspection.
4. If a documented tool name is not callable, use the closest exposed schema instead of retrying stale names.

## Reference

Use `references/tools-reference.md` only when routing or fallback choice is unclear.
