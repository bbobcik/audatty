# IDE Index MCP Tool Reference

Use only when the entrypoint is not enough.
Callable tools vary by session; prefer discovered schemas when they differ.

## Common Rules

- Use currently callable schemas; this reference names common tools but session availability varies.
- Use `project_path` when several projects may be open.
- Project files usually use paths relative to the project root.
- Lines and columns are 1-based.
- Put columns on symbol tokens.
- Use pagination cursors when returned.
- Prefer narrow scopes such as production or test files when supported.

## Routing

- Class lookup: `ide_find_class`, or `search_symbol` when only generic IDE MCP is exposed.
- Symbol lookup: `ide_find_symbol`, or `search_symbol` when only generic IDE MCP is exposed.
- File-name lookup: IDE file search when available; `rg --files` for globs.
- References: `ide_find_references` before rename/delete/contract changes.
- Implementations and hierarchy: `ide_find_implementations`, `ide_type_hierarchy`, `ide_call_hierarchy`, or `ide_find_super_methods`.
- Text search: IDE search for indexed words and IDE masks; `rg` for regex, docs, manifests, logs, generated output.
- Diagnostics: IDE diagnostics for specific files/build/test tabs; Gradle for CLI parity.
- Rename/refactor: `ide_refactor_rename`, `ide_refactor_safe_delete`, `ide_move_file`, `ide_reformat_code`, or `ide_optimize_imports` when available; otherwise inspect usages and edit narrowly.
- Generic `idea_ide_mcp` tools: opportunistic; follow the current callable schema.

## Reference Target Shapes

Position target:

```json
{"file": "app/src/main/java/.../Type.java", "line": 42, "column": 17}
```

Symbol target, when supported:

```json
{"language": "Java", "symbol": "cz.auderis.audatty.app.Type#methodName"}
```

## Fallbacks

- Semantic tool unavailable: use `rg`, Gradle, and targeted file reads.
- Stale IDE result after edits: use `ide_sync_files` when available or use shell inspection.
- Refactor tool unavailable: inspect references first.
