# Audatty

Audatty is a Java 25 desktop SSH terminal client with a Swing user interface. The project currently contains the Phase 1 single-session prototype: a custom terminal model/parser/renderer, a developer terminal simulation tool, Apache MINA SSHD shell-session wiring, Audatty-managed host-key storage, and a simple connect/disconnect UI.

The first implementation target is a secure, maintainable single-window SSH terminal client. Later phases will add profiles, multi-session workflows, richer terminal fidelity, file transfer, port forwarding, and TMUX-aware capabilities.

The Phase 1 client is intentionally limited. It is suitable for validating the core architecture and basic SSH terminal behavior, but richer terminal fidelity, profiles, tabs, file transfer, port forwarding, and packaging remain later-phase work.

## Build And Run

- Build and test: `.\gradlew.bat build`
- Run SSH container integration tests: `.\gradlew.bat :ssh:integrationTest` (requires Docker)
- Run the application: `.\gradlew.bat :app:run`
- Run the terminal simulator: `.\gradlew.bat :terminal:sim:run`

## Project Layout

- `app` - Swing entry point, main window bootstrap, Guice assembly, connect UI, and session orchestration.
- `terminal:core` - protocol-independent terminal model, parser, screen state, and scrollback.
- `terminal:swing` - Swing terminal component and input mapping.
- `terminal:sim` - developer-only terminal simulation and capture application; not part of Audatty runtime packaging.
- `ssh` - Apache MINA SSHD integration, shell lifecycle, authentication model, and host-key policy.
- `settings` - JSON settings model, mapper, and local settings store.
- `support:test-utils` - shared deterministic test helpers.

Architectural decisions are recorded under `doc/adr/`.
