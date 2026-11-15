package cz.auderis.audatty.ssh;

import org.apache.sshd.common.config.keys.KeyUtils;
import org.apache.sshd.common.config.keys.PublicKeyEntry;
import org.apache.sshd.common.config.keys.writer.openssh.OpenSSHKeyPairResourceWriter;
import org.apache.sshd.common.digest.BuiltinDigests;
import org.apache.sshd.common.util.security.SecurityUtils;

import java.io.IOException;
import java.nio.channels.Channels;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.nio.file.attribute.PosixFilePermission;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** Prepares an OpenSSH public key while keeping the private key in its selected local file. */
public final class SshEnrollmentKey {

    private static final Set<OpenOption> EXCLUSIVE_WRITE =
            Set.of(StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);

    private SshEnrollmentKey() { }

    public record PublicPart(String keyType, String fingerprint, String authorizedKeyLine) { }

    public static PublicPart inspect(Path selectedPrivateKey) throws IOException {
        return publicPart(new SshPrivateKeyValidator().loadSelectedKey(selectedPrivateKey));
    }

    /** Loads an OpenSSH public-key line and emits only its canonical key type and data. */
    public static String readPublicLine(Path file) throws IOException {
        if (!file.getFileName().toString().endsWith(".pub") || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Select a regular OpenSSH .pub file.");
        }
        try (var input = Channels.newInputStream(Files.newByteChannel(file, Set.of(StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)))) {
            byte[] bytes = input.readNBytes(16_385);
            if (bytes.length > 16_384) throw new IOException("The public-key file is too large.");
            String line = new String(bytes, java.nio.charset.StandardCharsets.UTF_8).strip();
            if (line.lines().count() != 1 || line.codePoints().anyMatch(c -> Character.isISOControl(c) && c != '\t')) {
                throw new IOException("Select a file containing one OpenSSH public key.");
            }
            try {
                String[] fields = line.split("\\s+", 3);
                if (fields.length < 2) throw new IllegalArgumentException();
                var entry = PublicKeyEntry.parsePublicKeyEntry(fields[0] + " " + fields[1]);
                var key = entry == null ? null : entry.resolvePublicKey(null, java.util.Map.of(), null);
                if (key == null) throw new IllegalArgumentException();
                return PublicKeyEntry.toString(key);
            } catch (IOException | GeneralSecurityException | RuntimeException invalid) {
                throw new IOException("Select a file containing one supported OpenSSH public key.");
            }
        }
    }

    /**
     * Creates one Ed25519 key with private access set at creation.
     * Providers without verifiable initial access restrictions are refused.
     */
    public static PublicPart generate(Path destination) throws IOException {
        Path file = destination.toAbsolutePath().normalize();
        Path parent = file.getParent();
        if (parent == null || !Files.isDirectory(parent, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Select an existing local directory");
        }
        var protection = privatePermissions(parent);
        try {
            KeyPair pair = SecurityUtils.getKeyPairGenerator("Ed25519").generateKeyPair();
            PublicPart publicPart = publicPart(pair);
            try (var output = Channels.newOutputStream(Files.newByteChannel(file, EXCLUSIVE_WRITE, protection.attribute()))) {
                protection.check(file);
                OpenSSHKeyPairResourceWriter.INSTANCE.writePrivateKey(pair, "", null, output);
            }
            return publicPart;
        } catch (IOException | GeneralSecurityException | RuntimeException failure) {
            throw new IOException("Could not create a new protected private key file");
        }
    }

    private static PublicPart publicPart(KeyPair pair) throws IOException {
        String type = KeyUtils.getKeyType(pair.getPublic());
        String fingerprint = KeyUtils.getFingerPrint(BuiltinDigests.sha256, pair.getPublic());
        if (type == null || fingerprint == null || !fingerprint.startsWith("SHA256:")) {
            throw new IOException("The selected key does not have a supported SSH public identity");
        }
        return new PublicPart(type, fingerprint, PublicKeyEntry.toString(pair.getPublic()));
    }

    private static Protection privatePermissions(Path directory) throws IOException {
        var store = Files.getFileStore(directory);
        if (store.supportsFileAttributeView(PosixFileAttributeView.class)) {
            var owner = directory.getFileSystem().getUserPrincipalLookupService()
                    .lookupPrincipalByName(System.getProperty("user.name"));
            Set<PosixFilePermission> mode = PosixFilePermissions.fromString("rw-------");
            return new Protection(PosixFilePermissions.asFileAttribute(mode), file ->
                    Files.getOwner(file, LinkOption.NOFOLLOW_LINKS).equals(owner)
                            && Files.getPosixFilePermissions(file, LinkOption.NOFOLLOW_LINKS).equals(mode));
        }
        if (store.supportsFileAttributeView(AclFileAttributeView.class)) {
            var owner = directory.getFileSystem().getUserPrincipalLookupService()
                    .lookupPrincipalByName(System.getProperty("user.name"));
            var entry = AclEntry.newBuilder().setType(AclEntryType.ALLOW).setPrincipal(owner)
                    .setPermissions(EnumSet.allOf(AclEntryPermission.class)).build();
            var attribute = new FileAttribute<List<AclEntry>>() {
                @Override public String name() { return "acl:acl"; }
                @Override public List<AclEntry> value() { return List.of(entry); }
            };
            return new Protection(attribute, file -> {
                var acl = Files.getFileAttributeView(file, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
                return owner.equals(acl.getOwner()) && !acl.getAcl().isEmpty()
                        && acl.getAcl().stream().allMatch(item -> item.principal().equals(owner));
            });
        }
        throw new IOException("This filesystem cannot create a private key with owner-only access");
    }

    private record Protection(FileAttribute<?> attribute, PermissionCheck check) {
        void check(Path file) throws IOException {
            if (!check.isPrivate(file)) {
                throw new IOException("Cannot prove owner-only access to the created key file");
            }
        }
    }

    @FunctionalInterface
    private interface PermissionCheck {
        boolean isPrivate(Path file) throws IOException;
    }
}
