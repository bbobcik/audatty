# ADR 0033: Lockout safety net

## Status

Accepted

## Date

2026-12-23

## Context

A wrong change of the SSH server or firewall configuration can lock the operator out of a server.
The open session often survives the change, so the mistake shows only at the next login.
A rollback that depends on that session, or on Audatty, fails in the cases that matter.

## Decision

The server owns the countdown and the state.
Audatty sends one arm command through the operator's terminal, with the operator's `sudo` or `doas`, and stores nothing.
The scripts run as root and travel inside the command, so nothing has to be installed beforehand.

The runner counts on the server uptime and stores the end once.
It is a transient `systemd-run` service with `Restart=on-failure`, because a background process of the session dies with its unit.
On OpenRC it is started with `setsid`, and it leaves the control group of the SSH service.

The confirmation and the restore compete for one file in `link`, a folder that the login account owns.
Both claim it by an atomic rename from `pending`, so exactly one of them takes effect.
Confirming therefore needs no root rights and no second password prompt.

The root runner reads no content from `link`, follows no links there and renames with `mv -T`.
Results are written only to `status`, in a folder that only root can change.
When the link folder is in an unexpected state at the deadline, the runner restores.

Only a new SSH login counts as a confirmation, because only that proves that the operator can still get in.
The operator then selects **Keep Change**, and nothing is kept automatically.

A new login accepts only the host key that the session has verified, on any port.
It reads and stores no pins, so a changed SSH port can be confirmed without creating trust for that port.
A session over a reviewed route opens the route again for each login, and every bastion must match its saved pin.
The changed port applies to the destination only, and no hop credential is kept between logins.
An answer of the server is used only when it has exactly the expected form, and otherwise the state is unknown.

## Consequences

The scripts must work with the basic tools of Debian, the RHEL family, SUSE, Arch, Fedora and Alpine.
They contain no single quote, no backslash and no tab character, so that Bash, Zsh and fish pass them unchanged.

A server restart during the countdown ends it without a restore, and Audatty reports it as interrupted.
An account that can already change its own login folder can also keep a change, which gives it nothing new.
There is no MCP access.
