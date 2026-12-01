package cz.auderis.audatty.ssh;

import org.apache.sshd.sftp.client.SftpClient;
import org.apache.sshd.sftp.common.SftpConstants;
import org.apache.sshd.sftp.common.SftpException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.PosixFileAttributeView;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static cz.auderis.audatty.ssh.SftpCopyPlan.Access;
import static cz.auderis.audatty.ssh.SftpCopyPlan.AccessPolicy;
import static cz.auderis.audatty.ssh.SftpCopyPlan.Version;

interface SftpFileSystem extends AutoCloseable {
    @FunctionalInterface
    interface Factory {
        SftpFileSystem open(SftpEndpoint endpoint) throws IOException;
    }

    List<SftpFileEntry> list(String directory) throws IOException;
    Version stat(String path) throws IOException;
    InputStream openRead(String path) throws IOException;
    String child(String directory, String name) throws IOException;
    String parent(String path);
    String name(String path);
    void checkDirectory(String directory) throws IOException;
    default String canonicalDirectory(String directory) throws IOException { checkDirectory(directory); return directory; }
    default boolean supportsNoReplaceRename() { return false; }
    default void renameNoReplace(String source, String destination) throws IOException {
        throw new UnsupportedOperationException();
    }
    default void remove(String path, SftpFileEntry.Kind kind) throws IOException {
        throw new UnsupportedOperationException();
    }
    AccessPolicy accessPolicy(String directory) throws IOException;
    boolean sameNamespace(SftpFileSystem other);
    void createDirectory(String path) throws IOException;
    SftpStagedFile stage(String target, boolean replace) throws IOException;

    default boolean sameFile(String first, String second) throws IOException { return false; }

    @Override default void close() throws IOException {}

    default String nameKey(String path) {
        return Normalizer.normalize(path, Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
    }

    default boolean inside(String directory, String path) {
        String ancestor = path;
        while (!ancestor.equals(directory)) {
            String parent = parent(ancestor);
            if (parent.equals(ancestor)) return false;
            ancestor = parent;
        }
        return true;
    }

    static void checkLeaf(String name) throws IOException {
        SftpDownloadDestination.validatePortableLeaf(name);
    }

    final class Local implements SftpFileSystem {
        @Override public List<SftpFileEntry> list(String directory) throws IOException {
            checkDirectory(directory);
            return SftpLocalListing.read(new SftpLocation(new SftpEndpoint.Local(), directory)).entries();
        }

        @Override public Version stat(String path) throws IOException {
            Path file = Path.of(path);
            try {
                var attrs = Files.readAttributes(file, BasicFileAttributes.class, NOFOLLOW_LINKS);
                var kind = attrs.isSymbolicLink() ? SftpFileEntry.Kind.SYMLINK
                        : attrs.isDirectory() ? SftpFileEntry.Kind.DIRECTORY
                        : attrs.isRegularFile() ? SftpFileEntry.Kind.REGULAR : SftpFileEntry.Kind.OTHER;
                Access access = new Access(null, null, null, null);
                if (kind == SftpFileEntry.Kind.REGULAR) {
                    var posix = Files.getFileAttributeView(file, PosixFileAttributeView.class, NOFOLLOW_LINKS);
                    var acl = Files.getFileAttributeView(file, AclFileAttributeView.class, NOFOLLOW_LINKS);
                    if (posix != null) {
                        var attributes = posix.readAttributes();
                        access = new Access(SftpLocalListing.mode(attributes.permissions()), attributes.owner().getName(),
                                attributes.group().getName(), acl == null ? null : acl.getAcl());
                    } else if (acl != null) {
                        access = new Access(null, acl.getOwner().getName(), null, acl.getAcl());
                    }
                }
                Object identity = attrs.fileKey() != null ? attrs.fileKey() : attrs.creationTime();
                return new Version(kind, attrs.size(), attrs.lastModifiedTime().toInstant(), identity, access);
            } catch (NoSuchFileException absent) {
                return null;
            }
        }

        @Override public InputStream openRead(String path) throws IOException {
            checkDirectory(parent(path));
            return Files.newInputStream(Path.of(path), NOFOLLOW_LINKS);
        }

        @Override public String child(String directory, String name) throws IOException {
            return Path.of(directory).resolve(SftpDownloadDestination.safeLeaf(Path.of(directory), name)).toString();
        }

        @Override public String parent(String path) {
            Path parent = Path.of(path).getParent();
            return parent == null ? path : parent.toString();
        }

        @Override public String name(String path) { return Path.of(path).getFileName().toString(); }

        @Override public void checkDirectory(String directory) throws IOException {
            Path path = Path.of(directory);
            if (!path.isAbsolute() || !path.equals(path.toRealPath())
                    || !Files.isDirectory(path, NOFOLLOW_LINKS)) throw new IOException("Directory changed");
        }

        @Override public AccessPolicy accessPolicy(String directory) throws IOException {
            var store = Files.getFileStore(Path.of(directory));
            if (store.supportsFileAttributeView(PosixFileAttributeView.class)) return AccessPolicy.POSIX;
            return store.supportsFileAttributeView(AclFileAttributeView.class) ? AccessPolicy.ACL : AccessPolicy.VOLUME;
        }

        @Override public void createDirectory(String path) throws IOException {
            checkDirectory(parent(path));
            Files.createDirectory(Path.of(path));
        }

        @Override public SftpStagedFile stage(String target, boolean replace) throws IOException {
            checkDirectory(parent(target));
            return new SftpStagedFile.Local(this, target, replace);
        }

        @Override public boolean sameNamespace(SftpFileSystem other) { return other instanceof Local; }

        @Override public boolean sameFile(String first, String second) throws IOException {
            return Files.isSameFile(Path.of(first), Path.of(second));
        }

        @Override public String nameKey(String path) {
            return Path.of(path).getFileSystem().getSeparator().equals("\\") ? SftpFileSystem.super.nameKey(path) : path;
        }
    }

    final class Remote implements SftpFileSystem {
        private final ApacheMinaSshConnectionSetup.ChannelLease<SftpClient> lease;
        private final SftpClient client;

        Remote(ApacheMinaSshConnectionSetup.ChannelLease<SftpClient> lease) {
            this.lease = lease;
            this.client = lease.channel();
        }

        SftpClient client() { return client; }

        @Override public List<SftpFileEntry> list(String directory) throws IOException {
            checkDirectory(directory);
            var entries = new ArrayList<SftpFileEntry>();
            for (var entry : client.readDir(directory)) {
                String name = entry.getFilename();
                if (name.equals(".") || name.equals("..")) continue;
                String path = directory.endsWith("/") ? directory + name : directory + "/" + name;
                entries.add(MinaSftpFileEntry.from(name, path, entry.getAttributes(), null));
            }
            entries.sort(SftpFileEntry.DIRECTORY_ORDER);
            return entries;
        }

        @Override public Version stat(String path) throws IOException {
            try {
                var attrs = client.lstat(path);
                var entry = MinaSftpFileEntry.from(name(path), path, attrs, null);
                var flags = attrs.getFlags();
                boolean ids = flags.contains(SftpClient.Attribute.UidGid);
                boolean names = flags.contains(SftpClient.Attribute.OwnerGroup);
                String owner = ids ? Integer.toUnsignedString(attrs.getUserId()) : names ? attrs.getOwner() : null;
                String group = ids ? Integer.toUnsignedString(attrs.getGroupId()) : names ? attrs.getGroup() : null;
                return new Version(entry.kind(), entry.size(), entry.modifiedTime(), null,
                        new Access(entry.permissions(), owner, group, flags.contains(SftpClient.Attribute.Acl) ? attrs.getAcl() : null));
            } catch (SftpException failure) {
                if (failure.getStatus() == SftpConstants.SSH_FX_NO_SUCH_FILE
                        || failure.getStatus() == SftpConstants.SSH_FX_NO_SUCH_PATH) return null;
                throw failure;
            }
        }

        @Override public InputStream openRead(String path) throws IOException {
            checkDirectory(parent(path));
            return SftpReadHandle.open(client, path);
        }

        @Override public String child(String directory, String name) throws IOException {
            checkLeaf(name);
            return directory.endsWith("/") ? directory + name : directory + "/" + name;
        }

        @Override public String parent(String path) {
            int slash = path.lastIndexOf('/');
            return slash <= 0 ? "/" : path.substring(0, slash);
        }

        @Override public String name(String path) {
            return path.equals("/") ? "/" : path.substring(path.lastIndexOf('/') + 1);
        }

        @Override public void checkDirectory(String directory) throws IOException {
            var version = stat(directory);
            if (version == null || version.kind() != SftpFileEntry.Kind.DIRECTORY
                    || !directory.equals(client.canonicalPath(directory))) throw new IOException("Directory changed");
        }

        @Override public AccessPolicy accessPolicy(String directory) { return AccessPolicy.POSIX; }

        @Override public String canonicalDirectory(String directory) throws IOException {
            String canonical = client.canonicalPath(directory);
            checkDirectory(canonical);
            return canonical;
        }

        @Override public boolean supportsNoReplaceRename() { return client.getVersion() >= 3; }

        @Override public void renameNoReplace(String source, String destination) throws IOException {
            client.rename(source, destination);
        }

        @Override public void remove(String path, SftpFileEntry.Kind kind) throws IOException {
            if (kind == SftpFileEntry.Kind.DIRECTORY) client.rmdir(path);
            else client.remove(path);
        }

        @Override public void createDirectory(String path) throws IOException {
            checkDirectory(parent(path));
            client.mkdir(path);
        }

        @Override public SftpStagedFile stage(String target, boolean replace) throws IOException {
            checkDirectory(parent(target));
            return new SftpStagedFile.Remote(this, target, replace);
        }

        @Override public boolean sameNamespace(SftpFileSystem other) {
            if (!(other instanceof Remote remote)) return false;
            var first = lease.binding();
            var second = remote.lease.binding();
            return first.directPeer().equals(second.directPeer())
                    && first.verifiedPath().getLast().hostKeyFingerprint()
                    .equals(second.verifiedPath().getLast().hostKeyFingerprint());
        }

        @Override public void close() throws IOException { lease.close(); }
    }
}
