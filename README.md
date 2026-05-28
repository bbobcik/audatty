# Audatty

Audatty is a Java 25 desktop SSH terminal client with a Swing user interface. The project currently contains the Phase 2 single-window client: a custom terminal model/parser/renderer, a developer terminal simulation tool, Apache MINA SSHD shell-session wiring, Audatty-managed host-key storage, menu and shortcut actions, reconnect support for non-secret authentication parameters, terminal preferences, safer paste behavior, and structured connection diagnostics.

The first implementation target is a secure, maintainable single-window SSH terminal client. Later phases will add profiles, multi-session workflows, richer terminal fidelity, file transfer, port forwarding, and TMUX-aware capabilities.

The Phase 2 client remains intentionally single-session. It is suitable for repeated single-window SSH terminal use, but richer terminal fidelity, profiles, tabs, file transfer, port forwarding, and packaging remain later-phase work.

## Current Phase 2 Behavior

- Connect and disconnect from the Connection menu.
- Reconnect is available after a successful public-key connection; password reconnect is disabled because Audatty does not retain passwords.
- Terminal preferences include font family, font size, light/dark theme, cursor style, scrollback size, and paste policy.
- Multiline paste can be confirmed, rejected, or sent immediately according to preferences.
- Bracketed paste is honored when the remote application enables it.
- The status bar reports connection state, main or alternate screen, and whether special keys are sent to the server or controlled by the application.
- `Terminal > Send Special Keys To Server` toggles cursor, navigation, and function key routing. The shortcut is `Ctrl+Shift+K`.
- Common connection failures are mapped to user-facing diagnostics.

## Build And Run

- Build and test: `.\gradlew.bat build`
- Run SSH container integration tests: `.\gradlew.bat :ssh:integrationTest` (requires Docker)
- Run the application: `.\gradlew.bat :app:run`
- Run the terminal simulator: `.\gradlew.bat :terminal:sim:run`

## MCP Endpoint

Audatty includes an optional local MCP endpoint for read-only integration.
It is disabled by default.
Enable it in Application Preferences, then restart the application.

The default streamable HTTP endpoint is `http://127.0.0.1:37701/mcp`.

The initial MCP surface exposes application status, MCP-enabled saved-server summaries, and active-session summaries.
Saved servers are hidden from MCP unless their Saved server / Main configuration has MCP access enabled.
Credentials, private key paths, terminal input, terminal contents, and scrollback are not exposed.

## Project Layout

- `app` - Swing entry point, main window bootstrap, Guice assembly, menus/actions, preferences UI, connect UI, and session orchestration.
- `terminal:core` - protocol-independent terminal model, parser, screen state, and scrollback.
- `terminal:swing` - Swing terminal component and input mapping.
- `terminal:sim` - developer-only terminal simulation and capture application; not part of Audatty runtime packaging.
- `ssh` - Apache MINA SSHD integration, shell lifecycle, authentication model, and host-key policy.
- `settings` - JSON settings model, mapper, and local settings store.
- `mcp:api` - MCP annotations, DTOs, runtime contracts, and generated-contribution contracts.
- `mcp:processor` - compile-time annotation processor that generates MCP endpoint contributions.
- `mcp:server` - local MCP HTTP endpoint, authorization checks, protocol handling, and endpoint registry.
- `support:test-utils` - shared deterministic test helpers.

Architectural decisions are recorded under `doc/adr/`.
