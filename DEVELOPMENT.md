# Developing Audatty

## System Overview

Audatty is a Java 25 desktop SSH terminal client with a Swing user interface.
It contains a custom terminal model/parser/renderer, Apache MINA SSHD shell-session wiring, Audatty-managed host-key
storage, and a left-docked tree connection manager for saved servers and active sessions.

The current implementation target is a secure, maintainable multi-session SSH terminal client with bounded automation
support.
TMUX-aware capabilities remain deliberately deferred until after stabilization, packaging, and operational maturity
work.

See the [user guides](doc/guide/README.md) for everyday tasks and [help sources](app/src/main/help/en) for the in-app manual.

## Build And Run

Use JDK 25 and the Gradle wrapper in the repository root.
The examples below use Windows PowerShell.
On Linux, replace `.\gradlew.bat` with `bash ./gradlew`.

- Build and test: `.\gradlew.bat build --quiet --stacktrace`
- Run SSH container integration tests: `.\gradlew.bat :ssh:integrationTest --quiet --stacktrace` (requires Docker)
- Run real TUI acceptance: `.\gradlew.bat :ssh:tuiAcceptanceTest --quiet --stacktrace` (requires Docker)
- Run the Find dialog acceptance on a desktop: `.\gradlew.bat :app:swingAcceptanceTest --quiet --stacktrace`
- On a bare X display, such as Xvfb in a Linux container, tests that need a window manager are skipped with that reason.
- Measure sustained synthetic terminal output on a visible desktop without a network session: `.\gradlew.bat :app:swingAcceptanceTest --tests '*SustainedOutputAcceptanceTest'`.
  The test records delivery duration, a 10 ms EDT heartbeat sample count and p50/p95, and inbound, capture, and rendered high-water marks in the Gradle test report.
  Timing is informational by default; add `'-Paudatty.sustained.strict=true'` in PowerShell to enforce the local p95 target of 100 ms.
- Run the application: `.\gradlew.bat :app:run --quiet --stacktrace`
- Each `:app:run` launch uses a private runtime copy so rebuilding cannot invalidate loaded classes.
- Restart that instance to pick up a new build.
- Run the terminal simulator: `.\gradlew.bat :terminal:sim:run --quiet --stacktrace`

The SSH gates require Docker and fail if the four Bash/Zsh authentication cases or the four Vim/less/htop/tmux cases do not execute.
They use a disposable local SSH server and synthetic data.
On Linux invoke the wrapper with `bash ./gradlew :ssh:integrationTest :ssh:tuiAcceptanceTest`.
The Swing acceptance task needs a display and exercises the production Find dialog.
The ordinary Swing tests cover synthetic keyboard events, selection, clipboard routing, alternate screens, and live-tail behavior.
Synthetic AltGr events do not establish native Czech keyboard-layout behavior.

The GitHub Actions workflow runs the JDK 25 Windows build, desktop Find acceptance, distribution install and launcher smoke test with a fresh profile, plus the two Docker gates on Linux.
On Windows, run `.\gradlew.bat :app:windowsAppImage` to build `app/build/windows-app-image/Audatty/Audatty.exe` and its bundled Java runtime.
Run `.\gradlew.bat :app:windowsAppImageSmoke` to verify the packaged launcher with a fresh profile and without `JAVA_HOME`.
Help topics live in `app/src/main/help`, and the build bakes them into HTML and bitmaps with `:app:bakeHelp` as described in [ADR 0030](doc/adr/0030-baked-help-content.md).
Add built-in media to `app/src/main/resources/cz/auderis/audatty/app/media/` so the application JAR carries it into both distributions.
Keep the credits in `AboutPanel` aligned with runtime dependencies when updating libraries.
Desktop windows select an icon for their display scale.
The Windows app image embeds the icon in `Audatty.exe`.
For shortcuts to the portable scripts, use the ICO or ICNS file in the distribution's `icons` directory.
The build verifies dependency checksums in `gradle/verification-metadata.xml`; verify new checksums against the configured repository before committing a dependency update.
To check a Corusco release candidate before publication, supply `-PcandidateCoruscoVersion=VERSION -PcandidateCoruscoRepository=URI` to `build :app:swingAcceptanceTest` on a test desktop.
Record the candidate artifact checksums in the test checkout's verification metadata before running the consumer check.
For a local Windows launcher smoke test, set `JAVA_OPTS` to `-Duser.home=<fresh-directory>` and run `app\build\install\app\bin\app.bat --smoke-test` after `:app:installDist`.
Audatty permits one desktop or smoke-test instance per profile directory (`~/.audatty`); another instance reports that the profile is already in use.
The profile lock is released when the application finishes closing.

## MCP Endpoint

Audatty includes an optional local MCP endpoint for read and bounded control integration.
It is disabled by default, and its default streamable HTTP address is `http://127.0.0.1:37701/mcp`.
The help topics [What an AI client can see and do](./app/src/main/help/en/ai.overview.md) and [Turn on AI access and authorize a client](./app/src/main/help/en/ai.enable.md) describe the access levels, the setup and the approvals.

The MCP surface exposes application status, MCP capability coverage, MCP-enabled saved-server summaries, active-session summaries, semantic snapshots, diagnostics, terminal-health summaries, presentation status, structured diagnostics logs, terminal control grants, terminal input tools, session lifecycle tools, and read-only no-PTY probe tools.
Credentials, private key paths, raw terminal contents, raw probe output, and scrollback are not exposed.
See [the MCP server guide](doc/components/mcp/server.md) for profile and tool behavior.

## Subdirectories & System Boundaries

- [`app`](./app/README.md) provides the Swing entry point, main window bootstrap, Guice assembly, menus and actions, preferences UI, connect UI, and session orchestration.
- [`terminal`](./terminal/README.md) groups the terminal model, Swing component, and developer simulator.
  - [`terminal:core`](./terminal/core/README.md) implements the protocol-independent terminal model, parser, screen state, and scrollback.
  - [`terminal:swing`](./terminal/swing/README.md) supplies the Swing terminal component and input mapping.
  - [`terminal:sim`](./terminal/sim/README.md) provides developer-only terminal simulation and capture as a standalone application.
- [`ssh`](./ssh/README.md) owns Apache MINA SSHD integration, shell lifecycle, authentication, and host-key policy.
- [`settings`](./settings/README.md) owns the JSON settings model, mapper, and local settings store.
- [`mcp`](./mcp/README.md) groups the MCP interfaces, code generation, and local server.
  - [`mcp:api`](./mcp/api/README.md) defines annotations, DTOs, runtime contracts, and generated-contribution contracts.
  - [`mcp:processor`](./mcp/processor/README.md) generates MCP endpoint contributions at compile time.
  - [`mcp:server`](./mcp/server/README.md) provides the local MCP HTTP endpoint, authorization checks, protocol handling, and endpoint registry.
- `support:test-utils` supplies shared deterministic test helpers.

Architectural decisions are recorded under `doc/adr/`.
Package interfaces and invariants are indexed under [Component Contracts](./doc/components/README.md).

## Global Invariants

- `terminal:core` owns parser and screen state independently of Swing and SSH transport. [Module build](./terminal/core/build.gradle)
- The SSH transport constructs a connection binding only for an accepted host key. [`SshConnectionBinding`](./ssh/src/main/java/cz/auderis/audatty/ssh/SshConnectionBinding.java)
- MCP operations reach the desktop through application-owned sources and contributions, with control grants checked by the session registry. [Application package contract](./doc/components/app/README.md)

## Global Side Effects

- The desktop locks the profile while running and the settings store and host-key store persist local profile data. [Application module](./app/README.md) [Settings module](./settings/README.md) [SSH module](./ssh/README.md)
- The SSH module opens authenticated connections for shell, forwarding, SFTP, and probe operations. [SSH module](./ssh/README.md)
- Desktop startup configures the application diagnostic sinks and can start the local MCP HTTP endpoint when it is enabled. [Application module](./app/README.md) [MCP server](./mcp/server/README.md)

## System Verification

From the repository root, run `bash ./gradlew test` on Linux or `./gradlew.bat test` on Windows.
See [Build And Run](#build-and-run) for the separate desktop and SSH acceptance targets.

For agent runs on machines configured with AudEnv, check `audenv recommend build --project .` or `audenv recommend test --project .` first.
Prefer `project-compact:` when listed to keep full logs locally.
