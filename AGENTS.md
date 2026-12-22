# Coding Agent Contract

Audatty is a Java 25 Swing SSH terminal client with custom terminal core, Apache MINA SSHD integration, local settings, and bounded MCP control.
This is the canonical repo guidance; other agent files should point here.

## Boundaries

- Before architecture, security, persistence, MCP, terminal protocol, SSH, or GUI-composition changes, search ADR filenames/headings and read only directly relevant ADRs from `doc/adr/`.
- Keep `terminal:core` free of Swing, SSH, MCP, settings, and platform runtime details.
- Keep `terminal:swing` free of SSH transport details.
- Keep `ssh` free of Swing rendering, app menus, and MCP protocol handlers.
- Keep `mcp:*` free of Swing widgets, SSH client objects, and mutable terminal internals.
- Route MCP through app facades that enforce authorization, redaction, audit, policy, and control grants.
- Never bypass host-key verification, authentication policy, paste inspection, sensitive-input handling, or MCP gates.
- Never store passwords, passphrases, private key contents, tokens, raw terminal transcripts, or raw probe output in settings or logs.

## User-facing diagnostics

- Apply this standard to every workflow and interface, including dialogs, background tasks, startup, CLI, and MCP.
- Record significant failures, degraded behavior, and decisions in the appropriate application or audit log with the operation and a searchable reason.
- Show what failed and what the user can do next when the condition is recoverable.
- Use the same safe reason and recovery text in the user-facing diagnostic and the log.
- Use typed, allowlisted diagnostics for remote or sensitive paths and keep credentials, raw output, and arbitrary exception payloads out of logs.
- Verify both the user-facing path and the relevant log sink when changing failure handling.

## Modules

- `app`: Swing entry point, Guice assembly, UI, preferences, session orchestration, app MCP facades, diagnostics.
- `terminal:core`: terminal parser/model/screen/scrollback/paste inspection/semantic state.
- `terminal:swing`: Swing terminal painting, input, mouse/key handling, presentation mirror.
- `terminal:sim`: developer-only simulator and capture tooling.
- `ssh`: SSH lifecycle, auth, host-key policy, shell sessions, SFTP, forwarding, no-PTY probes.
- `settings`: JSON settings, configuration tree, OpenSSH source, local store.
- `mcp:api`, `mcp:processor`, `mcp:server`: MCP contracts, generated contributions, protocol, authorization, registry.
- `support:test-utils`: cross-module deterministic test helpers.

## Agent Workflow

- Run `audenv context --project .` once at task start before local development commands; refresh it after tool, shell, or environment failures.
- Use `audenv path` for path conversion; do not hand-convert Windows, Git Bash, WSL, file URI, or POSIX paths.
- Use `audenv recommend --list-tasks` when task support is uncertain; supported AudEnv task ids include `build`, `test`, `lint`, search, and GitHub workflows.
- Run `audenv recommend <task> --project .` before supported build, test, lint, search, or GitHub workflows.
- Before tests, run `audenv recommend test --project .` and prefer `project-compact:` when listed, otherwise use `project:`.
- Apply the test selection and desktop limits below to recommended commands, including tasks that run tests indirectly.
- Use `.github/skills` only when the task matches the trigger; load reference files only for the needed pattern.
- Prefer high-value MCP tools for Java semantic navigation, references, hierarchy, diagnostics, and safe IDE refactors when available.
- Use shell tools directly for file reads, exact text search, docs, manifests, logs, Git state, and broad file inventory.
- Keep local paths, shell quirks, tool locations, caches, and adapters in AudEnv project overlay data, not tracked guidance.
- Prefer `rg` for literal text, regex, file inventory, and non-semantic inspection unless AudEnv recommends a better current tool.

## Tests And Dependencies

- Select focused tests based on the affected code and its callers, using blast-radius analysis such as Ripwire when AudEnv verifies it for the current runtime and project.
- Run the full suite only when the change surface or an explicit acceptance gate requires it.
- Run GUI tests headlessly or on an isolated display where they cannot open windows, steal focus, or send mouse or keyboard input on the user's desktop.
- If a GUI check requires the user's desktop, collect the necessary focused checks in at most one interactive run per work package.
- Count that desktop run across all agents, retries, and resumed sessions, including runs that fail partway through.
- Use JUnit Jupiter and AssertJ.
- Default to `@ParameterizedTest` unless the behavior has exactly one meaningful case.
- Put behavior variables in parameters; keep the test body case-independent.
- Keep tests deterministic; avoid ambient time, randomness, locale, timezone, filesystem, and network unless explicitly tested.
- Put cross-module reusable test support in `support:test-utils`.
- Prefer Lombok where it removes routine boilerplate cleanly.
- Declare dependency versions and bundles in `gradle/libs.versions.toml`; prefer `libs.bundles.*` in module builds.

## Docs, Style, Git

- Keep code-complementing docs synced with implementation changes.
- Update `doc/configuration/options.md` with configuration option changes.
- Update the affected help topic in `app/src/main/help` in the same commit as a change in user-visible behavior.
- Markdown docs should use one sentence per line.
- Prefer Java text blocks for multi-line literals; add IntelliJ language-injection comments where useful.
- Commit one logical change at a time with the current ticket prefix, e.g. `ATY-8 Fix ...`.
