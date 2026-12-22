# ADR 0032: Platform tags

## Status

Accepted

## Date

2026-12-22

## Context

Linux distributions name the same things differently.
The SSH server unit is `ssh` on Debian and `sshd` on the RHEL family, and package managers, log files and certificate folders differ as well.
An operator had to keep one snippet per distribution, or set the same variables by hand on every group of servers.

Tags already reach profiles directly and through groups, apply to imported hosts and carry snippet variables.

## Decision

An ordinary tag can state a platform and optionally the version of its release.
There are no predefined platform tags, because tag labels are unique and a predefined "Debian" tag could collide with an existing one.

`PlatformCatalog` holds the values of each platform, and they are supplied as `platform_` snippet variables.
They rank below saved connection, group and tag values and the `.env` file, and above application values.
The prefix is not reserved, so a server that differs gets its own value under the same name.

A profile has at most one platform, and values of two platforms are never mixed.
Tags are ranked by where they are assigned before their depth in the tag hierarchy.
Ubuntu comes before Debian, and a tag with a version before one without it.
Any other disagreement is reported and supplies nothing, because the stable tag ID that breaks other ties is random.

A version that is missing or unknown to the catalog supplies only the values that every supported release shares.
A guess from the newest release would name a unit or file that an older server does not have.

An unknown platform ID or a malformed version is kept as stored and supplies nothing.

The built-in Service status and Restart service snippets branch on `platform_service_manager` and take the unit from the operator's `service_name`.
They are sent after review and are not offered by the installation wizard.

## Consequences

The platform describes the saved connection.
After `ssh` to another host, or inside a container, it can be wrong, so the operator reviews the complete command before it is sent.

An application value with a `platform_` name now yields to a platform.
An older Audatty version ignores the platform of a tag and drops it when it next saves the settings.

The values are distribution defaults that Audatty maintains with its releases.
