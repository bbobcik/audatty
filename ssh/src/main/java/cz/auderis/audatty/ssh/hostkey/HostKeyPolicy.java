package cz.auderis.audatty.ssh.hostkey;

import java.io.IOException;
import java.security.PublicKey;
import java.util.Optional;

public final class HostKeyPolicy {

    private final KnownHostsStore knownHostsStore;
    private final HostKeyPrompt prompt;

    public HostKeyPolicy(KnownHostsStore knownHostsStore, HostKeyPrompt prompt) {
        this.knownHostsStore = knownHostsStore;
        this.prompt = prompt;
    }

    public HostKeyVerificationResult verify(String host, int port, PublicKey key) throws IOException {
        HostKeyIdentity identity = HostKeyIdentity.fromPublicKey(host, port, key);
        Optional<HostKeyIdentity> knownIdentity = knownHostsStore.find(host, port);
        if (knownIdentity.isEmpty()) {
            return handleUnknown(identity);
        }
        HostKeyIdentity expected = knownIdentity.orElseThrow();
        if (expected.algorithm().equals(identity.algorithm()) && expected.encodedKey().equals(identity.encodedKey())) {
            return HostKeyVerificationResult.accepted(identity, HostKeyVerificationStatus.KNOWN_MATCH);
        }
        return HostKeyVerificationResult.rejected(identity, HostKeyVerificationStatus.CHANGED_KEY);
    }

    private HostKeyVerificationResult handleUnknown(HostKeyIdentity identity) throws IOException {
        HostKeyDecision decision = prompt.decide(identity);
        if (decision == HostKeyDecision.TRUST_AND_STORE) {
            knownHostsStore.store(identity);
            return HostKeyVerificationResult.accepted(identity, HostKeyVerificationStatus.TRUSTED_NEW_KEY);
        }
        return HostKeyVerificationResult.rejected(identity, HostKeyVerificationStatus.UNKNOWN_REJECTED);
    }
}
