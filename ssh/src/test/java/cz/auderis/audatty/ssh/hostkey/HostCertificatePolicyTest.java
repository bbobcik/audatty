package cz.auderis.audatty.ssh.hostkey;

import org.apache.sshd.certificate.OpenSshCertificateBuilder;
import org.apache.sshd.common.config.keys.OpenSshCertificateImpl;
import org.apache.sshd.common.util.security.SecurityUtils;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.security.KeyPair;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class HostCertificatePolicyTest {
    private static final String HOST = "host.fixture.test";
    private static final KeyPair RSA = keyPair("RSA");
    private static final Clock CLOCK = Clock.fixed(Instant.ofEpochSecond(1_000), ZoneOffset.UTC);

    @ParameterizedTest
    @CsvSource({"0,1001,true", "1000,1001,true", "1001,2000,false", "0,1000,false", "0,-1,true"})
    void shouldEnforceInclusiveStartExclusiveEndAndUnsignedInfinity(long start, long end, boolean accepted) throws Exception {
        var certificate = builder().validAfter(start).validBefore(end).sign(RSA);

        assertThat(policy(RSA, Set.of()).verify(HOST, 22, certificate).accepted()).isEqualTo(accepted);
    }

    @ParameterizedTest
    @ValueSource(strings = {"RSA", "Ed25519", "EC"})
    void shouldVerifySupportedCaSignatures(String algorithm) throws Exception {
        var issuer = keyPair(algorithm);
        var certificate = builder().sign(issuer);

        assertThat(policy(issuer, Set.of()).verifyKnownHost(HOST, 22, certificate).status())
                .isEqualTo(HostKeyVerificationStatus.TRUSTED_HOST_CERTIFICATE);
    }

    @ParameterizedTest
    @ValueSource(longs = {0, 42, -1})
    void shouldRejectExplicitlyRevokedUnsignedSerial(long serial) throws Exception {
        var certificate = builder().serial(serial).sign(RSA);

        assertThat(policy(RSA, Set.of(serial)).verify(HOST, 22, certificate).status())
                .isEqualTo(HostKeyVerificationStatus.HOST_CERTIFICATE_REJECTED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"principal", "validity", "serial", "signature", "user-type"})
    void shouldRejectModifiedSignedFields(String modification) throws Exception {
        var certificate = (OpenSshCertificateImpl) builder().sign(RSA);
        switch (modification) {
            case "principal" -> certificate.setPrincipals(List.of(HOST, "other.test"));
            case "validity" -> certificate.setValidAfter(100);
            case "serial" -> certificate.setSerial(100);
            case "signature" -> {
                var bytes = certificate.getSignature().clone();
                bytes[bytes.length - 1] ^= 1;
                certificate.setSignature(bytes);
            }
            case "user-type" -> certificate.setType(org.apache.sshd.common.config.keys.OpenSshCertificate.Type.USER);
            default -> throw new AssertionError(modification);
        }

        assertThat(policy(RSA, Set.of()).verify(HOST, 22, certificate).accepted()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"*", "*.fixture.test", "host?", "a,b", "!host", "|1|hash", "host\nname", ""})
    void shouldRejectPatternOrInvalidTrustBindings(String name) {
        assertThatIllegalArgumentException().isThrownBy(() -> new HostCertificateAuthority(name, 22, HOST, RSA.getPublic(), Set.of()));
        assertThatIllegalArgumentException().isThrownBy(() -> new HostCertificateAuthority(HOST, 22, name, RSA.getPublic(), Set.of()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"host.fixture.test", "HOST.FIXTURE.TEST"})
    void shouldRejectMultipleCaBindingsForOneCanonicalEndpoint(String duplicateHost) {
        var first = new HostCertificateAuthority(HOST, 22, HOST, RSA.getPublic(), Set.of());
        var second = new HostCertificateAuthority(duplicateHost, 22, "other-principal", RSA.getPublic(), Set.of());

        assertThatIllegalArgumentException().isThrownBy(() -> new HostKeyPolicy(emptyPins(), _ -> {
            throw new AssertionError("Must not prompt");
        }, List.of(first, second)));
    }

    private HostKeyPolicy policy(KeyPair issuer, Set<Long> revoked) {
        return new HostKeyPolicy(emptyPins(), _ -> {
            throw new AssertionError("Certificates cannot enter first-use trust");
        }, List.of(new HostCertificateAuthority(HOST, 22, HOST, issuer.getPublic(), revoked)), CLOCK);
    }

    private static OpenSshCertificateBuilder builder() {
        return OpenSshCertificateBuilder.hostCertificate().publicKey(RSA.getPublic()).serial(42)
                .id("unit-fixture").nonce(new byte[32]).principals(List.of(HOST)).validAfter(0).validBefore(2_000);
    }

    private static KnownHostsStore emptyPins() {
        return new KnownHostsStore() {
            public Optional<HostKeyIdentity> find(String host, int port) { return Optional.empty(); }
            public List<HostKeyIdentity> list() { return List.of(); }
            public void store(HostKeyIdentity identity) { throw new AssertionError("Must not write trust"); }
        };
    }

    private static KeyPair keyPair(String algorithm) {
        try {
            var generator = SecurityUtils.getKeyPairGenerator(algorithm);
            if ("RSA".equals(algorithm)) {
                generator.initialize(2048);
            } else if ("EC".equals(algorithm)) {
                generator.initialize(256);
            }
            return generator.generateKeyPair();
        } catch (Exception failure) {
            throw new ExceptionInInitializerError(failure);
        }
    }
}
