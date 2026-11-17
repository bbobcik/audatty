# SSH Transport

## Overview

This package owns the Apache MINA SSHD client lifecycle for shells, forwarding, SFTP, diagnostic probes, and key verification.
It gives the application transport handles and events for its own session orchestration.

## Interface

- [`SshShellSessionConnector`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/SshShellSessionConnector.java) opens a shell and hands back a [`SshShellSession`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/SshShellSession.java) for writes, resizing, and closure.
- [`SshShellSessionListener`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/SshShellSessionListener.java) receives [`SshShellSessionEvent`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/SshShellSessionEvent.java) values from the connector.
- [`SshConnectionParameters`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/SshConnectionParameters.java) supplies the destination, runtime [`SshAuthentication`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/SshAuthentication.java), optional [`SshReviewedRoute`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/SshReviewedRoute.java), keepalive policy, and forwarding rules.
- [`SshConnectionBinding`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/SshConnectionBinding.java) carries verified peer evidence for an authenticated attempt.
- [`SshConnectionPurpose`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/SshConnectionPurpose.java) identifies the operation in authentication prompts and connection bindings.
- [`SftpTransferService`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/SftpTransferService.java) lists remote entries and starts uploads or downloads that return a cancellable [`SftpTransferHandle`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/SftpTransferHandle.java).
- [`ApacheMinaSshConnectionSetup.openForwarding`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/ApacheMinaSshConnectionSetup.java) opens named forwarding and returns the lease that owns it.
- [`SshPrivateKeyValidator`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/SshPrivateKeyValidator.java) validates local key files, and [`SshKeyEnrollmentService`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/SshKeyEnrollmentService.java) selects or creates keys and coordinates enrollment and verification.
- [Host key verification](./hostkey.md) provides trust decisions and pin storage.
- [SSH probes](./probe.md) provides no-PTY diagnostics.
- [Forwarding registry](../../../ssh/src/main/java/cz/auderis/audatty/ssh/SshForwardingRegistry.java) owns per-transport runtime toggles and publishes listener snapshots.
- [Sudo companion](../../../ssh/src/main/java/cz/auderis/audatty/ssh/SshSudoCompanion.java) creates a bounded no-PTY request channel on the verified shell transport.

## Invariants

- [`SshShellSessionConnector.connect`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/SshShellSessionConnector.java) requires an independent output producer, EOF or failure after preceding output, and resource cleanup on failed connection.
- [`ApacheMinaSshConnectionSetup.authenticate`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/ApacheMinaSshConnectionSetup.java) requires an accepted host key to construct a connection binding.
- [`ApacheMinaSshConnectionSetup.authenticateRoute`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/ApacheMinaSshConnectionSetup.java) checks approval and the saved host fingerprint on each reviewed hop before authenticating it.
- [`SftpTransferService`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/SftpTransferService.java) keeps the transfer lifecycle separate from the interactive shell lifecycle.
- [`SftpTransferEngine.download`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/SftpTransferEngine.java) validates the local destination, stages data, and closes both streams and the remote connection before publishing the result.
- [`MinaSftpFileEntry`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/MinaSftpFileEntry.java) converts remote metadata with the available account, and [`SftpContentFingerprint`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/SftpContentFingerprint.java) shares bounded comparison reads and digests between planning and execution.

## Side Effects

- [`ApacheMinaSshShellSessionConnector.connect`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/ApacheMinaSshShellSessionConnector.java) opens an SSH transport and PTY, starts enabled forwarding rules, and publishes shell events.
- [`ApacheMinaSftpTransferService`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/ApacheMinaSftpTransferService.java) opens SFTP connections and moves bytes between local and remote files.
- [`SshKeyEnrollmentService.enroll`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/SshKeyEnrollmentService.java) can ask a caller-supplied transactional backend to install the reviewed public key, then verifies it with a fresh login.

## Verification

From the repository root, run `bash ./gradlew :ssh:test` on Linux or macOS, or `./gradlew.bat :ssh:test` on Windows.
