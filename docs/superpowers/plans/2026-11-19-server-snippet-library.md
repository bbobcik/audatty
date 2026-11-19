# Local Server Snippet Library Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add a profile-local Bash, Zsh, and fish snippet library with editable built-ins, scoped variables, and attempt-bound review.

**Architecture:** Keep file discovery, metadata, export, `.env` parsing, and expression rendering outside Swing. Resolve scoped values against saved identities and supply the resulting data to the snippet renderer for one captured SSH attempt. Adapt the current picker and Command Editor around that boundary.

**Tech Stack:** Java 25, Swing, Guice, the existing JSON settings store, JUnit Jupiter and AssertJ, local Bash/Zsh/fish runtime fixtures.

**Spec:** [Local server snippet library](../specs/2026-11-19-server-snippet-library-design.md), approved at `ccb8c89`.

## Global Constraints

- Use the current checkout and preserve existing shell changes in its working tree.
- Use `snippets/bash/<id>.sh`, `snippets/zsh/<id>.zsh`, and `snippets/fish/<id>.fish` beneath the injected Audatty profile directory.
- Use the `#~# ` header in the leading preamble, with the optional first-line shebang and ordinary comments retained in the reviewed script.
- Resolve user variables per key in connection, nearest group, ranked tag, nearest `.env`, and global order.
- Check the starting directory and at most five parents for `.env`, capped at the profile root.
- Keep user values out of logs and apply the existing verified-attempt binding and paste inspection through Send.
- Use focused headless tests and an isolated display for Swing checks.

## Review Focus

- A present malformed override blocks only its entry and reports a safe reason with recovery.
- An existing destination or a destination created during export keeps the operator's bytes.
- An empty `.env` shadows farther files, and an invalid first file rejects every assignment in it.
- An explicitly empty higher-priority value masks an inherited nonempty value.
- A reviewed snippet retains its original attempt across selection changes or reconnects, including after the editor opens.

## Task 1 — Catalog and export

**Files:** `app/src/main/java/cz/auderis/audatty/app/snippets/SnippetLibrary.java` and package-local metadata and file-reading classes, `app/src/main/resources/cz/auderis/audatty/app/gui/editor/snippets/`, and `app/src/test/java/cz/auderis/audatty/app/snippets/SnippetLibraryTest.java`.

**Interface:** `SnippetLibrary(Path profileDirectory)`, `List<Entry> list(SnippetShell shell)`, `Template load(Key key)`, `Template loadBuiltIn(Key key)`, `ExportResult export(Key key)`.
`Key` carries the shell and ID, `Entry` carries metadata and source or a diagnostic, and `Template` carries metadata, body, assets, and the optional local source path.
`SnippetShell` declares canonical directory/extension and literal quoting.
`SnippetFailure` carries the safe reason/message and optional source coordinates.

- [x] Test a Windows-line-ended file whose shebang, ordinary comments and later `#~#` text survive, while the metadata disappears from the body.
  `keepsPreambleAndBodyWithCrLf` expects the normalized shebang and exact body lines from a source whose header follows a blank line and ordinary comment.
- [x] Test local precedence and absence fallback per shell, malformed overrides, ID/path validation, and local asset fallback.
  `resolvesLocalVariantsWithoutCrossShellFallback` expects local Bash and built-in Zsh for the same ID, then built-in Bash after removing its local file.
  `reportsInvalidLocalOverride` expects the local entry and a diagnostic for an ID that differs from its filename, with the valid bundled entry available again after removal.
- [x] Test that export retains metadata, preserves existing files, handles a concurrent destination, and publishes the main template after the helper files.
  `exportsTemplateAndHelpersWithoutClobbering` checks the raw header and helper bytes, the existing custom bytes after a second copy, and helper failure before a main file appears.
- [x] Run `:app:test --tests '*.SnippetLibraryTest'` and verify the missing catalog behavior fails.
- [x] Implement a bounded, shallow catalog scan and an index for packaged resources with the six stable IDs and original shell support.
- [x] Place shared builtin helper assets by fixed name and add the fish public-key wrapper template.
- [x] Run `:app:test --tests '*.SnippetLibraryTest'` and verify catalog and export behavior passes.
- [x] Record the catalog as a logical change, preserving unrelated work.

## Task 2 — Template expression and `.env` engine

**Files:** `app/src/main/java/cz/auderis/audatty/app/snippets/SnippetExpressions.java`, `SnippetEnv.java` in the same package, and corresponding tests in `app/src/test/java/cz/auderis/audatty/app/snippets/`.

**Interface:** `SnippetEnv.load(Path profileDirectory, Path source)` returns the selected map or empty.
`SnippetExpressions.render(String source, Path path, SnippetShell shell, Map<String, String> values, Set<String> builtInNames, Map<String, String> privateFields)` expands one source pass and reports `SnippetFailure`.

- [x] Test the initial directory, root and fifth parent, the ignored sixth parent, an empty nearest file, and whole-file rejection with path/line and redacted content.
  `loadsOnlyTheFirstDotenv` expects an empty map when the nearest file contains a comment and its parent defines `LABEL`, and expects a diagnostic at line two for a malformed nearest file with a valid first assignment.
  `boundsSearchByRootAndFiveParents` tests the root file, the fifth-parent file, and an otherwise valid sixth-parent file beyond the limit.
- [x] Test absent, empty and set values under all expressions, `@Q` as quoted text, unescaped nesting errors, escaped transforms and adjacent backslashes, and values containing placeholders.
  `rendersUnsetEmptyAndDefinedValues` exercises `@@{LABEL-default}@@`, `@@{LABEL:-default}@@`, `@@{LABEL?}@@`, and `@@{LABEL:?}@@` with missing, empty, and defined keys.
  `rendersOnePass` covers `\@@{LABEL@U}@@` before a regular reference, `LABEL=@@{OTHER}@@` as data, and Bash, Zsh, and fish quoting of apostrophes and backslashes including `@Q` with `LABEL=two words`.
- [x] Run `:app:test --tests '*.SnippetExpressionsTest' --tests '*.SnippetEnvTest'` and verify the missing types fail.
- [x] Implement bounded UTF-8 `.env` reads with first-file selection and strict key-value parsing.
- [x] Implement the one-pass expression scanner and apply target-shell literal quoting to resulting data operands.
- [x] Run both tests and verify zero failures.
- [x] Record the engine as a logical change.

## Task 3 — Scoped variables and settings editors

**Files:** `settings/src/main/java/cz/auderis/audatty/settings/ScopedSnippetVariables.java`, `ConfigurationTree.java`, `VirtualServerOverlay.java`, relevant `app` settings and tag configuration bindings, and `settings/src/test/java/cz/auderis/audatty/settings/ScopedSnippetVariablesTest.java`.

**Interface:** `ConfigurationTree.snippetVariables()`, `withSnippetVariables(ScopedSnippetVariables)`, and `VirtualServerOverlay.snippetVariables()` store catalog and imported override data.
`ScopedSnippetVariables.resolve(ProfileIdentity, List<GroupIdentity>, OrganizationSettings, Map<String, String> imported, Map<String, String> dotenv)` returns each key, its value and its origin.
Use existing source-qualified keys and tag ranking.

- [x] Test empty legacy defaults, JSON round trips, reserved keys, per-key ranked resolution, explicit empty values, imported overrides, and temporary connections.
  `preservesEmptyOverrideAndLosingKeys` gives the same key global, `.env`, tag, group, and connection values, expects a connection empty string, and expects unrelated keys to retain each available origin.
  `usesOnlyProfileQualifiedAndAuthorizedOverrides` checks two sources with the same node ID, an authorized imported overlay, a temporary connection, and deletion of a tag's variable scope.
- [x] Run `:settings:test --tests '*.ScopedSnippetVariablesTest'` and verify the missing settings behavior fails.
- [x] Implement immutable validated maps and preserve them through tree copies, local overlay updates, and scope deletion.
- [x] Add editing through the existing application, group, connection and tag settings surfaces with effective saved provenance for connections.
- [x] Run focused settings, persistence, and affected configuration tests.
- [x] Record settings and editing as a logical change.

## Task 4 — Desktop review and integration

**Files:** `app/src/main/java/cz/auderis/audatty/app/gui/editor/ServerSnippets.java`, `ServerSnippetDialog.java`, `app/src/main/java/cz/auderis/audatty/app/{AudattyModule,MainWindowFactory,DesktopOperatorTools,DesktopSessionInteraction}.java`, affected `InputTargetControl` code, and `doc/{configuration/options.md,components/app/server-snippets.md}`.

**Interface:** Keep `ServerSnippets.Task` as the compatibility selector for existing menu callers.
Resolve the selected variant through the injected `SnippetLibrary` and use its template type to preserve specialized rendering and public-key selection.
Create the Command Editor only with the captured session and attempt guard, with retargeting disabled for snippet review.

- [x] Characterize all existing builtin renderers across supported shells, including fish's POSIX public-key wrapper and the current Bash hold timestamp.
  Extend `ServerSnippetsTest` so `rendersCopiedFishPublicKey` exercises the fixed helper path and quoting after export, and the Bash timeout assertion covers the `Shell hold started at` format alongside the configured duration.
- [x] Verify review causes zero SSH writes, retains the original target after selection changes, and fails closed on reconnect during rendering or after the editor opens.
  Extend `SessionWorkspaceToolsAcceptanceTest` with `localServerSnippetReviewKeepsItsOriginalAttempt`, using only the existing test transport and the profile-scoped library in its fixture.
- [x] Provide shell filtering, source label, read-only description, Refresh, and Copy Built-in to Local, and keep file operations off the EDT.
- [x] Capture the saved settings and verified SSH binding at Review, supply the eight built-in names, merge with `.env` at its assigned precedence, and handle failures through the existing diagnostics workflow.
- [x] Update user and component documentation with the file layout, exact header syntax, precedence, grammar, and recovery.
- [x] Run `:app:test --tests '*.ServerSnippetsTest' --tests '*.Snippet*Test' --tests '*.ShellTimeoutTest'`, local three-shell and Bash/tmux checks as affected, and the focused isolated Swing acceptance checks.
- [x] Review the final diff and report actual verification and log paths.
- [x] Record the integration as a logical change.

## Execution evidence

- Implemented in the current Windows checkout with native JDK 25.
- The catalog, expansion, and scope tests initially failed compilation against absent implementations.
- The final targeted run passed 209 tests across app, settings, and terminal Swing.
- Five private Windows desktop checks covered built-in review, local snippet review across reconnect, paste inspection, invalid `.env` reporting, and connection variable editing.
- Native JAR probes loaded all 14 shipped variants and rejected snippet and dotenv links that left their roots.
- Local Bash, Zsh, and fish ran rendered expressions and interactive prompt presets.
- Local Bash PTY and tmux fixtures verified hold timestamps.
- A terminal sizing test failed once in a broader batch and passed in the targeted rerun.
- Final review led to completed-file publication with a no-replace hard link, paste inspection before snippet Send, and recovery of variable drafts after save failure.
- Logs are under the private log directory with the `server-snippets-` prefix.
