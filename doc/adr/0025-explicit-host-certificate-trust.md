# ADR 0025: Explicit host certificate trust checkpoint

## Status

Accepted as a bounded P22a transport API checkpoint.
The desktop remains on its existing raw-key trust policy.

## Decision

Keep certificate validation separate from raw-key persistence and first-use decisions.
An optional `HostKeyPolicy` constructor accepts immutable `HostCertificateAuthority` bindings.
Each binding identifies one canonical host and port, one exact case-sensitive certificate principal, one raw CA public key, and an explicit set of revoked certificate serials.
Duplicate endpoint bindings fail construction instead of silently overriding an earlier CA or revocation set.
Pattern, hashed, negated and multi-host bindings are unsupported.
Removing a binding revokes that CA for that endpoint on subsequent policies; changing bindings requires explicit policy reconstruction.
Revoked serials use the complete unsigned SSH 64-bit representation in Java `long` values and apply to that binding's CA.

Default construction supplies no CA bindings and rejects every presented host certificate.
Certificates never reach a first-use prompt and never create, replace or remove raw-key pins.
An existing different raw-key pin always rejects the certificate, even if its CA is trusted.
A matching raw pin still requires a valid certificate and an explicit CA binding.
An accepted certificate returns `TRUSTED_HOST_CERTIFICATE` and the certified host key's ordinary fingerprint for connection evidence.
Unaccepted certificates return `HOST_CERTIFICATE_REJECTED`, except a conflicting raw pin returns `CHANGED_KEY`.
Malformed certificates fail closed without including peer-supplied certificate contents in the application diagnostic.

The certificate must have host type, a currently valid interval, no critical options, a nonempty principal list containing the configured exact principal, and no wildcard principal.
The endpoint binding is checked independently from principals; trust for one peer or port cannot authorize another.
CA equality and the certificate signature are checked before acceptance.
Supported signature families are Ed25519, RSA with SHA-256 or SHA-512, and ECDSA on the NIST P-256, P-384 or P-521 curves, when the configured MINA provider supports them.
SHA-1 RSA and DSA CA signatures are rejected.
The policy snapshots and reparses the certificate fields before checking them, binding the verified signature to those fields even for a mutable certificate object supplied through the transport API.
Dates use the OpenSSH unsigned interval rule: inclusive valid-after, exclusive valid-before.

The transport explicitly enables MINA's abort-on-invalid-certificate behavior and disables empty certificate principals for every connection, including clients from a customized factory.
An invalid certificate therefore cannot be downgraded to a raw key and offered for first-use trust.
MINA also verifies the key-exchange signature with the certified host key, proving possession of the host private key.
Existing reviewed-route and key-enrollment gates continue to require `KNOWN_MATCH`; this checkpoint does not replace their raw-pin evidence with CA trust.

## Dependency evidence

The repository pins Apache MINA SSHD 2.20.1 in `gradle/libs.versions.toml`.
The matching `sshd-core` source artifact's `DHGClient.next` and `verifyCertificate` validate negotiated certificate type, validity, CA signature, connection-host principal, unknown critical options, and key-exchange proof.
MINA's principal matcher accepts wildcard patterns, so Audatty applies its stricter explicit principal rule in addition.
The matching `sshd-common` source artifact's `OpenSshCertificate.isValidAt` uses unsigned epoch comparisons, and `Buffer.putRawPublicKey` plus `OpenSSHCertPublicKeyParser` reconstruct signed certificate fields.
See the [upstream 2.20.1 DHGClient source](https://github.com/apache/mina-sshd/blob/sshd-2.20.1/sshd-core/src/main/java/org/apache/sshd/client/kex/DHGClient.java).

## Validation

`SshHostCertificateTest` negotiates real RSA signed host certificates and authenticates a selected fixture user key against an in-process MINA server bound only to loopback.
Its fifteen cases include trusted and matching-pin success, and untrusted CA, wrong principal, wrong port, other peer, expired, not-yet-valid, revoked serial, conflicting pin, default policy, wildcard principal, empty principals, corrupt signature, and unknown critical option rejection.
Every rejected case asserts that user authentication was never attempted.
Every case asserts that the disposable pin store is unchanged, and any first-use prompt fails the test.
The fixture deliberately supplies permissive MINA certificate flags in its client factory to prove that the transport restores its mandatory settings.
Successful results must report certificate trust, so a raw-key fallback cannot satisfy the fixture.

`HostCertificatePolicyTest` uses a fixed clock for validity boundaries, unsigned infinity and serial revocation, and checks RSA, Ed25519 and ECDSA CA signatures.
It also rejects changed signed fields, invalid binding patterns, and multiple bindings for one canonical endpoint.
The existing raw-pin policy and full SSH module tests remain regression gates.

## Remaining P22a work and rollback

This is not completion of P22a.
Desktop CA management, imported OpenSSH `@cert-authority` and `@revoked` records, KRL parsing, online revocation discovery, authenticated raw-key replacement, CA rollover and route-specific CA review remain unimplemented.
No automatic certificate-to-pin migration or replacement protocol is introduced.
No production trust data is changed.
Rollback consists of constructing `HostKeyPolicy` without CA bindings; all existing raw-key pins remain intact.
