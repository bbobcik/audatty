# ADR 0019: Modular Configuration Sources And Tabs

## Status

Accepted

## Date

2026-05-30

## Context

ADR 0005 defined the Phase 3 connection manager as one root group with nested groups, saved servers, and runtime active
sessions.
That model is still useful for Audatty-owned configuration, but it is too narrow for externally-owned server
definitions.
Users should be able to browse servers from sources such as `~/.ssh/config` without copying those definitions into
Audatty first.
Configuration UI also grew as hand-built panels in `MainWindowFactory` and `PreferencesDialog`.
That makes it hard to reuse the same settings groups in modal application preferences and modeless group or server
panels.

## Decision

Audatty configuration is a source-aware hierarchy.
The singleton application root owns global settings and source declarations.
Each source contributes one or more group roots.
Internal groups are Audatty-owned and remain fully persisted in Audatty settings.
Virtual groups are externally-owned and may expose read-only server connection fields with Audatty-owned overlays.

Persisted settings use a versioned `configurationTree`.
The old `rootGroup` JSON shape remains readable for migration.
After load and save, Audatty writes the new `configurationTree` shape rather than the legacy `rootGroup` property.
The legacy Java accessor `ApplicationSettings.rootGroup()` remains available as the internal source root while
application code is migrated.

The first virtual source is OpenSSH client configuration from `~/.ssh/config`.
Supported `Host` entries become virtual saved-server nodes.
OpenSSH-owned fields such as host, port, user, and identity file are read-only in Audatty.
Audatty may persist overlays for presentation, terminal preferences, MCP access preset, keepalive, anti-idle, and
forwarding settings when those settings groups allow virtual-server scope.
An operator can copy one OpenSSH or current file-inventory entry into a chosen Audatty-owned group.
The copy uses a new profile identity and starts with MCP access off.

Runtime active sessions remain non-persisted children under server nodes.
They are configuration targets for runtime-only session settings, not persisted configuration nodes.

Settings groups declare their applicability through scopes.
Initial scopes are application, internal group, virtual group, internal server, virtual server, and session.
Tabs are dependency-injected modular contributions rather than lists hand-built by individual dialogs.
Each tab contribution carries a stable id, title, ordering key, settings groups, and scope applicability.
Parent dialogs and modeless panels provide the target-specific data model used by the contribution to create Swing
content.
Each tab declares the settings groups it contains, and all groups in one tab must have identical scope.
The tab assembler validates this rule before creating Swing components.
The containing dialog or modeless panel owns central Save and Revert actions for configuration drafts.
The Input Sequences catalog saves each entry from its tab so the catalog and vault can complete their own coordinated update.
Tab models expose pending edits through save and revert operations so a tab set can be committed or discarded as one
unit.

## Consequences

ADR 0005 remains valid for Audatty-owned internal groups and saved servers.
It no longer implies that the connection manager has only one top-level group source.
Stabilization and future configuration work can add more virtual sources without changing terminal or SSH transport
boundaries.
The Swing UI can add, remove, or reorder reusable tabs through dependency injection while preserving the current modal
application dialog and modeless tree-selection panels.

The OpenSSH source does not bypass host-key verification or authentication policy.
Parsed SSH config values feed the same connection profile path used by ordinary saved servers.
Unsupported SSH config directives are not executed by Audatty.
They may be surfaced as read-only metadata or ignored until a later compatibility review.

## Validation

Automated tests cover legacy `rootGroup` migration, new `configurationTree` serialization, virtual overlays, OpenSSH
config parsing, settings scope predicates, and tab assembler validation.
Manual validation should cover ordinary internal saved-server editing and browsing a disposable `~/.ssh/config` entry as
a virtual server.
