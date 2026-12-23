package cz.auderis.audatty.ssh.hostkey;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static cz.auderis.audatty.ssh.hostkey.FileKnownHostsStoreTest.ED25519_KEY;
import static cz.auderis.audatty.ssh.hostkey.FileKnownHostsStoreTest.OTHER_ED25519_KEY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIOException;

class HostKeyPolicyTest {

    private static final String ED25519_FINGERPRINT = "SHA256:bbXpuKG6zhzdmnxq256TlqzFBzRl2f6OOg722cYNbU8";

    @TempDir
    Path tempDir;

    @ParameterizedTest
    @ValueSource(strings = {"192.0.2.1", "2001:db8::1"})
    void promptsOnceAndOnlyAcceptsAnExplicitlyStoredPin(String host) throws Exception {
        var expected = key(ED25519_KEY);
        AtomicReference<HostKeyIdentity> offered = new AtomicReference<>();
        var first = new HostKeyPolicy(store(), identity -> {
            offered.set(identity);
            return HostKeyDecision.TRUST_AND_STORE;
        });

        assertThat(first.verify(host, 22, expected))
                .extracting(HostKeyVerificationResult::accepted, HostKeyVerificationResult::status)
                .containsExactly(true, HostKeyVerificationStatus.TRUSTED_NEW_KEY);
        assertThat(offered.get().keyDetails()).isEqualTo(new HostKeyIdentity.KeyDetails("ssh-ed25519", ED25519_FINGERPRINT));

        var next = new HostKeyPolicy(store(), identity -> {
            throw new AssertionError("Matching pins never prompt");
        });
        assertThat(next.verify(host, 22, expected))
                .extracting(HostKeyVerificationResult::accepted, HostKeyVerificationResult::status)
                .containsExactly(true, HostKeyVerificationStatus.KNOWN_MATCH);
    }

    @Test
    void keepsNoPinWhenFirstUseIsCancelled() throws Exception {
        var policy = new HostKeyPolicy(store(), identity -> HostKeyDecision.REJECT);

        assertThat(policy.verify("new.example", 22, key(ED25519_KEY)))
                .extracting(HostKeyVerificationResult::accepted, HostKeyVerificationResult::status)
                .containsExactly(false, HostKeyVerificationStatus.UNKNOWN_REJECTED);
        assertThat(store().find("new.example", 22)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"192.0.2.1", "2001:db8::1"})
    void showsChangedIdentityAndKeepsOriginalPin(String host) throws Exception {
        var saved = HostKeyIdentity.fromPublicKey(host, 22, key(ED25519_KEY));
        var replacement = key(OTHER_ED25519_KEY);
        var presented = HostKeyIdentity.fromPublicKey(host, 22, replacement);
        store().store(saved);
        var shown = new AtomicReference<HostKeyIdentity>();
        var policy = new HostKeyPolicy(store(), new HostKeyPrompt() {
            @Override
            public HostKeyDecision decide(HostKeyIdentity identity) {
                throw new AssertionError("Changed keys never offer first-use trust");
            }

            @Override
            public void reviewChange(HostKeyIdentity savedIdentity, HostKeyIdentity presentedIdentity) {
                assertThat(savedIdentity).isEqualTo(saved);
                shown.set(presentedIdentity);
            }
        });

        assertThat(policy.verify(host, 22, replacement))
                .extracting(HostKeyVerificationResult::accepted, HostKeyVerificationResult::status)
                .containsExactly(false, HostKeyVerificationStatus.CHANGED_KEY);
        assertThat(shown.get()).isEqualTo(presented);
        assertThat(store().find(host, 22)).hasValue(saved);
    }

    @ParameterizedTest
    @ValueSource(strings = {"192.0.2.1", "2001:db8::1"})
    void staleFirstUseApprovalCannotReplaceAnInterveningPin(String host) throws Exception {
        var saved = HostKeyIdentity.fromPublicKey(host, 22, key(ED25519_KEY));
        store().store(HostKeyIdentity.fromPublicKey("unaffected.test", 22, key(ED25519_KEY)));
        var policy = new HostKeyPolicy(store(), identity -> {
            try {
                store().store(saved);
            } catch (java.io.IOException exception) {
                throw new AssertionError(exception);
            }
            return HostKeyDecision.TRUST_AND_STORE;
        });
        var replacement = key(OTHER_ED25519_KEY);

        assertThatIOException().isThrownBy(() -> policy.verify(host, 22, replacement));
        assertThat(store().find(host, 22)).hasValue(saved);
        assertThat(store().find("unaffected.test", 22)).isPresent();
    }

    @Test
    void refusesToTrustWhenThePinCannotBePersisted() throws Exception {
        var policy = new HostKeyPolicy(store(), identity -> {
            try {
                Files.createDirectory(tempDir.resolve("known_hosts.lock"));
            } catch (java.io.IOException exception) {
                throw new AssertionError(exception);
            }
            return HostKeyDecision.TRUST_AND_STORE;
        });
        var offered = key(ED25519_KEY);

        assertThatIOException().isThrownBy(() -> policy.verify("new.test", 22, offered));
        assertThat(store().find("new.test", 22)).isEmpty();
    }

    @Test
    void unreadableTrustStateNeverOffersFirstUseTrust() throws Exception {
        Files.writeString(tempDir.resolve("known_hosts"), "invalid row");
        var policy = new HostKeyPolicy(store(), identity -> {
            throw new AssertionError("Unreadable trust state never prompts");
        });
        var offered = key(ED25519_KEY);

        assertThatIOException().isThrownBy(() -> policy.verify("new.test", 22, offered));
    }

    private FileKnownHostsStore store() {
        return new FileKnownHostsStore(tempDir.resolve("known_hosts"));
    }

    /** A new login of a running session trusts only that session's key, whatever the pins say for the port. */
    @ParameterizedTest
    @CsvSource(textBlock = """
            # port, pinned key, presented key, accepted
            22,     NONE,       SESSION,       true
            2222,   NONE,       SESSION,       true
            2222,   NONE,       OTHER,         false
            22,     SESSION,    OTHER,         false
            2222,   OTHER,      SESSION,       true
            """)
    void acceptsOnlyTheSessionKeyOnAnyPortWithoutPinning(int port, String pinned, String presented, boolean accepted)
            throws Exception {
        var keys = Map.of("SESSION", key(ED25519_KEY), "OTHER", key(OTHER_ED25519_KEY));
        if (keys.containsKey(pinned)) {
            store().store(HostKeyIdentity.fromPublicKey("192.0.2.1", port, keys.get(pinned)));
        }
        var before = store().find("192.0.2.1", port);
        var policy = new HostKeyPolicy(store(), identity -> {
            throw new AssertionError("A new login never prompts");
        });

        var result = policy.verifySessionKey("192.0.2.1", port, keys.get(presented), ED25519_FINGERPRINT);

        assertThat(result).extracting(HostKeyVerificationResult::accepted, HostKeyVerificationResult::status)
                .containsExactly(accepted, accepted
                        ? HostKeyVerificationStatus.SESSION_KEY_MATCH : HostKeyVerificationStatus.CHANGED_KEY);
        assertThat(store().find("192.0.2.1", port)).isEqualTo(before);
    }

    private static PublicKey key(String encoded) throws Exception {
        return KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(encoded)));
    }
}
