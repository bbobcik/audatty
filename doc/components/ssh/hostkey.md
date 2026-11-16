# SSH Host Key Verification

## Overview

This package decides whether an SSH server identity can be trusted and stores explicit raw-key pins.

## Interface

- [`HostKeyPolicy.verify`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/hostkey/HostKeyPolicy.java) can request a first-use decision, and [`HostKeyPolicy.verifyKnownHost`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/hostkey/HostKeyPolicy.java) checks configured trust without prompting.
- [`HostKeyPrompt`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/hostkey/HostKeyPrompt.java) supplies the first-use decision and can show a changed key for review.
- [`KnownHostsStore`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/hostkey/KnownHostsStore.java) provides pin lookup, listing, and storage, with [`FileKnownHostsStore`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/hostkey/FileKnownHostsStore.java) supplying the local file implementation.
- [`HostKeyIdentity.keyDetails`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/hostkey/HostKeyIdentity.java) returns the SSH key type and SHA-256 fingerprint, and [`HostCertificateAuthority`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/hostkey/HostCertificateAuthority.java) describes explicit trust for a certificate authority, endpoint, and principal.
- [`HostKeyVerificationResult`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/hostkey/HostKeyVerificationResult.java) reports the presented identity, verification status, and acceptance.

## Invariants

- [`HostKeyAddress`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/hostkey/HostKeyAddress.java) normalizes the host and includes the port in the identity used for pin lookup.
- [`HostKeyPolicy.verify`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/hostkey/HostKeyPolicy.java) rejects a raw key that differs from an existing pin even after showing it for review.
- [`HostCertificateVerifier.accepts`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/hostkey/HostCertificateVerifier.java) requires an explicit endpoint binding, a valid host certificate for the bound principal, and a matching signature from the trusted authority.
- [`HostKeyPolicy.verify`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/hostkey/HostKeyPolicy.java) checks a certificate against any existing raw-key pin before applying certificate trust.

## Side Effects

- [`FileKnownHostsStore.store`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/hostkey/FileKnownHostsStore.java) locks and atomically replaces the profile pin file when adding a pin.
- [`HostKeyPolicy.handleUnknown`](../../../ssh/src/main/java/cz/auderis/audatty/ssh/hostkey/HostKeyPolicy.java) invokes the first-use prompt and persists the presented key after a trust-and-store decision.

## Verification

From the repository root, run `bash ./gradlew :ssh:test` on Linux or macOS, or `./gradlew.bat :ssh:test` on Windows.
