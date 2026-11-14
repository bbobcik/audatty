package cz.auderis.audatty.ssh;

import cz.auderis.audatty.ssh.hostkey.FileKnownHostsStore;
import cz.auderis.audatty.ssh.hostkey.HostKeyIdentity;
import cz.auderis.audatty.ssh.hostkey.HostKeyPolicy;
import org.apache.sshd.client.SshClient;
import org.apache.sshd.client.config.hosts.HostConfigEntryResolver;
import org.apache.sshd.common.config.keys.PublicKeyEntry;
import org.apache.sshd.common.keyprovider.KeyPairProvider;
import org.apache.sshd.server.SshServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.KeyPairGenerator;
import java.security.PublicKey;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import cz.auderis.audatty.ssh.SshKeyEnrollmentService.Change;
import cz.auderis.audatty.ssh.SshKeyEnrollmentService.Ownership;
import cz.auderis.audatty.ssh.SshKeyEnrollmentService.Status;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIOException;

class SshKeyEnrollmentServiceTest {

    private static final String HOST = "127.0.0.1";
    private static final String ACCOUNT = "enrollment-fixture-user";
    @TempDir Path directory;

    @Test
    void generatesOnlyAnOwnerProtectedLocalFileAndNeverOverwritesIt() throws Exception {
        var path = directory.resolve("new-key");
        var publicPart = SshEnrollmentKey.generate(path);
        assertThat(publicPart.keyType()).isEqualTo("ssh-ed25519");
        assertThat(publicPart.authorizedKeyLine()).startsWith("ssh-ed25519 ").doesNotContain("PRIVATE");
        assertThat(SshEnrollmentKey.inspect(path)).isEqualTo(publicPart);
        if (Files.getFileStore(directory).supportsFileAttributeView(PosixFileAttributeView.class)) {
            assertThat(Files.getPosixFilePermissions(path)).isEqualTo(PosixFilePermissions.fromString("rw-------"));
        } else {
            var acl = Files.getFileAttributeView(path, AclFileAttributeView.class);
            assertThat(acl.getAcl()).allMatch(entry -> entry.principal().equals(getOwner(acl)));
        }
        assertThatIOException().isThrownBy(() -> SshEnrollmentKey.generate(path));
        assertThat(SshEnrollmentKey.inspect(path)).isEqualTo(publicPart);
    }

    private static java.nio.file.attribute.UserPrincipal getOwner(AclFileAttributeView acl) {
        try {
            return acl.getOwner();
        } catch (IOException failure) {
            throw new AssertionError(failure);
        }
    }

    @ParameterizedTest
    @CsvSource({
            "USER_MANAGED, false, true, true, VERIFIED",
            "USER_MANAGED, true, true, true, CONFLICT",
            "USER_MANAGED, false, false, true, UNVERIFIED",
            "USER_MANAGED, false, true, false, CANCELLED",
            "CENTRALLY_MANAGED, false, true, true, CENTRALLY_MANAGED",
            "UNKNOWN, false, true, true, UNSAFE_SERVER"
    })
    void testsEnrollmentAgainstAnAuthenticatedLoopbackFixture(Ownership ownership, boolean racingEdit,
            boolean keyAuthentication, boolean approved, Status expected) throws Exception {
        try (var fixture = new Fixture()) {
            var backend = fixture.backend;
            backend.ownership = ownership;
            backend.racingEdit = racingEdit;
            backend.acceptSelected = keyAuthentication;
            var result = fixture.service.enroll(fixture.selected, backend, () -> approved);

            assertThat(result.status()).isEqualTo(expected);
            assertThat(backend.keys.get(fixture.old.publicKey().fingerprint()))
                    .startsWith("restrict ");
            assertThat(backend.keys.get("unrelated")).isEqualTo("# unchanged record");
            assertThat(backend.mode).isEqualTo(0600);
            if (racingEdit) {
                assertThat(backend.keys.get("concurrent")).isEqualTo("# concurrent edit");
            }
            boolean acceptedWrite = expected == Status.VERIFIED || expected == Status.UNVERIFIED;
            assertThat(backend.keys.containsKey(fixture.selected.publicKey().fingerprint())).isEqualTo(acceptedWrite);
            assertThat(backend.removals).isZero();
        }
    }

    @ParameterizedTest
    @CsvSource({
            "false, false, false, ROTATED",
            "true, false, false, CONFLICT",
            "false, true, false, UNVERIFIED",
            "false, false, true, CANCELLED"
    })
    void requiresSeparateReviewAndNewSelectedOnlyLoginBeforeRemoval(boolean race, boolean authFails,
            boolean cancelled, Status expected) throws Exception {
        try (var fixture = new Fixture()) {
            var backend = fixture.backend;
            var enrollment = fixture.service.enroll(fixture.selected, backend, () -> true);
            assertThat(enrollment.status()).isEqualTo(Status.VERIFIED);
            assertThat(fixture.service.enroll(fixture.selected, backend, () -> true).write()).isEqualTo(Change.ALREADY_PRESENT);
            assertThat(fixture.service.rotate(null, backend.snapshot().revision(), fixture.old.publicKey().fingerprint(),
                    () -> true)).isEqualTo(Status.REFUSED);
            assertThat(fixture.service.rotate(enrollment.verification(), backend.snapshot().revision(),
                    fixture.selected.publicKey().fingerprint(), () -> true)).isEqualTo(Status.REFUSED);

            backend.racingEdit = race;
            backend.acceptSelected = !authFails;
            var outcome = fixture.service.rotate(enrollment.verification(), backend.snapshot().revision(),
                    fixture.old.publicKey().fingerprint(), () -> !cancelled);
            assertThat(outcome).isEqualTo(expected);
            assertThat(backend.keys.containsKey(fixture.old.publicKey().fingerprint())).isEqualTo(expected != Status.ROTATED);
            assertThat(backend.keys).containsKey(fixture.selected.publicKey().fingerprint()).containsKey("unrelated");
            assertThat(backend.mode).isEqualTo(0600);
        }
    }

    @Test
    void requiresAnExistingHostPinWithoutPromptingOrCreatingOne() throws Exception {
        try (var fixture = new Fixture()) {
            var empty = new FileKnownHostsStore(directory.resolve("empty-pins"));
            AtomicBoolean prompted = new AtomicBoolean();
            var strictService = new SshKeyEnrollmentService(new ApacheMinaSshConnectionSetup(fixture::client,
                    new HostKeyPolicy(empty, _ -> { prompted.set(true); throw new AssertionError("Unexpected approval"); })));

            assertThatIOException().isThrownBy(() -> strictService.verify(fixture.old));
            assertThat(empty.find(HOST, fixture.destination.port())).isEmpty();
            assertThat(prompted).isFalse();
        }
    }

    private final class Fixture implements AutoCloseable {
        final SshServer server;
        final SshKeyEnrollmentService service;
        final SshKeyEnrollmentService.Destination destination;
        final SshKeyEnrollmentService.Review old;
        final SshKeyEnrollmentService.Review selected;
        volatile Backend backend;

        Fixture() throws Exception {
            var hostPair = KeyPairGenerator.getInstance("RSA").generateKeyPair();
            server = SshServer.setUpDefaultServer();
            server.setHost(HOST);
            server.setPort(0);
            server.setKeyPairProvider(KeyPairProvider.wrap(hostPair));
            server.setPublickeyAuthenticator((username, key, _) -> ACCOUNT.equals(username) && allows(key));
            server.start();
            try {
                destination = new SshKeyEnrollmentService.Destination(HOST, server.getPort(), ACCOUNT);
                var pins = new FileKnownHostsStore(directory.resolve("pins"));
                pins.store(HostKeyIdentity.fromPublicKey(HOST, server.getPort(), hostPair.getPublic()));
                service = new SshKeyEnrollmentService(new ApacheMinaSshConnectionSetup(this::client,
                        new HostKeyPolicy(pins, _ -> { throw new AssertionError("Unexpected approval"); })));
                old = service.generate(destination, directory.resolve("old-key"));
                selected = service.generate(destination, directory.resolve("selected-key"));
                backend = new Backend();
                backend.keys.put(old.publicKey().fingerprint(), "restrict " + old.publicKey().authorizedKeyLine());
                backend.keys.put("unrelated", "# unchanged record");
                backend.binding = service.verify(old);
            } catch (Exception failure) {
                server.stop();
                throw failure;
            }
        }

        private boolean allows(PublicKey key) {
            if (backend == null) {
                return false;
            }
            String offered = PublicKeyEntry.toString(key);
            if (offered.equals(old.publicKey().authorizedKeyLine())) {
                return backend.keys.containsKey(old.publicKey().fingerprint());
            }
            return backend.acceptSelected && offered.equals(selected.publicKey().authorizedKeyLine())
                    && backend.keys.containsKey(selected.publicKey().fingerprint());
        }

        private SshClient client() {
            var client = SshClient.setUpDefaultClient();
            client.setHostConfigEntryResolver(HostConfigEntryResolver.EMPTY);
            return client;
        }

        @Override public void close() throws IOException { server.stop(); }
    }

    private static final class Backend implements SshKeyEnrollmentService.TransactionalAuthorization {
        private final Map<String, String> keys = new java.util.concurrent.ConcurrentHashMap<>();
        private int revision;
        private final int mode = 0600;
        private int removals;
        private boolean racingEdit;
        private volatile boolean acceptSelected = true;
        private Ownership ownership = Ownership.USER_MANAGED;
        private SshConnectionBinding binding;

        @Override public SshConnectionBinding binding() { return binding; }
        @Override public synchronized SshKeyEnrollmentService.Snapshot inspect() { return snapshot(); }
        SshKeyEnrollmentService.Snapshot snapshot() { return new SshKeyEnrollmentService.Snapshot(ownership, Integer.toString(revision)); }

        @Override public synchronized Change append(String expectedRevision, SshEnrollmentKey.PublicPart publicKey) {
            race();
            if (!snapshot().revision().equals(expectedRevision)) {
                return Change.CONFLICT;
            }
            if (keys.putIfAbsent(publicKey.fingerprint(), publicKey.authorizedKeyLine()) != null) {
                return Change.ALREADY_PRESENT;
            }
            revision++;
            return Change.INSTALLED;
        }

        @Override public synchronized Change removeExactly(String expectedRevision, String oldFingerprint, String verifiedFingerprint) {
            race();
            if (!snapshot().revision().equals(expectedRevision)) {
                return Change.CONFLICT;
            }
            if (!keys.containsKey(verifiedFingerprint) || keys.remove(oldFingerprint) == null) {
                return Change.REFUSED;
            }
            removals++;
            revision++;
            return Change.REMOVED;
        }

        private void race() {
            if (racingEdit) {
                keys.put("concurrent", "# concurrent edit");
                revision++;
            }
        }
    }
}
