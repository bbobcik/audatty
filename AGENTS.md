# Coding Agent Guidance

- Read `doc/adr/` before making architectural changes.
- Observe repository-local instructions under `.github/skills`.
- Keep terminal core logic independent from Swing and SSH concerns.
- Keep SSH transport independent from Swing rendering.
- Do not bypass host-key verification in SSH-related work.
- Use JUnit Jupiter and AssertJ for tests. Default to `@ParameterizedTest` unless the tested behavior has exactly one
  meaningful case; design tests by identifying the movable parts, making them parameters, and keeping the test body
  case-independent.
- Keep tests deterministic; avoid ambient time, randomness, locale, timezone, filesystem, and network dependence unless
  a test explicitly covers one of those concerns.
- Put cross-module reusable test support in `support/test-utils`.
- Declare dependency versions and coherent dependency bundles in `gradle/libs.versions.toml`, not directly in module
  build scripts.
- Prefer `libs.bundles.*` in module build scripts when a module needs a coherent dependency group.
- Prefer Lombok for routine boilerplate where it improves clarity, including `@Slf4j` for loggers and
  `@RequiredArgsConstructor` for straightforward injected constructors.
- Prefer Java text blocks for multi-line string literals and generated code fragments.
  Add IntelliJ language-injection comments such as `/* language=java */` or `/* language=text */` before embedded
  fragments where useful.
- Keep code-complementing documentation in sync with implementation changes. In particular, when adding, removing,
  renaming, or changing configuration options, update `doc/configuration/options.md` in the same change.
- For Markdown documentation, prefer one sentence per line for easier review and editing.
  Break a sentence across multiple lines only when a line would become too long, for example over
  roughly 120 characters.
- Keep machine-local notes under `.machine_env/`; this directory is intentionally ignored by version control.
- Follow the existing commit discipline when preparing changes:
  use one logical change per commit, prefix the subject with the current ticket such as `ATY-8`,
  update the ticket number when switching to an unrelated workset instead of reusing a stale `ATY-x` prefix,
  write a concise imperative subject such as `Add`, `Fix`, `Improve`, `Align`, or `Cover`,
  and omit a body unless the change genuinely needs extra context.
- When applicable, prefer using intellij-index MCP tools for code navigation and refactoring.
