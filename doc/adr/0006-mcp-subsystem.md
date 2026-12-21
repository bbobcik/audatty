# ADR 0006: MCP Subsystem

## Status

Draft for review.

## Date

2026-05-28

## Context

ADR 0005 included MCP in the broader Phase 3 plan.
That made sense for initial planning, but MCP has enough security, lifecycle, protocol, and
product-surface decisions to deserve its own ADR before implementation.

The MCP subsystem is intended to expose a local integration surface for Audatty.
It must not weaken SSH security, terminal privacy, saved-server secret handling, or application stability.
The initial implementation should be conservative and explicitly disabled unless the user enables it.

MCP access is controlled at two levels.
The application-level MCP setting controls whether the local MCP endpoint exists.
Each saved connection profile will also have an MCP access toggle.
MCP resources and tools may expose only profiles and sessions whose saved profile allows MCP access.

This document is intentionally editable.
Markdown documentation should keep one sentence per line where practical.
Long sentences may be wrapped when needed for readable line length.

## Decision Summary

- Add an optional local MCP subsystem using streaming HTTP.
- Keep MCP disabled by default.
- Host the MCP endpoint inside the desktop application process.
- Bind only to a local interface by default.
- Add profile-level MCP access control for saved connection profiles.
- Expose only low-risk read-only data in the first implementation.
- Do not expose credentials, private key file contents, passwords, passphrases, or SSH host-key bypasses.
- Require explicit local authorization before accepting requests.
- Use an annotation-discovered resource/tool registry adapted to Guice.
- Add the MCP configuration UI before or together with endpoint implementation.

## Primary User Story

The primary user story is AI-assisted DevOps operation through Audatty.
As an AI-agent user, I want the agent to connect to predefined servers and perform ad hoc operational work.
Predefined servers are saved profiles that can use password-less private-key authentication.
Future MCP control capabilities should allow the agent to operate approved sessions by sending terminal input and
reading terminal responses.
This is intended to supplement rigid automation such as Ansible.
The main target use case is flexible ad hoc work, such as incident investigation.

## Goals

- Provide a local MCP endpoint for Audatty status, connection metadata, and active-session metadata.
- Keep the subsystem opt-in and visibly configurable.
- Gate profile and session exposure by a saved-profile MCP access toggle.
- Preserve separation between MCP transport, application state, SSH transport, terminal core, and Swing rendering.
- Make data exposure easy to audit and test.
- Keep the first implementation small enough to validate before adding control-plane capabilities.

## Non-Goals

- No remote network access by default.
- No saved password or passphrase storage.
- No private key file content access.
- No host-key verification bypass or SSH policy override.
- No saved-server mutation in the initial surface.
- No file transfer, port forwarding, or SFTP surface.

These non-goals describe the initial MCP subsystem.
Later MCP control-plane work must be covered by a separate accepted decision before it can expose terminal input,
terminal screen state, terminal scrollback, or session control operations.

## User-Facing Configuration

The MCP subsystem has a dedicated application-level configuration section.

Application-level options:

- `enabled`
    - Type: boolean.
    - Default: `false`.
    - Scope: Application only.
    - Meaning: Starts the local MCP endpoint when Audatty starts.
    - Applies: Requires application restart.

- `bindAddress`
    - Type: string or enum.
    - Default: `127.0.0.1`.
    - Scope: Application only.
    - Allowed value: local loopback only.
    - Custom bind addresses are deferred.

- `port`
    - Type: integer.
    - Scope: Application only.
    - Assignment: fixed configured port.
    - Default: `37701`.
    - Validation: TCP port range.

- `authorizationMode`
    - Type: enum.
    - Values: `NONE`, `TOKEN`, `APPROVAL_DIALOG`.
    - Default: `APPROVAL_DIALOG`.
    - Scope: Application only.
    - Meaning: Selects how local MCP clients are authorized.
    - `NONE` is available in production builds.

- Permanent token
    - Scope: Application profile.
    - Audatty shows the generated secret once.
    - A private profile file stores only the salted verifier.
    - See ADR 0024 for credential migration and lifecycle.

- `accessTokenHttpHeader`
    - Type: string.
    - Scope: Application only.
    - Default: `X-Audatty-MCP-Token`.
    - Meaning: HTTP header that carries the access token when token authorization is used.

Profile-level option:

- `mcpAccessEnabled`
    - Type: boolean.
    - Default: `false`.
    - Scope: Saved server.
    - Meaning: Allows MCP resources and tools to expose this saved server and its active sessions.

Documentation requirement:

- Any new settings added here must also be documented in `doc/configuration/options.md`.

## Trust Boundary

The initial MCP server is a local integration endpoint.
It should treat every request as untrusted until it passes the configured authorization check.

Localhost is not sufficient by itself if other local processes can connect.
Access tokens or equivalent local secrets must not be logged.
MCP requests must not receive credentials or sensitive local file contents.
Data returned by MCP must be constructed through dedicated DTOs.
Internal domain objects must not be serialized directly.

## Authorization

`APPROVAL_DIALOG` is the default authorization mode.
In this mode, a new local MCP client must initialize to obtain a short-lived continuation.
The listener negotiates the 2025-06-18 and 2025-11-25 handshake revisions.
For a well-formed continuation that has expired or been revoked, return HTTP 404 before dispatch so the client can initialize again.
Keep HTTP 403 for denied approval, missing or malformed credentials and withheld responses after dispatch.
An unsupported GET stream or client DELETE receives HTTP 405 with POST in the Allow header.
Neither request changes approval state.
The approval dialog asks the user to allow the request and offers optional automatic approval for the current listener run.
The prompt is modal across Audatty's windows.
When Audatty is in the background, a desktop alert stays visible until the approval dialog is activated or closed.
On Windows, Audatty also flashes its taskbar button while it awaits attention.
**Tools > AI Access > Reset AI access** revokes active approvals and restores prompting.
See [ADR 0017](0017-comprehensive-mcp-agent-control-surface.md) for the current authority model.

`TOKEN` mode authorizes requests that present the configured token in the configured HTTP header.
The token must be redacted everywhere except deliberate UI copy or regeneration actions.

`NONE` mode disables authorization checks after the endpoint accepts a local connection.
This mode is available in production builds.
It should still be clearly labeled as unsafe in the application preferences UI.

## Transport And Protocol Shape

The MCP transport is Streamable HTTP with JSON responses to POST requests.
The listener does not offer a persistent event stream or advertise subscriptions.
In `TOKEN` and `NONE` modes, the listener also supports [2026-07-28 per-request discovery](https://modelcontextprotocol.io/specification/2026-07-28/basic/transports/streamable-http).
Check the version, method and applicable name or URI headers against the request body before dispatch.
Discovery, listing and resource reads return private results with a zero cache lifetime because authorization and session state can change between calls.
Both protocol paths use the same registry, grants and application policy.
Approval mode rejects stateless discovery with HTTP 400 so dual-version clients can fall back to initialization and obtain a continuation.
Do not treat client metadata as proof of approval.

An isolated compatibility check with a synthetic tool exercised both token and approval modes.
Codex CLI 0.179.0-alpha.5.1 negotiated 2025-06-18 and requested tools, resources and resource templates in both modes.
Claude Code 2.1.322 used 2026-07-28 discovery in token mode and negotiated 2025-11-25 in approval mode.
Repeat discovery in both modes when updating clients because their negotiation behavior can change.

The endpoint starts and stops with the application lifecycle.
The endpoint implementation must remain independent from Swing components.
The endpoint publishes data through application-level service facades and dedicated MCP DTOs.

The endpoint and current MCP status are discoverable through an application status dialog.
The application status dialog includes an MCP info tab.
The MCP info tab shows whether MCP is disabled, running, failed, or waiting for restart.
The MCP info tab may provide explicit copy actions for endpoint details and token material.

MCP startup failure must not block normal application startup.
The failure is logged, the MCP status becomes failed, and the user can inspect the failure through application status.
If the configured fixed port is occupied, Audatty logs the MCP startup failure, shows warning status, and continues
normal application startup.
Audatty does not automatically choose another port.
The MCP endpoint does not write a local metadata file for external tool discovery.

## Initial MCP Surface

The initial surface is read-only and low-risk.
Profile and session metadata is exposed only for saved servers with `mcpAccessEnabled`.

Application status:

- App name.
- App version/build if available.
- MCP enabled/running/failed state.

Capability coverage:

- Audatty capability codes and names.
- Current MCP coverage state.
- Read-only versus deferred control-plane exposure.

Connection manager summary:

- Saved-server names and IDs for MCP-enabled saved servers.
- Exact saved-server hostnames for MCP-enabled saved servers.
- Authentication method without key paths or secrets.

Active session summary:

- Session ID.
- Display title.
- Connection state.
- Connection duration.
- Session start timestamp.
- Selected/not selected.
- Alternate-screen flag.
- Special-key mode flag.
- Exact remote host, port, and username.

Explicitly excluded from the initial surface:

- Passwords and passphrases.
- Private key file contents.
- Private key file paths.
- Saved-server mutation.
- Connect, disconnect, reconnect, and close commands.
- Terminal input.
- Terminal screen contents.
- Terminal scrollback.

## Future Control Surface

Future MCP control operations are expected but not part of the first implementation.
The profile-level MCP access toggle is intended to support that later control surface.
The first future control operation to consider is terminal input.
The profile-level MCP access toggle remains a single flag rather than a set of permissions.
Any future terminal input, terminal screen, scrollback, session lifecycle, or profile mutation capabilities require a
separate review.
ADR 0017 provides the draft control-plane review for session lifecycle, terminal input, terminal observation,
diagnostics, SFTP, forwarding, presentation coordination, and sensitive-input request capabilities.

## Architecture

MCP resources and tools should be declared with annotations.
Compile-time annotation processing should generate runtime contribution classes from those annotations.
Guice should assemble generated contributions through explicit multibindings.

The transferable concepts are:

- Annotate MCP tool methods.
- Annotate MCP resource methods.
- Generate stable resource and tool metadata from annotations at compile time.
- Route invocations through a registry.
- Emit official MCP tool annotations such as read-only, destructive, idempotent, and open-world hints.
- Keep authorization and redaction centralized.

## Dependency Injection Architecture

Guice should assemble MCP from explicit modules and multibindings.
The design should avoid classpath scanning.
Each module that contributes MCP behavior should bind generated contribution classes into a multibinder.
The MCP registry should consume generated contributions and must not use runtime method scanning.

Core API abstractions:

- `McpOperations`
    - Marker interface for classes that provide annotated MCP resources or tools.
    - Implemented by application-specific provider classes.

- `@McpResource`
    - Method annotation for read-only MCP resources.
    - Defines URI, name, description, and MIME type.

- `@McpTool`
    - Method annotation for MCP tools.
    - Defines name, description, and MCP tool annotation metadata.

- MCP tool annotation metadata
    - Java annotations must provide a way to emit MCP `Tool.annotations`.
    - The supported metadata fields are `title`, `readOnlyHint`, `destructiveHint`, `idempotentHint`, and
      `openWorldHint`.
    - Empty `title` means the `title` field is omitted from MCP metadata.
    - Boolean defaults should match the MCP schema defaults.
    - The default for `readOnlyHint` is `false`.
    - The default for `destructiveHint` is `true`.
    - The default for `idempotentHint` is `false`.
    - The default for `openWorldHint` is `true`.
    - Read-only Audatty tools should set `readOnlyHint = true` and `destructiveHint = false`.
    - Read-only Audatty tools that only inspect local app state should usually set `openWorldHint = false`.
    - Future tools that send terminal input or affect remote systems should keep `openWorldHint = true`.
    - The registry should reject contradictory metadata where `readOnlyHint = true` and `destructiveHint = true`.
    - The registry should expose these values directly through `tools/list` metadata.

- `@McpArgument`
    - Record-component annotation for tool argument metadata on structured argument DTOs.
    - Defines optional argument name override, type, description, and required flag.
    - When the annotation name is empty, the record component name is used.

- `McpEndpointContribution`
    - Generated or hand-written descriptor and invocation adapter for one operation provider.
    - Exposes resource descriptors, tool descriptors, and direct invocation dispatch.
    - Generated contributions call annotated provider methods directly.

- MCP annotation processor
    - Runs during Java compilation for modules that contain MCP operation providers.
    - Validates method shape and annotation consistency.
    - Generates one `McpEndpointContribution` implementation per provider class with MCP annotations.

- `McpMethodRegistry`
    - Receives generated `McpEndpointContribution` instances through Guice.
    - Produces stable tool and resource metadata.
    - Invokes selected resources and tools through generated direct dispatch.
    - Rejects duplicate tool names and resource URIs at startup.

- `McpAuthorizationService`
    - Evaluates `NONE`, `TOKEN`, and `APPROVAL_DIALOG` authorization modes.
    - Owns approval state for the current application run.
    - Does not expose tokens in diagnostics.

- `McpRedactionService`
    - Redacts tokens, private key paths, and sensitive values before logging or returning diagnostics.
    - Is used by protocol handling, diagnostics, and DTO construction.

- `McpRuntime`
    - Starts and stops the local streaming HTTP server.
    - Reports runtime state: disabled, restart required, starting, running, failed, and stopped.
    - Never starts when `McpSettings.enabled` is false.

- `McpProtocolService`
    - Handles JSON-RPC or MCP protocol requests.
    - Delegates list/read/call operations to `McpMethodRegistry`.
    - Applies authorization checks before registry dispatch.

Guice binding shape:

```java
public final class McpServerModule extends AbstractModule {
    @Override
    protected void configure() {
        bind(McpRuntime.class).to(DefaultMcpRuntime.class).in(Singleton.class);
        bind(McpMethodRegistry.class).to(ContributionMcpMethodRegistry.class).in(Singleton.class);
        bind(McpProtocolService.class).to(DefaultMcpProtocolService.class).in(Singleton.class);
        bind(McpAuthorizationService.class).to(DefaultMcpAuthorizationService.class).in(Singleton.class);
        bind(McpRedactionService.class).to(DefaultMcpRedactionService.class).in(Singleton.class);
        Multibinder.newSetBinder(binder(), McpEndpointContribution.class);
    }
}
```

Application modules add providers through the same multibinder:

```java
public final class AppMcpModule extends AbstractModule {
    @Override
    protected void configure() {
        Multibinder<McpEndpointContribution> contributions =
                Multibinder.newSetBinder(binder(), McpEndpointContribution.class);
        contributions.addBinding().to(ApplicationStatusMcpOperations_McpContribution.class).in(Singleton.class);
        contributions.addBinding().to(ConnectionManagerMcpOperations_McpContribution.class).in(Singleton.class);
        contributions.addBinding().to(ActiveSessionMcpOperations_McpContribution.class).in(Singleton.class);
    }
}
```

Operation providers should depend on narrow application-facing facades.
They should not depend directly on Swing widgets, SSH sessions, or mutable settings objects.
Examples of facade interfaces are `McpApplicationStatusSource`, `McpConnectionProfileSource`, and
`McpActiveSessionSource`.

The app module owns those facade implementations.
The facade implementations translate current app state into immutable DTOs.
The DTO construction step applies the profile-level `mcpAccessEnabled` gate.
The DTO construction step also applies redaction before data reaches the MCP server.

The registry startup flow is:

1. Java compilation runs the MCP annotation processor for operation provider classes.
2. The processor validates annotated method signatures and annotation consistency.
3. The processor generates `McpEndpointContribution` classes with descriptors and direct invocation dispatch.
4. Guice creates operation providers and generated contributions through normal injection.
5. `ContributionMcpMethodRegistry` receives `Set<McpEndpointContribution>`.
6. The registry validates uniqueness of generated resource URIs and tool names.
7. Protocol handlers use descriptor metadata for `tools/list`, `resources/list`, and invocation routing.

Method signature rules:

- Resource methods should take no arguments and return DTOs or JSON-serializable values.
- Tool methods may take no arguments or one structured argument object.
- Structured tool arguments must be record DTOs with `@McpArgument` on every record component.
- Raw `Map<String, Object>` arguments are not accepted in operation providers.
- Tool methods must declare MCP tool annotations explicitly when schema defaults would mislead clients.
- Read-only tools should set `readOnlyHint = true` and `destructiveHint = false`.
- Tools that can affect remote systems should set `readOnlyHint = false` and choose `destructiveHint` deliberately.
- Tools that can affect remote systems should normally keep `openWorldHint = true`.
- Mutating and control tools remain unavailable until a later ADR accepts the matching control surface.

Example read-only tool annotation:

```java
@McpTool(
    name = "sessions.list",
    description = "List active sessions exposed through MCP.",
    title = "List active sessions",
    readOnlyHint = true,
    destructiveHint = false,
    idempotentHint = true,
    openWorldHint = false
)
public List<McpSessionSummary> listSessions() {
    return sessionSource.listSessions();
}
```

Lifecycle wiring:

- The desktop app creates the Guice injector with MCP modules installed.
- MCP runtime startup is controlled by application lifecycle code, not module installation.
- Startup reads `McpSettings.enabled`.
- If MCP is disabled, the runtime reports disabled and does not bind a socket.
- If MCP is enabled, the runtime binds loopback on port `37701`.
- If bind fails, the runtime reports failed and normal application startup continues.
- Application shutdown calls `McpRuntime.stop()`.

UI integration:

- UI code observes `McpRuntimeStatus` rather than server internals.
- Application preferences edit persisted `McpSettings`.
- The application status dialog reads `McpRuntimeStatus` and redacted endpoint details.
- Token copy and regeneration actions go through a small application service that can require confirmation.

Test architecture:

- Unit tests can construct `ContributionMcpMethodRegistry` with fake `McpEndpointContribution` sets.
- Annotation processor tests should verify generated descriptors and direct dispatch for annotated operation providers.
- Authorization tests can use fake approval and settings providers.
- Protocol tests can bind fake operations and assert metadata and invocation behavior.
- App tests can bind fake facade sources without starting an HTTP listener.

Modules:

- `:mcp:api`
    - Contains annotations, generated-contribution contracts, DTO contracts, and Guice binding support.
    - Exists to keep the MCP server independent from application-specific resource providers.
    - May be used to break cyclic module dependencies when warranted.

- `:mcp:processor`
    - Contains the compile-time annotation processor for MCP provider annotations.
    - Depends on `:mcp:api`.
    - Does not depend on Swing rendering or SSH implementation details.

- `:mcp:server`
    - Contains MCP protocol handling and the local streaming HTTP endpoint.
    - Depends on `:mcp:api`.
    - Does not depend on Swing rendering or SSH implementation details.

- `:settings`
    - Adds `McpSettings` under application settings.
    - Adds profile-level MCP access setting.
    - Validates defaults and redaction behavior.

- `:app`
    - Owns MCP lifecycle coordination.
    - Provides application, profile, and session summary providers.
    - Starts MCP when enabled and reports MCP status to the UI.
    - Reads application/session/profile summaries without depending on Swing rendering classes.

Dependency direction:

- MCP transport may depend on DTO/service interfaces.
- MCP transport must not depend on Swing rendering.
- MCP transport must not depend directly on SSH implementation details.
- Terminal core remains independent of MCP.
- SSH transport remains independent of MCP.

## Persistence And Secrets

MCP enabled state and non-secret config may be stored in the existing JSON settings.
Profile-level MCP access may be stored with the saved-server profile.
Token-mode access tokens may initially be stored in the existing JSON settings.
Logs, diagnostics, and MCP responses must redact secrets.

## UI Requirements

Application preferences show MCP settings in a dedicated section or tab.
The MCP configuration UI must be implemented before or together with endpoint implementation.
Changing MCP enabled state, bind address, port, or authorization mode requires application restart.
The UI clearly indicates when a restart is required.

When MCP is active, the application status bar shows an MCP status icon.
When the MCP server is enabled and listening, the status bar shows an MCP logo resembling an electric coil symbol.
The application status dialog includes an MCP info tab.
Secret values are never displayed in cleartext after generation.
A copy action may expose endpoint or token details only after explicit user action.
Token copy and regeneration actions require confirmation.

## Logging And Diagnostics

Log server lifecycle events: disabled, starting, started, failed, stopped.
Log every MCP HTTP request at least once, including method, remote address, and final high-level outcome.
Log every JSON-RPC request at least once, including method, id, completion, rejection, or internal failure.
Redact tokens and sensitive values.
Include bind address and port only if considered non-sensitive by policy.
Record authorization failures without logging presented credentials.
Add user-facing diagnostics for startup failure and port conflicts.
Do not log MCP request parameters by default because future methods may carry terminal input, file paths, or other
sensitive operational data.
Internal MCP exceptions are logged with stack traces, while client responses keep the generic internal-error message.

## MCP Coverage Expansion

Manual testing showed that the initial MCP surface is too narrow for the intended DevOps-assistant use case.
The current implemented surface covers application status, MCP-enabled saved-server summaries, and active-session
summaries with redacted semantic snapshot counters.
It does not yet cover most user-visible application capabilities.

Coverage candidates that are suitable for near-term read-only MCP exposure:

- [x] Session semantic snapshot detail.
  Expose structured current directory, shell state, terminal feature policy, hyperlink-policy state, clipboard-policy
  state, parser plugin, terminal size, and discrepancy summaries.
- Connection diagnostics.
  Expose the connection-step model from `SSH-WL-020`, including DNS, TCP, SSH banner, key exchange, authentication,
  session allocation, PTY allocation, and shell readiness outcomes.
  **Bounded connection diagnostics delivered.** The full per-stage projection remains pending.
- Terminal health.
  Expose parser warning counters, terminal feature state, alternate-screen state, bracketed-paste state, and recent
  sanitized terminal-event types.
  **Terminal state projection delivered.** The planned parser warning counters remain pending.
- SFTP activity.
  Expose active SFTP transfers and recent transfer outcomes without file contents or private key paths.
- Presentation status.
  Expose whether a session is presenting, the configured presentation title, and presentation-safe rendering flags.
  **Presentation state delivered.** The MCP resource exposes whether a session is presenting.
- Saved profile policy.
  Expose non-secret policy fields such as MCP access, paste policy, remote clipboard policy, hyperlink policy, parser
  plugin selection, and terminal identity settings.
  **Profile access preset delivered.** The broader non-secret policy summary remains pending.
- [x] Application capability registry.
  Expose a static list of implemented Audatty capabilities and their MCP coverage status so clients can adapt instead of
  probing undocumented behavior.

Coverage candidates that require a separate control-plane approval before implementation:

- [x] Starting, stopping, reconnecting, or closing sessions.
- [x] Sending terminal input.
- Sending sensitive input or stored credentials.
- Replaying input sequences.
- Opening SFTP sessions or initiating transfers.
- [x] Running structured remote probes.
- Starting or stopping tunnels.
- Reading raw terminal screen content, scrollback, or command output.
- Mutating saved profiles or application settings.

[ADR 0017](0017-comprehensive-mcp-agent-control-surface.md#implementation-roadmap) records the approval gates and delivered tool scope.

The near-term read-only candidates should be implemented as dedicated DTOs derived from application services or the
semantic session model.
They should not serialize internal domain objects directly.
Every new MCP capability must state its redaction rules, profile-level exposure gate, logging behavior, and tests before
it is accepted.

## Validation Plan

Automated tests:

- [x] Settings defaults: MCP disabled by default.
- [x] Settings serialization and deserialization.
- [x] Profile-level MCP access default and serialization.
- Configuration validation for bind address, port, and auth mode.
- Redaction tests for logs, diagnostics, DTOs, and token copy surfaces.
- Server lifecycle tests for disabled, enabled, startup failure, shutdown, and restart-required states.
- [x] Authorization tests for missing, invalid, and valid credentials.
- [x] Approval-dialog authorization tests with deterministic test doubles.
- Annotation processor tests for generated resources, tools, and tool annotation metadata.
- Annotation processor tests for MCP tool annotation defaults.
- Registry tests for duplicate names and contradictory read-only and destructive metadata.
- DTO serialization tests for each exposed resource/tool.
- Negative exposure tests proving secrets, key paths, terminal input, terminal screen, and scrollback are not exposed.

Manual validation:

- Start Audatty with MCP disabled and confirm no endpoint is listening.
- Enable MCP and confirm endpoint starts after restart.
- Confirm the MCP status bar icon and MCP info tab reflect the running state.
- Connect with missing or invalid credentials and confirm rejection.
- Connect with valid credentials or approved dialog access and inspect the initial read-only surface.
- Confirm only MCP-enabled saved servers and sessions are listed.
- Confirm active sessions can be listed without exposing screen contents, scrollback, or input.
- Confirm logs contain no token, password, passphrase, private key path, or private key content.
- Occupy the configured port and confirm Audatty logs MCP failure while normal application startup proceeds.

## Implementation Steps

Suggested commit-sized subphases:

1. [x] Add MCP settings model, profile access flag, and configuration documentation.
2. [x] Add `:mcp:api` with annotations, generated-contribution contracts, descriptors, and registry interfaces.
3. [x] Add `:mcp:processor` with compile-time generation for MCP operation providers.
4. [x] Add `:mcp:server` lifecycle scaffold with disabled-by-default behavior.
5. Add application preferences UI and application status MCP info tab.
   **Delivered through MCP preferences and the standalone MCP Status dialog.**
6. [x] Add authorization modes and access checks.
7. [x] Add redacted DTOs and service facades for application, profile, and session status.
8. [x] Add initial read-only MCP resources/tools for allowed profiles and sessions.
9. [x] Add README and user documentation.
10. Perform full validation and close the ADR review placeholders.

## Consequences

Positive:

- Separates MCP policy decisions from the rest of Phase 3.
- Keeps the first MCP surface auditable and low-risk.
- Establishes clear tests for disabled-by-default and redaction behavior.
- Sets up a registry model that can grow without hard-wiring every tool into the protocol server.

Negative:

- Adds another local service lifecycle to the desktop app.
- Requires careful documentation and UI to avoid surprising users.
- Adds annotation and registry infrastructure before the initial surface is large enough to fully justify it.
- Future mutation/control features will need separate security review.

## Open Review Questions

All current review questions have been answered.
