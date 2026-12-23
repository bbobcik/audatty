package cz.auderis.audatty.ssh.hostkey;

import lombok.extern.slf4j.Slf4j;
import org.apache.sshd.common.config.keys.OpenSshCertificate;

import java.io.IOException;
import java.security.PublicKey;
import java.time.Clock;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

/**
 * Provides host key policy behavior for host-key verification code.
 */

@Slf4j
public final class HostKeyPolicy {

    private final KnownHostsStore knownHostsStore;
    private final HostKeyPrompt prompt;
    private final HostCertificateVerifier certificates;

    public HostKeyPolicy(KnownHostsStore knownHostsStore, HostKeyPrompt prompt) {
        this(knownHostsStore, prompt, List.of());
    }

    /** Opts in to explicit CA bindings; this never imports or updates trust data. */
    public HostKeyPolicy(KnownHostsStore knownHostsStore, HostKeyPrompt prompt,
                         Collection<HostCertificateAuthority> authorities) {
        this(knownHostsStore, prompt, authorities, Clock.systemUTC());
    }

    HostKeyPolicy(KnownHostsStore knownHostsStore, HostKeyPrompt prompt,
                  Collection<HostCertificateAuthority> authorities, Clock clock) {
        this.knownHostsStore = knownHostsStore;
        this.prompt = prompt;
        this.certificates = new HostCertificateVerifier(authorities, clock);
    }

    public HostKeyVerificationResult verify(String host, int port, PublicKey key) throws IOException {
        return verify(host, port, key, true);
    }

    /** Checks configured trust without prompting; the status distinguishes raw pins from explicit CA trust. */
    public HostKeyVerificationResult verifyKnownHost(String host, int port, PublicKey key) throws IOException {
        return verify(host, port, key, false);
    }

    /**
     * Accepts only the key that a session has already verified, for a new login on any port.
     * It neither reads nor stores pins, so a changed port does not create trust.
     */
    public HostKeyVerificationResult verifySessionKey(String host, int port, PublicKey key, String fingerprint)
            throws IOException {
        Objects.requireNonNull(fingerprint);
        if (key instanceof OpenSshCertificate certificate) {
            key = HostCertificateVerifier.snapshot(certificate).getCertPubKey();
        }
        HostKeyIdentity identity;
        try {
            identity = HostKeyIdentity.fromPublicKey(host, port, key);
        } catch (IllegalArgumentException invalid) {
            throw new IOException("Could not decode presented SSH host key or address", invalid);
        }
        if (fingerprint.equals(identity.keyDetails().fingerprint())) {
            return HostKeyVerificationResult.accepted(identity, HostKeyVerificationStatus.SESSION_KEY_MATCH);
        }
        log.warn("SSH host key rejected because it differs from the session host={} port={}", host, port);
        return HostKeyVerificationResult.rejected(identity, HostKeyVerificationStatus.CHANGED_KEY);
    }

    private HostKeyVerificationResult verify(String host, int port, PublicKey key, boolean canPrompt) throws IOException {
        log.trace("Verifying SSH host key host={} port={}", host, port);
        if (key instanceof OpenSshCertificate certificate) {
            key = HostCertificateVerifier.snapshot(certificate);
        }
        HostKeyIdentity identity;
        try {
            identity = HostKeyIdentity.fromPublicKey(host, port,
                    key instanceof OpenSshCertificate certificate ? certificate.getCertPubKey() : key);
        } catch (IllegalArgumentException invalid) {
            throw new IOException("Could not decode presented SSH host key or address", invalid);
        }
        var knownIdentity = knownHostsStore.find(host, port);
        // A certificate can never replace a conflicting direct pin or enter first-use trust.
        if (key instanceof OpenSshCertificate certificate) {
            if (knownIdentity.isPresent() && !knownIdentity.orElseThrow().sameKey(identity)) {
                return HostKeyVerificationResult.rejected(identity, HostKeyVerificationStatus.CHANGED_KEY);
            }
            boolean accepted = certificates.accepts(identity.address(), certificate);
            return new HostKeyVerificationResult(identity, accepted
                    ? HostKeyVerificationStatus.TRUSTED_HOST_CERTIFICATE
                    : HostKeyVerificationStatus.HOST_CERTIFICATE_REJECTED, accepted);
        }
        if (knownIdentity.isEmpty()) {
            log.info("SSH host key is unknown host={} port={} algorithm={}", host, port, identity.algorithm());
            return canPrompt ? handleUnknown(identity)
                    : HostKeyVerificationResult.rejected(identity, HostKeyVerificationStatus.UNKNOWN_REJECTED);
        }
        HostKeyIdentity expected = knownIdentity.orElseThrow();
        if (expected.sameKey(identity)) {
            log.debug("SSH host key accepted host={} port={} status={}", host, port, HostKeyVerificationStatus.KNOWN_MATCH);
            return HostKeyVerificationResult.accepted(identity, HostKeyVerificationStatus.KNOWN_MATCH);
        }
        log.warn("SSH host key rejected because it changed host={} port={} expectedAlgorithm={} actualAlgorithm={}",
                host,
                port,
                expected.algorithm(),
                identity.algorithm());
        if (canPrompt) {
            prompt.reviewChange(expected, identity);
        }
        return HostKeyVerificationResult.rejected(identity, HostKeyVerificationStatus.CHANGED_KEY);
    }

    private HostKeyVerificationResult handleUnknown(HostKeyIdentity identity) throws IOException {
        HostKeyDecision decision = prompt.decide(identity);
        if (decision == HostKeyDecision.TRUST_AND_STORE) {
            knownHostsStore.store(identity);
            log.info("SSH unknown host key trusted and stored host={} algorithm={}", identity.hostAndPort(), identity.algorithm());
            return HostKeyVerificationResult.accepted(identity, HostKeyVerificationStatus.TRUSTED_NEW_KEY);
        }
        log.warn("SSH unknown host key rejected host={} algorithm={}", identity.hostAndPort(), identity.algorithm());
        return HostKeyVerificationResult.rejected(identity, HostKeyVerificationStatus.UNKNOWN_REJECTED);
    }
}
