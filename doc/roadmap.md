# Audatty development roadmap

This roadmap orders work by operator impact and dependencies.
The first release target is a dependable Windows SSH client with a bundled Java runtime.
ADRs remain the source for design decisions within each area.

## 1. Finish the terminal and session baseline

- The ATY-24 dependency changes pin Gradle 9.9.1 and Corusco 1.2.0 and update the SSH and cryptography libraries.
- The ATY-25 work adds terminal-local keyboard handling, scrollback navigation and search, VT parser and host replies, row rings, and bounded SSH input and output delivery.
- Add a repeatable JDK 25 gate for the build, the Windows launcher, and the disposable OpenSSH fixture.
  Require all four OpenSSH cases to execute.
- Exercise normal terminal traffic from Bash, Zsh, Vim, less, htop, and tmux.
  Turn compatibility failures into sanitized replay fixtures and include sustained output, resize, alternate screen, selection, and Windows AltGr.
- Finish attempt ownership and application shutdown.
  Verify that early EOF, close during authentication, reconnect, and stale callbacks leave no live shell or tunnel behind.
  Give queued writes, reads, and diagnostic rendering measurable bounds and qualify EDT latency before optimizing painting.
- Keep atomic settings replacement and define concurrency behavior for multiple instances before expanding the settings model.

## 2. Gate the first preview on operator trust and data integrity

- Make unknown host-key approval verifiable with a SHA-256 fingerprint and SSH key type.
  Default to rejection and provide an explicit review path for a changed key.
- Preserve existing files across failed or cancelled SFTP transfers.
  Test overwrite, no-clobber, retry, and transfer ownership when the dialog closes.
- Pin command-editor and sequence actions to the session shown to the operator, with explicit retargeting.
- Use transient input or credential references for passwords, sensitive entries and MCP tokens.
  Restrict raw capture and address remote echo separately from outgoing redaction.
- Before enabling broader MCP use, validate HTTP request boundaries, bind approvals and expiring control grants to an authenticated client, and apply the shared paste policy.
  Correlate command waits with the submitted operation and show unknown status when markers are absent.

## 3. Make Corusco the default for new Swing workflows

- Establish typed commands, inline validation, scoped bindings, and async checks in a bounded Connect workflow.
  Migrate main-window commands as their owning workflows are extracted.
- Ship a live session inspector as the first distinctive feature.
  Show verified connection facts separately from advisory shell observations, with freshness and provenance for working directory and command outcomes.
  Start with one operator-confirmed action, such as opening SFTP at the suggested directory.
- Use published Corusco artifacts for the normal build.
  Test Audatty as a consumer before later Corusco publication through an opt-in release check.
- Preserve the app facades as the MCP entry points and keep transport, terminal parsing, and persistence outside presentation models.

## 4. Expand SSH and recover configuration in compatible slices

- Centralize trust, authentication, and connection setup behind purpose-scoped shell, SFTP, and probe interfaces.
  Add authenticated transport reuse only where identity, policy, and channel lifetime allow it.
- Add encrypted keys, keyboard-interactive authentication, and agent support before expanding OpenSSH profile coverage.
  Surface unsupported OpenSSH directives and preserve known-host identity when adding jump hosts and richer known-hosts support.
- Keep `codex/aty-23-configuration` as a source of independently reviewable changes.
  Begin with a read-only effective-settings view for local and imported profiles, then migrate one edit group after proving legacy-settings and launch parity.
  Decide separately when existing startup-command values may execute.
- Build tunnel status and lifecycle controls and connection-path visibility on the resulting session model.
  Extend it to operational tags and managed sources once the local configuration workflow is stable.
  Keep native tmux integration in the later phase defined by [ADR 0018](adr/0018-deferred-tmux-roadmap-and-next-wave.md).
