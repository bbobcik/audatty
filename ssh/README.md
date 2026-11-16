# SSH Transport Module

## Overview

This module provides Apache MINA SSHD transport for shell sessions, forwarding, SFTP, host verification, and no-PTY probes.

## Package Contracts

- [SSH transport](../doc/components/ssh/README.md) covers shell sessions, SFTP, host-key verification, and probes.

## Interface

- [`SshShellSessionConnector`](./src/main/java/cz/auderis/audatty/ssh/SshShellSessionConnector.java) opens interactive shells and returns caller-owned session handles.
- [`SftpTransferService`](./src/main/java/cz/auderis/audatty/ssh/SftpTransferService.java) provides directory browsing and independent file transfers.
- [`SshProbeExecutor`](./src/main/java/cz/auderis/audatty/ssh/probe/SshProbeExecutor.java) runs diagnostic commands through an exec channel.

## Invariants

- [`SshConnectionBinding`](./src/main/java/cz/auderis/audatty/ssh/SshConnectionBinding.java) requires an accepted host key.
- [`SftpTransferService`](./src/main/java/cz/auderis/audatty/ssh/SftpTransferService.java) owns transfer connections separately from shell sessions.
- The module uses terminal types through the [`:terminal:core` dependency](./build.gradle).

## Side Effects

- [`ApacheMinaSshShellSessionConnector`](./src/main/java/cz/auderis/audatty/ssh/ApacheMinaSshShellSessionConnector.java) opens authenticated SSH sessions and can establish forwarding.
- [`ApacheMinaSftpTransferService`](./src/main/java/cz/auderis/audatty/ssh/ApacheMinaSftpTransferService.java) reads and writes local and remote files during transfers.
- [`FileKnownHostsStore`](./src/main/java/cz/auderis/audatty/ssh/hostkey/FileKnownHostsStore.java) persists explicit host-key pins.

## Verification

From the repository root, run `bash ./gradlew :ssh:test` on Linux or macOS, or `./gradlew.bat :ssh:test` on Windows.
