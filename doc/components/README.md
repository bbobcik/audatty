# Component Contracts

This index links to the package interfaces, invariants, and side effects for AudaTTY's production modules.

Run `./gradlew :support:test-utils:architectureTest` to check the declared project dependencies and compiled main classes against [ADR 0028](../adr/0028-gradle-boundaries-and-internal-dependency-refactoring.md).
The Windows build and Linux SSH integration jobs in the acceptance workflow also run this check.
For example, an `implementation` dependency from `:app` to `:support:test-utils` reports the consumer, dependency, scope, and `project allowlist` rule.

- [Desktop application](./app/README.md)
- [Bundled server snippets](./app/server-snippets.md)
- [Settings and inventory](./settings/README.md)
- [SSH transport, host keys, and probes](./ssh/README.md)
- Terminal [core](./terminal/core.md), [Swing component](./terminal/swing.md), and [simulator](./terminal/simulator.md)
- MCP [API](./mcp/api.md), [annotation processor](./mcp/processor.md), and [server](./mcp/server.md)
