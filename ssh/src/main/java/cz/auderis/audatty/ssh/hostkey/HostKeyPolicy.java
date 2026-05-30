package cz.auderis.audatty.ssh.hostkey;

import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.security.PublicKey;
import java.util.Optional;

/**
 * Provides host key policy behavior for host-key verification code.
 */

@Slf4j
public final class HostKeyPolicy {

    private final KnownHostsStore knownHostsStore;
    private final HostKeyPrompt prompt;

    public HostKeyPolicy(KnownHostsStore knownHostsStore, HostKeyPrompt prompt) {
        this.knownHostsStore = knownHostsStore;
        this.prompt = prompt;
    }

    /**
     * Handles the verify operation.
     */
    public HostKeyVerificationResult verify(String host, int port, PublicKey key) throws IOException {
        log.trace("Verifying SSH host key host={} port={}", host, port);
        HostKeyIdentity identity = HostKeyIdentity.fromPublicKey(host, port, key);
        Optional<HostKeyIdentity> knownIdentity = knownHostsStore.find(host, port);
        if (knownIdentity.isEmpty()) {
            log.info("SSH host key is unknown host={} port={} algorithm={}", host, port, identity.algorithm());
            return handleUnknown(identity);
        }
        HostKeyIdentity expected = knownIdentity.orElseThrow();
        if (expected.algorithm()
                    .equals(identity.algorithm()) && expected.encodedKey()
                                                             .equals(identity.encodedKey())) {
            log.debug("SSH host key accepted host={} port={} status={}", host, port, HostKeyVerificationStatus.KNOWN_MATCH);
            return HostKeyVerificationResult.accepted(identity, HostKeyVerificationStatus.KNOWN_MATCH);
        }
        log.warn("SSH host key rejected because it changed host={} port={} expectedAlgorithm={} actualAlgorithm={}",
                host,
                port,
                expected.algorithm(),
                identity.algorithm());
        return HostKeyVerificationResult.rejected(identity, HostKeyVerificationStatus.CHANGED_KEY);
    }

    /**
     * Handles the handle unknown event for the current state.
     */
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
