# ADR 0006: MCP Subsystem

## Status

Draft for review.

## Date

2026-05-28

## Context

ADR 0005 included MCP in the broader Phase 3 plan. That made sense for initial
planning, but MCP has enough security, lifecycle, protocol, and product-surface
decisions to deserve its own ADR before implementation.

The MCP subsystem is intended to expose a small local integration surface for
Audatty. It must not weaken SSH security, terminal privacy, saved-server secret
handling, or application stability. The initial implementation should be
conservative and explicitly disabled unless the user enables it.

This document is intentionally editable. Sections marked `[USER INPUT
REQUIRED]` are open policy or product decisions that should be reviewed before
implementation begins.

## Decision Summary

[USER INPUT REQUIRED: Replace this section after review.]

Draft decision:

- Add an optional local MCP subsystem, disabled by default.
- Host it inside the desktop application process unless review selects an
  external helper process.
- Bind only to a local interface by default.
- Expose only low-risk read-only data initially.
- Do not expose terminal input, terminal scrollback, profile mutation, private
  key file contents, passwords, passphrases, or host-key verification bypasses.
- Require an explicit local authorization mechanism before accepting requests.

## Goals

- Provide a local MCP endpoint for read-only Audatty status and metadata.
- Keep the subsystem opt-in and visibly configurable.
- Preserve separation between MCP transport, application state, SSH transport,
  terminal core, and Swing rendering.
- Make data exposure easy to audit and test.
- Keep the first implementation small enough to validate before adding any
  control-plane capabilities.

## Non-Goals

- No remote network access by default.
- No terminal input injection.
- No terminal scrollback exposure.
- No saved password or passphrase storage.
- No private key file content access.
- No host-key verification bypass or SSH policy override.
- No saved-server mutation in the initial surface.
- No file transfer, port forwarding, or SFTP surface.

[USER INPUT REQUIRED: Confirm whether any of these non-goals should move into
future-scope rather than permanent non-goals.]

## User-Facing Configuration

The MCP subsystem should have a dedicated application-level configuration
section.

Draft options:

- `enabled`
  - Type: boolean.
  - Default: `false`.
  - Scope: Application only.
  - Meaning: Starts the local MCP endpoint when Audatty starts.

- `bindAddress`
  - Type: string or enum.
  - Default: `127.0.0.1`.
  - Scope: Application only.
  - Candidate values: `127.0.0.1`, `localhost`, `::1`, custom.
  - [USER INPUT REQUIRED: Decide whether custom bind addresses are allowed in
    Phase 3 or deferred.]

- `port`
  - Type: integer or automatic allocation.
  - Default: `[USER INPUT REQUIRED: fixed default, auto, or prompt?]`.
  - Scope: Application only.
  - Validation: TCP port range if fixed.

- `authorizationMode`
  - Type: enum.
  - Default: `[USER INPUT REQUIRED: token, loopback-only, OS-user-bound, or
    other?]`.
  - Scope: Application only.

- `accessToken`
  - Type: generated secret if token mode is selected.
  - Persistence: `[USER INPUT REQUIRED: settings file, OS credential store,
    generated per app start, or file with restricted permissions?]`.
  - Notes: Must be redacted from logs and diagnostics.

- `exposedResources`
  - Type: set of enum values or separate toggles.
  - Default: minimum read-only set.
  - [USER INPUT REQUIRED: Decide whether exposure is one coarse enable switch
    or separate per-resource toggles.]

Documentation requirement:

- Any new settings added here must also be documented in
  `doc/configuration/options.md`.

## Trust Boundary

The initial MCP server is a local integration endpoint. It should treat every
request as untrusted until it passes the configured authorization check.

Default trust assumptions:

- Localhost is not sufficient by itself if other local processes can connect.
- Access tokens or equivalent local secrets must not be logged.
- MCP requests must not receive raw terminal contents or sensitive local file
  paths unless a future ADR explicitly allows it.
- Data returned by MCP must be constructed through dedicated DTOs, not by
  serializing internal domain objects directly.

[USER INPUT REQUIRED: Define the intended user story. Is MCP primarily for
local automation by the same user, integration with the Codex app, scripting by
trusted local tools, or another scenario?]

## Transport And Protocol Shape

Draft approach:

- Use a streaming HTTP endpoint suitable for MCP communication.
- Start and stop the endpoint with the application lifecycle.
- Keep the endpoint implementation independent from Swing components.
- Publish data through an application-level service facade.

Open decisions:

- [USER INPUT REQUIRED: Confirm streaming HTTP as the Phase 3 transport, or
  choose stdio / named pipe / another local transport.]
- [USER INPUT REQUIRED: Decide whether the port is discoverable through a local
  metadata file, UI copy button, logs, or not discoverable.]
- [USER INPUT REQUIRED: Decide whether MCP startup failures should block app
  startup, disable MCP with a diagnostic, or prompt the user.]

## Initial MCP Surface

The initial surface should be read-only and low-risk.

Candidate resources/tools:

- Application status
  - App name.
  - App version/build if available.
  - MCP enabled/config summary with secrets redacted.
  - Active session count.

- Connection manager summary
  - Group names and IDs.
  - Saved-server names and IDs.
  - Saved-server hostnames: `[USER INPUT REQUIRED: expose exact host, redacted
    host, or omit host?]`.
  - Authentication method only, without key paths or secrets.

- Active session summary
  - Session ID.
  - Display title.
  - Connection state.
  - Selected/not selected.
  - Alternate-screen flag.
  - Special-key mode flag.
  - Remote endpoint metadata: `[USER INPUT REQUIRED: exact host/port/user,
    partial redaction, or omit?]`.

Explicitly excluded from initial surface:

- Terminal scrollback.
- Terminal input.
- Live screen buffer.
- Passwords and passphrases.
- Private key file contents.
- Full private key file paths unless explicitly approved.
- Saved-server mutation.
- Connect/disconnect/reconnect commands.

## Architecture

Proposed modules/classes are placeholders and may be adjusted during design.

- `:settings`
  - Add `McpSettings` under application settings.
  - Validate defaults and redaction behavior.

- `:app`
  - Add `McpService` or equivalent application facade.
  - Own lifecycle coordination: start when enabled, stop on app shutdown.
  - Read application/session/profile summaries without depending on Swing
    rendering classes.

- New module or package:
  - `[USER INPUT REQUIRED: decide whether MCP lives in :app initially or a new
    :mcp module.]`
  - Candidate: `:mcp` for protocol and HTTP server code.
  - Candidate: app-local package for a smaller first implementation.

Dependency direction:

- MCP transport may depend on DTO/service interfaces.
- MCP transport must not depend on Swing rendering.
- MCP transport must not depend directly on SSH implementation details.
- Terminal core remains independent of MCP.
- SSH transport remains independent of MCP.

## Persistence And Secrets

- MCP enabled state and non-secret config may be stored in the existing JSON
  settings.
- Secrets must be handled according to the selected authorization mode.
- Logs, diagnostics, and MCP responses must redact secrets.

[USER INPUT REQUIRED: Decide whether an MCP token may be persisted in the JSON
settings file. Conservative recommendation: do not persist raw tokens in the
settings JSON.]

## UI Requirements

Draft UI behavior:

- Application preferences show MCP settings in a dedicated section/tab.
- The UI clearly indicates whether MCP is disabled, running, failed, or
  awaiting restart.
- Secret values are never displayed in cleartext after generation.
- A copy action may expose endpoint/token details only after explicit user
  action.

[USER INPUT REQUIRED: Decide whether enabling/disabling MCP applies
immediately, requires restart, or offers both.]

## Logging And Diagnostics

- Log server lifecycle events: disabled, starting, started, failed, stopped.
- Redact tokens and sensitive values.
- Include bind address and port only if considered non-sensitive by policy.
- Record authorization failures without logging presented credentials.
- Add user-facing diagnostics for startup failure and port conflicts.

## Validation Plan

Automated tests:

- Settings defaults: MCP disabled by default.
- Settings serialization and deserialization.
- Configuration validation for bind address, port, and auth mode.
- Redaction tests for logs/diagnostics/DTOs.
- Server lifecycle tests for disabled, enabled, startup failure, shutdown.
- Authorization tests for missing, invalid, and valid credentials.
- DTO serialization tests for each exposed resource/tool.
- Negative exposure tests proving secrets, terminal scrollback, and terminal
  input are not exposed.

Manual validation:

- Start Audatty with MCP disabled and confirm no endpoint is listening.
- Enable MCP and confirm endpoint starts only on allowed bind address.
- Connect with missing/invalid credentials and confirm rejection.
- Connect with valid credentials and inspect the initial read-only surface.
- Confirm active sessions can be listed without exposing scrollback or input.
- Confirm logs contain no token, password, passphrase, or private key content.

## Implementation Steps

Suggested commit-sized subphases:

1. Add MCP settings model and documentation.
2. Add redacted DTOs and service facade for application/profile/session status.
3. Add disabled-by-default server lifecycle scaffold.
4. Add authorization and access checks.
5. Add initial read-only MCP resources/tools.
6. Add application preferences UI for MCP configuration.
7. Add README and user documentation.
8. Perform full validation and close the ADR review placeholders.

[USER INPUT REQUIRED: Confirm whether UI configuration should precede endpoint
implementation, or whether a settings-only first slice is acceptable.]

## Consequences

Positive:

- Separates MCP policy decisions from the rest of Phase 3.
- Keeps the first MCP surface auditable and low-risk.
- Establishes clear tests for disabled-by-default and redaction behavior.

Negative:

- Adds another local service lifecycle to the desktop app.
- Requires careful documentation and UI to avoid surprising users.
- Future mutation/control features will need separate security review.

## Open Review Checklist

- [ ] Confirm primary MCP user story.
- [ ] Confirm transport.
- [ ] Confirm bind-address policy.
- [ ] Confirm port policy.
- [ ] Confirm authorization mode and token persistence policy.
- [ ] Confirm exact initial data exposure.
- [ ] Confirm whether host/user/port metadata is sensitive.
- [ ] Confirm module boundary: `:app` package or new `:mcp` module.
- [ ] Confirm UI behavior for enable/disable and token display.
- [ ] Confirm whether any control-plane operations are allowed in Phase 3.
- [ ] Confirm documentation locations to update during implementation.
