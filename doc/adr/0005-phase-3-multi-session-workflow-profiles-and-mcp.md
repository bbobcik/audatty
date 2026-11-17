# ADR 0005: Phase 3 Multi-Session Workflow, Profiles, and MCP

## Status

Accepted

## Date

2026-05-28

## Context

ADR 0001 defines Phase 3 as the multi-session workflow, profiles, and MCP
phase. ADR 0004 completed the Phase 2 single-window client: menu and shortcut
actions, reconnect support, terminal preferences, safer paste behavior,
bracketed paste handling, improved terminal selection and focus behavior,
structured diagnostics, and broader tests around settings, terminal behavior,
and connection action state.

Phase 3 should move Audatty from repeated single-session use to daily
multi-session use. The main product shift is that a connection should no longer
be treated as the whole application. Instead, profiles describe reusable
connection intent, sessions represent active remote terminals, and the Swing UI
can host multiple active sessions at once.

The primary multi-session navigation model will be a tree-based connection
manager rather than a tabbed interface. DevOps-oriented usage often involves
many saved servers and many parallel active sessions, where a horizontal tab
strip becomes difficult to scan and manage. The tree gives the UI stable
hierarchy and room for future operational grouping.

The connection manager tree contains:

- One root group.
- Child groups nested under the root group or another group.
- Saved servers nested under groups.
- Active sessions nested under saved servers.

The connection manager may eventually support alternate placements such as
right-docked or on-demand display. Phase 3 will implement the left-docked form
only.
Configuration itself should not use PuTTY/KiTTY-style modal dialogs as the
primary interaction model. Audatty should instead follow an approach closer to
VirtualBox: selecting an item in the manager replaces the main application panel
with the relevant configuration or runtime view.

Tree selection controls the main panel:

- Selecting a group shows a basic group configuration panel.
- Selecting a saved server shows a tabbed saved-server configuration panel.
- Selecting an active session switches the main panel to that session's
  terminal.

Saved-server configuration is tabbed. The main tab is a navigator and session
initiator, not a dense all-settings form. Other tabs should group settings by
inheritance behavior: each tab should contain either inheritable settings or
saved-server-only settings, avoiding a mixture where practical.

Configuration is hierarchical. For each inheritable setting, the effective
value is the first available value from:

1. Saved-server configuration.
2. Direct parent group configuration.
3. Other ancestor group configuration, walking toward the root group.
4. Application configuration.

Some settings are saved-server-only and are never inherited, such as server
address and other fields that define the identity of the remote endpoint.

This ADR is intentionally an initial draft. The feature list is expected to be
reviewed and amended before the implementation steps are finalized.

## Feature List

Phase 3 is expected to implement these features:

- Session model for multiple simultaneous SSH shell sessions.
- Left-docked tree-based connection manager.
- Connection manager tree with one root group, optional nested groups, saved
  servers under groups, and active sessions under saved servers.
- Terminal work area that displays the session selected in the connection
  manager tree.
- Main application panel replacement based on tree selection: group
  configuration, saved-server configuration, or active-session terminal.
- Non-modal configuration workflow for groups and saved servers.
- Per-session title, connection state, diagnostics, terminal screen state, and
  special-key mode indicator.
- New connection flow that can open a session under a saved server without
  replacing an existing session.
- Active-session close behavior with confirmation when the remote shell is
  active or a connection attempt is in progress.
- Disconnect and reconnect actions scoped to the selected active session.
- Keyboard shortcuts for new connection, close selected session, next active
  session, previous active session, focus connection tree, and reconnect
  selected session.
- Saved-server profiles containing:
    - profile name
    - host
    - port
    - username
    - authentication preference
    - private-key file reference when public-key authentication is selected
    - terminal preference overrides where warranted
    - optional startup command
- Saved-server profile and group hierarchy persistence in the existing JSON
  settings subsystem.
- Hierarchical effective-configuration resolution from saved server to parent
  groups to root group to application defaults.
- Clear separation between inheritable settings and saved-server-only settings.
- Saved-server configuration tabs organized so each tab pane contains either
  inheritable settings or exclusive saved-server settings where practical.
- Saved-server main configuration tab focused on navigation and session
  initiation.
- Group create, rename, move, and delete actions for organizing saved servers.
- Saved-server create, edit, duplicate, move, delete, and connect actions.
- Connection manager behavior suitable for browsing, filtering, grouping, and
  launching saved servers.
- Tree selection and expansion-state behavior suitable for many saved servers
  and many parallel active sessions.
- Saved-server and group validation, including duplicate-name handling within
  the relevant parent group.
- Import-safe saved-server storage that does not persist passwords or
  private-key passphrases in Audatty-managed JSON.
- Optional recent connection affordance only if it naturally falls out of the
  saved-server model and does not create a second persistence concept.
- Migration or fallback behavior for Phase 2 settings files.
- Documentation updates for saved servers, groups, the connection manager,
  shortcuts, session lifecycle, and security-sensitive persistence behavior.
- Automated tests for saved-server and group persistence, validation,
  multi-session orchestration, tree action state, close confirmation policy,
  and migration behavior.
- A simple local MCP server using a streaming HTTP endpoint.
- Explicit MCP activation setting, disabled by default.
- MCP local trust model defining bind address, port selection, access token or
  equivalent local secret, and data exposure rules.
- Initial MCP tools or resources limited to low-risk local operations, such as
  reading application/session status and listing profile metadata.
- Tests for MCP configuration, disabled-by-default behavior, access checks, and
  serialization of exposed data.

Features currently out of scope for Phase 3:

- Saved passwords or private-key passphrases.
- System credential-store integration, unless needed to finish the profile
  model safely.
- Multiple application windows.
- Split panes.
- Detached sessions.
- Modal configuration dialogs as the primary saved-server or group editing
  workflow.
- Session persistence across application restart.
- Port forwarding.
- SFTP or file transfer.
- Anti-idle behavior.
- TMUX-aware behavior.
- Terminal fidelity work not required by the connection manager or profiles.
- Full remote-control MCP access to terminal input or profile secrets.
- Exposing terminal scrollback through MCP.
- Application packaging or installer work.

## Subphase Strategy

Phase 3 changes the ownership model for application state. It should therefore
be implemented as reviewable subphases that keep the application buildable and
the unit test suite passing. Each subphase should normally land as one focused
commit, unless implementation reveals a clear reason to split it further.

The proposed subphases are:

1. [x] Phase 3A: session abstraction and multi-session coordinator.
2. [x] Phase 3B: connection manager tree shell and selected-session actions.
3. [x] Phase 3C: group, saved-server, and inherited-configuration model.
4. [x] Phase 3D: non-modal group and saved-server management UI.
5. [x] Phase 3E: connection-manager-driven session launch and migration cleanup.
6. [x] Phase 3F: local MCP activation, trust model, and endpoint scaffold.
7. [x] Phase 3G: MCP status/profile metadata surface and documentation.
8. Phase 3H: end-to-end validation and final Phase 3 documentation cleanup.
   **Documentation completed.** The complete manual multi-session checklist has no recorded result here.

The checked items record implementation.
`MultiSessionCoordinatorTest`, `ConnectionTreeActionAcceptanceTest`, `EffectiveConnectionSettingsTest`, and `AppMcpResourceProtocolTest` cover the corresponding workflows.

## Implementation Steps

The proposed Phase 3 implementation sequence is grouped by subphase.

### Phase 3A: Session Abstraction And Multi-Session Coordinator

Purpose: separate active terminal session state from the current single-window
assumption before adding the connection manager tree.

Scope:

- Introduce an application-level session identifier and session record.
- Extract selected pieces of the current single-session coordinator into a
  reusable per-session lifecycle object where practical.
- Add a multi-session coordinator that can create, select, disconnect,
  reconnect, and close sessions.
- Preserve the separation between app orchestration, SSH transport, terminal
  core, and Swing rendering.
- Define how session state events are published to UI actions.

Validation:

- Add tests for session creation, selection, independent state transitions,
  selected-session action routing, disconnect/reconnect scoping, and cleanup.
- Run affected `:app:test` and any affected lower-module tests.

Suggested commit boundary:

- `Phase 3A: add multi-session coordinator`

### Phase 3B: Connection Manager Tree Shell And Selected-Session Actions

Purpose: host multiple session views in the Swing application while keeping
terminal rendering independent from SSH, and use a tree rather than tabs for
navigation.

Scope:

- Replace the single terminal host area with a split layout: left-docked
  connection manager tree and central selected-session terminal area.
- Add the initial tree node model for root group, groups, saved servers, and
  active sessions.
- Create one terminal panel and status binding per active session.
- Route menu actions and shortcuts to the selected active session.
- Show per-session title, connection state, diagnostics, screen state, and
  special-key mode.
- Implement close confirmation for active or connecting sessions.
- Keep existing single-session workflows working as the simplest one-server,
  one-session case.

Validation:

- Add focused tests for tree action enabled state, selected-session routing,
  active-session close policy, and per-session status projection where
  practical without fragile UI automation.
- Manually validate two simultaneous sessions against a local or disposable SSH
  server.

Suggested commit boundary:

- `Phase 3B: add connection manager tree shell`

### Phase 3C: Group, Saved-Server, And Inherited-Configuration Model

Purpose: add reusable connection settings without storing secrets.

Scope:

- Add group and saved-server profile value objects in the settings subsystem.
- Define which settings are inheritable and which are saved-server-only.
- Define effective-configuration resolution from saved server through ancestor
  groups to application defaults.
- Persist the group hierarchy and saved-server collection in the existing JSON
  settings file or a clearly named adjacent JSON file if separation is
  warranted.
- Enforce exactly one root group.
- Represent active sessions as runtime-only children of saved servers, not as
  persisted settings data.
- Store authentication preference and private-key file references, but not
  passwords or passphrases.
- Add saved-server validation for name, host, port, username, authentication
  fields, startup command, and terminal overrides.
- Add group validation for name, parentage, cycles, and deletion constraints.
- Add validation preventing inherited and saved-server-only settings from being
  mixed in the same configuration tab definition where practical.
- Preserve compatibility with existing Phase 2 settings files.

Validation:

- Add parameterized tests for group and saved-server validation.
- Add tests for hierarchical effective-configuration resolution and override
  precedence.
- Add JSON serialization and deserialization tests.
- Add migration or fallback tests for Phase 2 settings.
- Run `.\gradlew.bat :settings:test`.

Suggested commit boundary:

- `Phase 3C: add persisted groups and inherited settings`

### Phase 3D: Non-Modal Group And Saved-Server Management UI

Purpose: provide user-facing saved-server management before wiring the
connection manager into multi-session connection flow.

Scope:

- Add left-docked connection manager controls for listing and filtering saved
  servers.
- Replace the main application panel when a tree node is selected.
- Show a basic group configuration panel for selected groups.
- Show a tabbed saved-server configuration panel for selected saved servers.
- Show the selected active session terminal for selected active sessions.
- Keep saved-server configuration non-modal.
- Make the saved-server main tab a navigator and session initiator.
- Organize saved-server configuration tabs around inheritable versus
  saved-server-only settings.
- Add group create, rename, move, and delete commands.
- Add saved-server create, edit, duplicate, move, delete, and connect commands.
- Reuse Phase 2 connection validation and diagnostics patterns where possible.
- Make destructive group and saved-server deletion explicit.
- Keep saved-server editing focused on non-secret data.

Validation:

- Add tests for group actions, saved-server actions, duplicate-name behavior,
  validation feedback, tree ordering, main-panel replacement, and persistence
  interactions where practical.
- Manually validate group and saved-server create, edit, duplicate, move,
  delete, non-modal configuration, and launch paths.

Suggested commit boundary:

- `Phase 3D: add non-modal manager configuration UI`

### Phase 3E: Connection-Manager-Driven Session Launch And Migration Cleanup

Purpose: make the connection manager tree the normal connection workflow while
preserving direct ad hoc connections where useful.

Scope:

- Allow saved-server connect actions to open active sessions under the selected
  saved server.
- Allow ad hoc connection from the existing connect flow to open an active
  session, using an unsaved or temporary saved-server placement decision.
- Decide whether successful ad hoc connections can be saved as saved servers.
- Scope reconnect to the selected active session and its original non-secret
  connection source.
- Update menus, shortcuts, status text, tree labels, and README behavior
  descriptions.

Validation:

- Add tests for saved-server-to-session conversion, ad hoc session creation,
  reconnect source behavior, tree placement behavior, and selected-session
  command routing.
- Manually validate mixed saved-server and ad hoc sessions.
- Run `.\gradlew.bat build`.

Suggested commit boundary:

- `Phase 3E: wire connection manager into session launch`

### Phase 3F: Local MCP Activation, Trust Model, And Endpoint Scaffold

Purpose: introduce MCP infrastructure without exposing sensitive terminal or
profile data by default.

Scope:

- Add MCP configuration to settings, disabled by default.
- Define local bind behavior, port selection, and access control.
- Add a streaming HTTP endpoint scaffold suitable for MCP communication.
- Ensure the MCP server starts only when explicitly enabled.
- Keep MCP server code independent from Swing rendering and SSH transport.
- Add log redaction for MCP configuration and authentication material.

Validation:

- Add tests for disabled-by-default behavior, configuration validation, server
  lifecycle, and access checks.
- Run focused module tests and `:app:test`.

Suggested commit boundary:

- `Phase 3F: add disabled local MCP endpoint`

### Phase 3G: MCP Status And Profile Metadata Surface

Purpose: expose a small low-risk MCP surface that proves the integration model.

Scope:

- Expose read-only application status.
- Expose active session summary without terminal scrollback or input access.
- Expose profile metadata only, excluding secrets and sensitive local file
  details where practical.
- Document the initial MCP surface and the explicit non-goals.

Validation:

- Add serialization tests for exposed MCP payloads.
- Add tests that sensitive profile fields and terminal contents are not exposed.
- Manually validate MCP startup, request handling, streaming behavior, and
  disabled behavior.

Suggested commit boundary:

- `Phase 3G: expose safe MCP status surface`

### Phase 3H: End-To-End Validation And Documentation Cleanup

Purpose: stabilize Phase 3 behavior and document the final user-facing model.

Scope:

- Run the full Gradle build.
- Perform manual validation with multiple live sessions.
- Update README and relevant documentation for the connection manager, groups,
  saved servers, active sessions, shortcuts, saved-server storage, and MCP.
- Record any known limitations for Phase 4 and later phases.

Validation:

- Run `.\gradlew.bat build`.
- Run `.\gradlew.bat :ssh:integrationTest` when Docker is available.
- Manually validate saved-server launch, ad hoc launch, tree navigation,
  disconnect, reconnect, close confirmation, and MCP disabled/enabled behavior.

Suggested commit boundary:

- `Phase 3H: document and validate phase 3`

## Architectural Constraints

- Keep terminal core logic independent from Swing and SSH concerns.
- Keep SSH transport independent from Swing rendering.
- Do not bypass host-key verification.
- Do not store passwords or private-key passphrases in Audatty-managed JSON.
- Keep session abstractions independent from the connection manager tree so
  future windows, panes, detached sessions, or alternate manager placements
  remain possible.
- Keep the connection manager placement configurable in design, even though
  Phase 3 implements only the left-docked placement.
- Keep configuration panel routing non-modal: tree selection should replace the
  main panel with the applicable group editor, saved-server editor, or terminal.
- Resolve inheritable settings through the saved-server, parent groups,
  ancestor groups, and application defaults in that order.
- Keep configuration tab definitions coherent: a tab should contain
  inheritable settings or saved-server-only settings, not both, where practical.
- Keep blocking SSH work off the Swing Event Dispatch Thread.
- Keep saved-server and group persistence in `:settings` or another non-UI
  boundary, not in Swing classes.
- Keep MCP integration optional and disabled unless explicitly configured.
- Do not expose terminal sessions, terminal input, terminal scrollback, or
  sensitive profile data through MCP without a separate explicit decision.
- Keep dependency versions and coherent bundles centralized in
  `gradle/libs.versions.toml`.
- Use JUnit Jupiter and AssertJ, with parameterized tests as the default when a
  behavior has multiple meaningful cases.

## Validation Plan

Automated validation should cover:

- Saved-server and group validation, persistence, duplicate-name handling, and
  migration from Phase 2 settings.
- Session model behavior with multiple independent sessions.
- Selected-session action routing for connect, disconnect, reconnect, close,
  copy, paste, preferences, and special-key mode.
- Active-session close confirmation policy.
- Per-session status and diagnostic projection.
- Connection manager tree behavior for groups, saved servers, active sessions,
  selection, filtering, and expansion state.
- Main-panel replacement behavior for group selection, saved-server selection,
  and active-session selection.
- Hierarchical effective-configuration resolution and saved-server-only setting
  enforcement.
- Saved-server-to-session conversion and ad hoc session launch.
- MCP configuration validation and disabled-by-default behavior.
- MCP access checks and redaction of sensitive profile/session data.

Manual validation should cover:

- Launch the application with no saved servers.
- Create, rename, move, and delete groups.
- Create, edit, duplicate, move, delete, and connect saved servers.
- Select groups, saved servers, and active sessions and confirm the main panel
  switches to the expected configuration or terminal view.
- Verify inherited setting values flow from application defaults through root
  and nested groups to saved servers.
- Open multiple simultaneous SSH sessions.
- Mix saved-server-based and ad hoc connections.
- Switch selected active sessions in the connection manager while sessions are
  producing output.
- Disconnect, reconnect, and close the selected active session without
  affecting other active sessions.
- Attempt to close active, disconnected, failed, and connecting sessions.
- Restart the application and confirm saved servers and groups persist.
- Confirm passwords and passphrases are not written to Audatty-managed JSON.
- Confirm MCP remains unavailable until explicitly enabled.
- Enable MCP locally and validate the initial read-only status/profile surface.

## Exit Criteria

Phase 3 is complete when:

- Users can maintain a small set of saved servers.
- Users can organize saved servers into groups.
- Users can open and work with multiple simultaneous SSH sessions through the
  left-docked connection manager.
- Selecting a group, saved server, or active session replaces the main panel
  with the corresponding non-modal configuration or terminal view.
- Inheritable settings resolve predictably from saved server through ancestor
  groups to application defaults.
- Saved-server-only settings are not presented as inherited settings.
- Connection, disconnect, reconnect, paste, preferences, and special-key actions
  apply predictably to the selected active session.
- Active or connecting sessions are protected by close confirmation.
- Saved-server and group persistence is deterministic, tested, and does not
  store secrets.
- Existing Phase 2 settings remain usable.
- MCP has an explicit disabled-by-default activation model and a documented
  local trust boundary.
- The initial MCP surface exposes only low-risk read-only status or metadata.
- The full Gradle build passes.
- README and relevant documentation describe Phase 3 behavior and known
  limitations.

## Consequences

Phase 3 introduces the core application state model that later panes, detached
sessions, port forwarding, file transfer, and TMUX-aware behavior will build on.
The main design risk is binding sessions too tightly to the current left-docked
tree UI. Keeping a session-neutral coordinator gives the UI a practical
connection manager now while leaving room for right-docked, on-demand, window,
pane, or detached-session models.

MCP introduces a second local integration surface. Keeping it disabled by
default and initially read-only limits the security exposure while still proving
the server lifecycle, streaming HTTP endpoint, configuration model, and local
access boundary.

## Deferred Decisions

- Credential-store integration remains deferred unless the reviewed Phase 3
  feature list explicitly pulls it in.
- Session restore after application restart remains deferred.
- Multiple windows and split panes remain deferred.
- MCP terminal input, terminal scrollback access, and profile mutation remain
  deferred pending a separate trust and authorization decision.
- Port forwarding, file transfer, anti-idle behavior, and TMUX-aware behavior
  remain deferred to later phases.
