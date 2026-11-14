package cz.auderis.audatty.ssh;

import cz.auderis.audatty.ssh.hostkey.FileKnownHostsStore;
import cz.auderis.audatty.ssh.hostkey.HostCertificateAuthority;
import cz.auderis.audatty.ssh.hostkey.HostKeyIdentity;
import cz.auderis.audatty.ssh.hostkey.HostKeyPolicy;
import cz.auderis.audatty.ssh.hostkey.HostKeyVerificationStatus;
import org.apache.sshd.certificate.OpenSshCertificateBuilder;
import org.apache.sshd.client.config.hosts.HostConfigEntryResolver;
import org.apache.sshd.common.config.keys.KeyUtils;
import org.apache.sshd.common.config.keys.OpenSshCertificateImpl;
import org.apache.sshd.common.keyprovider.KeyPairProvider;
import org.apache.sshd.common.signature.BuiltinSignatures;
import org.apache.sshd.core.CoreModuleProperties;
import org.apache.sshd.server.SshServer;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Real signed host certificates, key exchange and authentication over disposable loopback sockets. */
class SshHostCertificateTest {
    private static final String HOST = "127.0.0.1";
    private static final String PRINCIPAL = "host.fixture.test";
    private static final long SERIAL = 42L;
    private static final KeyPair CA = keyPair();
    private static final KeyPair HOST_KEY = keyPair();
    private static final KeyPair OTHER_KEY = keyPair();

    @TempDir
    Path directory;

    enum Scenario {
        TRUSTED, SAME_PIN, UNTRUSTED_CA, WRONG_PRINCIPAL, WRONG_PORT, OTHER_PEER,
        EXPIRED, NOT_YET_VALID, REVOKED_SERIAL, CONFLICTING_PIN, DEFAULT_POLICY,
        WILDCARD_PRINCIPAL, EMPTY_PRINCIPALS, BAD_SIGNATURE, CRITICAL_OPTION;

        boolean accepted() {
            return this == TRUSTED || this == SAME_PIN;
        }
    }

    @ParameterizedTest
    @EnumSource(Scenario.class)
    void shouldRequireExplicitCertificateTrustWithoutChangingPinsOrPrompting(Scenario scenario) throws Exception {
        Path userKeyFile = directory.resolve("user-key");
        try (var source = getClass().getResourceAsStream("/ssh/id_rsa_test")) {
            Files.copy(source, userKeyFile);
        }
        var userKey = new SshPrivateKeyValidator().loadKeyPairs(userKeyFile).getFirst();
        var builder = OpenSshCertificateBuilder.hostCertificate().publicKey(HOST_KEY.getPublic())
                .serial(SERIAL).id("local-fixture").nonce(new byte[32])
                .principals(switch (scenario) {
                    case WRONG_PRINCIPAL -> List.of(HOST, "other.fixture.test");
                    case WILDCARD_PRINCIPAL -> List.of(HOST, PRINCIPAL, "*.fixture.test");
                    case EMPTY_PRINCIPALS -> List.of();
                    default -> List.of(HOST, PRINCIPAL);
                })
                .validAfter(scenario == Scenario.NOT_YET_VALID ? Long.MAX_VALUE - 1 : 0)
                .validBefore(scenario == Scenario.EXPIRED ? 1 : Long.MAX_VALUE);
        if (scenario == Scenario.CRITICAL_OPTION) {
            builder.criticalOption("unsupported", "");
        }
        var certificate = builder.sign(CA);
        if (scenario == Scenario.BAD_SIGNATURE) {
            byte[] broken = certificate.getSignature().clone();
            broken[broken.length - 1] ^= 1;
            ((OpenSshCertificateImpl) certificate).setSignature(broken);
        }
        var pins = new FileKnownHostsStore(directory.resolve("known-hosts"));
        var authenticationCalls = new AtomicInteger();
        try (var server = SshServer.setUpDefaultServer()) {
            server.setHost(HOST);
            server.setPort(0);
            server.setKeyPairProvider(KeyPairProvider.wrap(HOST_KEY));
            server.setHostKeyCertificateProvider(_ -> List.of(certificate));
            server.setPublickeyAuthenticator((account, key, _) -> {
                authenticationCalls.incrementAndGet();
                return "fixture".equals(account) && KeyUtils.compareKeys(userKey.getPublic(), key);
            });
            server.start();
            if (scenario == Scenario.SAME_PIN || scenario == Scenario.CONFLICTING_PIN) {
                pins.store(HostKeyIdentity.fromPublicKey(HOST, server.getPort(),
                        scenario == Scenario.SAME_PIN ? HOST_KEY.getPublic() : OTHER_KEY.getPublic()));
            }
            var before = pins.list();
            var authority = new HostCertificateAuthority(scenario == Scenario.OTHER_PEER ? "127.0.0.2" : HOST,
                    scenario == Scenario.WRONG_PORT ? 1 : server.getPort(), PRINCIPAL,
                    scenario == Scenario.UNTRUSTED_CA ? OTHER_KEY.getPublic() : CA.getPublic(),
                    scenario == Scenario.REVOKED_SERIAL ? Set.of(SERIAL) : Set.of());
            var policy = new HostKeyPolicy(pins, _ -> {
                throw new AssertionError("Certificates must never enter first-use trust");
            }, scenario == Scenario.DEFAULT_POLICY ? List.of() : List.of(authority));
            var clients = new SshClientFactory() {
                @Override
                protected HostConfigEntryResolver hostConfigResolver() {
                    return HostConfigEntryResolver.EMPTY;
                }

                @Override
                public org.apache.sshd.client.SshClient createClient() {
                    var client = super.createClient();
                    client.setSignatureFactories(List.of(BuiltinSignatures.rsaSHA512_cert, BuiltinSignatures.rsaSHA512));
                    // The transport must restore its fail-closed settings even for a customized factory.
                    CoreModuleProperties.ABORT_ON_INVALID_CERTIFICATE.set(client, false);
                    CoreModuleProperties.ALLOW_EMPTY_CERTIFICATE_PRINCIPALS.set(client, true);
                    return client;
                }
            };
            var setup = new ApacheMinaSshConnectionSetup(clients, policy);
            var parameters = new SshConnectionParameters(HOST, server.getPort(), "fixture",
                    new SshAuthentication.PublicKeyFile(userKeyFile));
            if (scenario.accepted()) {
                var binding = setup.verifySelectedKey(parameters, KeyUtils.getFingerPrint(userKey.getPublic()));
                assertThat(binding.hostKey().status()).isEqualTo(HostKeyVerificationStatus.TRUSTED_HOST_CERTIFICATE);
                assertThat(binding.hostKey().identity().keyDetails().fingerprint()).isEqualTo(KeyUtils.getFingerPrint(HOST_KEY.getPublic()));
                assertThat(authenticationCalls.get()).isPositive();
            } else {
                assertThatThrownBy(() -> setup.verifySelectedKey(parameters, KeyUtils.getFingerPrint(userKey.getPublic())))
                        .isInstanceOf(IOException.class);
                assertThat(authenticationCalls).hasValue(0);
            }
            assertThat(pins.list()).isEqualTo(before);
        }
    }

    private static KeyPair keyPair() {
        try {
            var generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (Exception failure) {
            throw new ExceptionInInitializerError(failure);
        }
    }
}
