# ADR 0008: Sensitive Password Entry

## Status

Accepted

[ADR 0024](0024-transient-credentials-and-settings-migration.md) supersedes the JSON-backed sensitive entry decision.

## Date

2026-05-28

## Context

The wishlist calls for dialog-based sensitive text entry, show toggles, stored passwords, and safe handling when
sensitive data is sent to a server.
The current saved-server connection flow already asks for a password when password authentication is selected.
That prompt is a bare password field and does not provide a show toggle.
The ad hoc connection flow embeds the password field directly in the connection settings dialog.

Stored passwords have a materially different security profile from transient password prompts.
Implementing stored passwords safely requires an operating-system credential store or another explicit secret-storage
decision.
Audatty-managed JSON must continue not to persist passwords or private-key passphrases.

## Decision

Add a reusable sensitive text dialog for transient password entry.
The dialog uses a password field, a show toggle, and explicit OK and Cancel handling.
The dialog returns a character array and does not persist the entered value.
The saved-server password prompt and ad hoc password authentication flow use this dialog.

Stored operating-system-backed credentials are deferred to a later ADR.
Manual sensitive text entries may be stored in Audatty settings JSON for users who explicitly choose that workflow.
The UI must not imply that JSON-backed entries are protected by an operating-system credential vault.

## Feature List

- Add a reusable sensitive text dialog in the Swing application module.
- Use the dialog when connecting to a saved server with password authentication.
- Use the dialog when connecting through the ad hoc connection flow with password authentication.
- Add a show-password toggle.
- Keep entered password text out of logs.
- Keep entered password text out of Audatty-managed JSON settings.
- Preserve current public-key authentication behavior.
- Document transient password behavior and the deferred stored-password decision.

## Out Of Scope

- Operating-system credential-vault integration.
- Private-key passphrase storage.
- Operating-system credential-store integration.
- Password reuse across sessions.
- Context-sensitive password preselection.
- Special terminal-input redaction for password text typed into an already connected remote terminal.

## Subphases

### Phase 5A: Transient Sensitive Entry

**Completed.** Commit `e8dca91` added the reusable transient entry UI and authentication prompt integration.

Implement the reusable dialog and route existing password authentication prompts through it.
Keep all password values transient.
This phase should land as one commit.

### Phase 5B: JSON-Backed Sensitive Entry List

**Superseded.** [ADR 0024](0024-transient-credentials-and-settings-migration.md) replaces the plain JSON storage design with transient credentials and the protected sensitive-text vault.

Add a small stored-entry list to the Send Sensitive Text dialog.
The entries are persisted in Audatty settings JSON and are therefore convenient but not vault-protected.
Sending an entry uses the same redacted sensitive-input boundary as manually typed sensitive text.

### Phase 5C: Credential Storage Design

**Storage policy completed.** [ADR 0024](0024-transient-credentials-and-settings-migration.md) defines credential migration and the protected sensitive-text vault.

Prepare a later ADR before adding stored passwords.
The ADR must define the credential-store backend, credential lookup key, UI save/delete controls, migration behavior,
and failure behavior.

### Phase 5D: Sensitive Terminal Input Boundary

**Completed.** [ADR 0015](0015-sensitive-input-health-and-probes.md#phase-101-sensitive-terminal-input-boundary) defines the boundary and records its implementation.

Prepare a later ADR before adding special handling for sensitive text sent to an already connected terminal.
That ADR must define how sensitive input is delimited so logs, captures, dumps, MCP output, and future automation traces
can exclude it.

## Implementation Notes

The dialog belongs in the application module because it is Swing UI.
It should not depend on SSH transport classes.
Connection flows should convert the returned character array to `SshAuthentication.Password`.

The show toggle changes only field presentation.
It must not copy the password into a regular text field or label.

## Validation Plan

Automated tests should cover:

- `SshAuthentication.Password` continues to clone supplied and returned password arrays.
- Password reconnect remains disabled because transient passwords are not retained.
- Saved-server JSON and application settings continue not to include password fields.

Manual validation should cover:

- Ad hoc password authentication prompts in a separate sensitive text dialog.
- Saved-server password authentication prompts in the same sensitive text dialog.
- The show toggle reveals and hides the password in place.
- Canceling the sensitive text dialog cancels connection startup.
- Public-key authentication does not show a password prompt.

## Consequences

This improves password-entry ergonomics without introducing password persistence.
It keeps the implementation compatible with the existing rule that Audatty-managed settings do not store secrets.
Credential storage and sensitive terminal-input delimiting remain deferred because each needs a separate security
decision.
