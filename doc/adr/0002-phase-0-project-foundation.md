# ADR 0002: Phase 0 Project Foundation

## Status

Approved

## Date

2026-05-28

## Context

ADR 0001 defines the overall Audatty development plan. Phase 0 establishes the repository foundation that all later
implementation phases will build on.

Several decisions are already settled:

- The application targets Java 25.
- The desktop UI will use Swing.
- SSH support will use Apache MINA SSHD.
- The build will use Gradle.
- Gradle build scripts will use the Groovy DSL.
- The Gradle wrapper will be pinned to the latest stable Gradle version available during implementation, because older
  Gradle versions may not support Java 25 reliably.
- The repository will start as a multi-module project.
- The initial project will stay on the classpath and will not introduce Java Platform Module System descriptors.
- The terminal UI will be a custom Swing component.
- Application settings and future profiles will use JSON.
- JSON handling will use Jackson.
- Dependency injection will use Guice.
- Lombok is allowed and preferred where it reduces boilerplate.
- Custom annotation processing is allowed when warranted.
- Logging will use Logback.
- FlatLaf will be used from the start for Swing look and feel.
- MigLayout will be available for Swing layout work where it improves clarity over standard layout managers.
- Tests should use JUnit Jupiter and AssertJ, with parameterized tests preferred where useful.
- Runtime diagnostics should include Java Flight Recorder events or metrics where appropriate.
- Each project phase must have at least one ADR.
- Stabilized decisions relevant to coding agents must be recorded.
- Repository-local instructions under `.github/skills` must be observed by coding agents.

ADR 0001 assigns the incubating MCP capability to Phase 3. Phase 0 should leave room for later annotation processing or
module extraction that may support MCP work, but it will not implement MCP behavior.

## Decision

Phase 0 will create a minimal but real Java 25 Gradle multi-module application skeleton. It will be capable of building,
running tests, and launching a placeholder Swing window. It will also establish documentation, testing, logging,
dependency, and agent-instruction conventions before feature implementation begins.

Phase 0 is not expected to implement SSH sessions, terminal emulation, profiles, or persistence behavior beyond any
minimal scaffolding needed to validate the project structure.

## Target Module Layout

The initial module layout should separate architectural concerns without over-partitioning the repository.

Planned modules:

- `:app`
    - Swing application entry point.
    - Main frame bootstrap.
    - Top-level Guice injector setup.
    - Runtime assembly of other modules.

- `:terminal:core`
    - Terminal model, cells, buffer concepts, parser state, and protocol-independent terminal behavior.
    - No Swing dependency.
    - No SSH dependency.

- `:terminal:swing`
    - Custom Swing terminal component.
    - Rendering, input mapping, selection, clipboard integration, and resize observation.
    - Depends on `:terminal:core`.

- `:ssh`
    - Apache MINA SSHD integration.
    - SSH client lifecycle abstractions.
    - Authentication and host-key policy scaffolding.
    - No Swing dependency.

- `:settings`
    - JSON configuration model and persistence abstractions.
    - Initially minimal, with profile storage reserved for later phases.

- `:support:test-utils`
    - Shared deterministic test helpers and reusable test utilities.
    - Available to modules that need cross-module test support.

Potential later modules:

- `:annotations`
    - Shared annotations, if annotation processing becomes useful.

- `:annotation-processors`
    - Custom annotation processors, if warranted by later MCP or configuration work.

- `:mcp`
    - Specialized MCP server capability planned for Phase 3.
    - Not implemented during Phase 0.

## Build Foundation

Phase 0 should create:

- `settings.gradle`.
- Root `build.gradle`.
- Gradle wrapper.
- Version catalog under `gradle/libs.versions.toml`.
- Java 25 toolchain configuration.
- Classpath-based Gradle library configuration without JPMS descriptors.
- Multi-module project declarations.
- Common Java compiler options.
- JUnit Platform test configuration.
- Lombok wiring for production and test sources where needed.
- Logback dependency placement.
- Guice dependency placement.
- Apache MINA SSHD dependency placement.
- Jackson dependency placement.
- FlatLaf dependency placement.
- MigLayout dependency placement.
- `java-test-fixtures` configuration where shared test fixtures are needed.

Dependency coordinates and versions should be selected during implementation using current stable releases. The chosen
versions should be recorded in the version catalog, not repeated directly in module build scripts.

## Application Bootstrap

Phase 0 should implement only a minimal application shell:

- A main class in `:app`.
- Swing startup on the Event Dispatch Thread.
- A main window with application title.
- A placeholder central component that can later be replaced by the terminal view.
- Clean shutdown behavior when the window closes.
- FlatLaf look and feel initialization.
- Basic Guice module wiring.
- Basic Logback configuration.
- A smoke test or launch-adjacent test where practical.

The placeholder UI should not imply final product design. Its purpose is to verify that packaging, dependency injection,
logging, and Swing startup are wired correctly.

## Documentation Foundation

Phase 0 should create or update:

- `README.md` with a short project description and basic build/test/run commands.
- `doc/adr/` with ADR 0001 and this ADR.
- `AGENTS.md` with coding-agent guidance.
- `.gitignore` including Gradle outputs, IDE files where appropriate, and `.machine_env/`.
- Optional `doc/dev/` notes if implementation reveals setup details that should be versioned.

Coding-agent guidance should state:

- Read ADRs before making architectural changes.
- Observe `.github/skills`.
- Use the repository-local testing conventions.
- Do not bypass host-key verification in SSH-related work.
- Keep terminal core logic separated from Swing and SSH.
- Keep machine-local environment notes under `.machine_env/` and out of version control.

## Machine-Local Environment Discovery

The repository includes `.github/skills/discover-dev-env`. During Phase 0 implementation, the active development
environment should be recorded under `.machine_env/` using that skill.

Minimum expected files:

- `.machine_env/INDEX.md`.
- `.machine_env/shells/windows-powershell.md`, if PowerShell remains the active shell.
- `.machine_env/repo-workflows.md`.
- `.machine_env/quirks.md`.

These files are machine-local and must not be committed.

## Testing Foundation

Phase 0 should establish the default testing style:

- JUnit Jupiter for unit tests.
- AssertJ for assertions.
- Parameterized tests for scenario tables where they improve clarity.
- Deterministic tests without ambient time, randomness, locale, timezone, filesystem, or network dependence unless
  explicitly required.
- Shared reusable utilities in `:support:test-utils` when useful across modules.
- Module-local reusable fixtures in `src/testFixtures/java` when useful inside or near one module.

Initial tests should verify:

- The basic application bootstrap objects can be constructed without starting real SSH sessions.
- Guice module wiring succeeds for the Phase 0 graph.
- Terminal core placeholder types, if introduced, have at least one behavior-level test.
- Jackson mapper configuration, if introduced, can serialize and deserialize a minimal settings object.

## Logging and Diagnostics Foundation

Phase 0 should configure:

- SLF4J API usage by application code.
- Logback as the runtime backend.
- A simple default console logging configuration.
- Logging package names aligned with the final Java package structure.

Java Flight Recorder support should not be overbuilt in Phase 0. The goal is to document the convention and leave the
codebase ready for later diagnostics work. Custom Java Flight Recorder events will begin in a later phase, not in Phase
0.

## Package and Naming Conventions

Phase 0 will use these naming conventions:

- Root project name: `audatty`.
- Application display name: `Audatty`.
- Java base package: `cz.auderis.audatty`.
- Gradle modules use lowercase names with colon-separated hierarchy.
- Tests use the same Java package as the production type they cover.

## Action Plan

**Completed.** Commit `041682e` delivered the Gradle and Java foundation, initial modules, Swing bootstrap, dependency wiring, tests, and documentation.

Phase 0 implementation should proceed in this order:

1. Create or verify `.gitignore`, including `.machine_env/`.
2. Bootstrap Gradle wrapper and Groovy DSL root build files.
3. Add `gradle/libs.versions.toml`.
4. Declare the initial modules.
5. Configure Java 25 toolchain and common test settings.
6. Add dependencies through the version catalog.
7. Create minimal source trees for each initial module.
8. Implement `:app` Swing bootstrap.
9. Initialize FlatLaf in the application startup path.
10. Add basic Guice wiring.
11. Add Logback configuration.
12. Add minimal tests for wiring and any introduced models.
13. Add `AGENTS.md`.
14. Add README build/test/run instructions.
15. Record machine-local command findings under `.machine_env/`.
16. Run the full build and tests.
17. Update this ADR or add a follow-up ADR if implementation reveals a design decision that should be stabilized.

## Exit Criteria

Phase 0 is complete when:

- The project builds from a clean checkout.
- Tests run through Gradle.
- The application launches a placeholder Swing window.
- The repository has a clear multi-module structure.
- Dependencies are centrally declared through the version catalog.
- Logging is wired through SLF4J and Logback.
- Guice can construct the initial application graph.
- FlatLaf is initialized for the placeholder application window.
- README instructions are sufficient for a developer to build, test, and run the application.
- Coding-agent conventions are recorded.
- Machine-local environment notes are created but ignored by version control.
- Phase 1 can begin without restructuring the repository.

## Consequences

Starting with a multi-module build introduces slightly more setup cost in Phase 0, but it protects important boundaries
early: terminal core logic, Swing rendering, SSH transport, settings, and shared test utilities can evolve
independently.

The custom terminal component decision makes terminal behavior an Audatty-owned responsibility. Phase 0 therefore avoids
pretending that a placeholder UI is terminal functionality; real terminal modeling and rendering will be handled
deliberately in later phase plans.

The testing and agent-instruction conventions are part of the foundation, not cleanup. Recording them early reduces
ambiguity for subsequent coding-agent invocations and keeps later implementation aligned with the project decisions.
