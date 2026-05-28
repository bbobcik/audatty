# Audatty

Audatty is a Java 25 desktop SSH terminal client with a Swing user interface. The project is currently in Phase 0, which establishes the Gradle multi-module foundation, placeholder application window, dependency conventions, logging, and initial tests.

The first implementation target is a secure, maintainable single-window SSH terminal client. Later phases will add profiles, multi-session workflows, richer terminal fidelity, file transfer, port forwarding, and TMUX-aware capabilities.

The Phase 0 application shell is intentionally minimal. SSH sessions, terminal emulation, settings persistence, and profiles are planned for later phases.

## Project Layout

- `app` - Swing entry point, main window bootstrap, Guice assembly.
- `terminal:core` - protocol-independent terminal model placeholders.
- `terminal:swing` - Swing terminal component placeholders.
- `ssh` - Apache MINA SSHD integration scaffolding.
- `settings` - JSON settings model and mapper scaffolding.
- `support:test-utils` - shared deterministic test helpers.

Architectural decisions are recorded under `doc/adr/`.
