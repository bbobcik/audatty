package cz.auderis.audatty.ssh.hostkey;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides host key policy test behavior for host-key verification code.
 */

class HostKeyPolicyTest {

    @TempDir
    Path tempDir;

    @Test
    void shouldAcceptKnownMatchingHostKey() throws Exception {
        // Given
        FileKnownHostsStore store = store();
        FakePublicKey key = new FakePublicKey("ssh-rsa", new byte[] { 1, 2, 3 });
        store.store(HostKeyIdentity.fromPublicKey("example.test", 22, key));
        HostKeyPolicy policy = new HostKeyPolicy(store, identity -> HostKeyDecision.REJECT);

        // When
        HostKeyVerificationResult result = policy.verify("example.test", 22, key);

        // Then
        assertThat(result.accepted()).isTrue();
        assertThat(result.status()).isEqualTo(HostKeyVerificationStatus.KNOWN_MATCH);
    }

    private FileKnownHostsStore store() {
        return new FileKnownHostsStore(tempDir.resolve("known_hosts"));
    }

    /**
     * Coordinates the should store trusted unknown host key helper behavior for the surrounding workflow.
     */
    @Test
    void shouldStoreTrustedUnknownHostKey() throws Exception {
        // Given
        FileKnownHostsStore store = store();
        FakePublicKey key = new FakePublicKey("ssh-ed25519", new byte[] { 9, 8, 7 });
        HostKeyPolicy policy = new HostKeyPolicy(store, identity -> HostKeyDecision.TRUST_AND_STORE);

        // When
        HostKeyVerificationResult result = policy.verify("new.example", 2222, key);

        // Then
        assertThat(result.accepted()).isTrue();
        assertThat(result.status()).isEqualTo(HostKeyVerificationStatus.TRUSTED_NEW_KEY);
        assertThat(store.find("new.example", 2222)).hasValue(HostKeyIdentity.fromPublicKey("new.example", 2222, key));
    }

    /**
     * Coordinates the should reject unknown host key when prompt rejects helper behavior for the surrounding workflow.
     */
    @Test
    void shouldRejectUnknownHostKeyWhenPromptRejects() throws Exception {
        // Given
        FileKnownHostsStore store = store();
        HostKeyPolicy policy = new HostKeyPolicy(store, identity -> HostKeyDecision.REJECT);

        // When
        HostKeyVerificationResult result = policy.verify("new.example", 22, new FakePublicKey("ssh-rsa", new byte[] { 1 }));

        // Then
        assertThat(result.accepted()).isFalse();
        assertThat(result.status()).isEqualTo(HostKeyVerificationStatus.UNKNOWN_REJECTED);
        assertThat(store.find("new.example", 22)).isEmpty();
    }

    /**
     * Coordinates the should reject changed host key helper behavior for the surrounding workflow.
     */
    @Test
    void shouldRejectChangedHostKey() throws Exception {
        // Given
        FileKnownHostsStore store = store();
        store.store(HostKeyIdentity.fromPublicKey("example.test", 22, new FakePublicKey("ssh-rsa", new byte[] { 1 })));
        HostKeyPolicy policy = new HostKeyPolicy(store, identity -> HostKeyDecision.TRUST_AND_STORE);

        // When
        HostKeyVerificationResult result = policy.verify("example.test", 22, new FakePublicKey("ssh-rsa", new byte[] { 2 }));

        // Then
        assertThat(result.accepted()).isFalse();
        assertThat(result.status()).isEqualTo(HostKeyVerificationStatus.CHANGED_KEY);
    }
}
