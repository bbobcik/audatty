package cz.auderis.audatty.ssh;

import org.apache.sshd.common.util.buffer.ByteArrayBuffer;
import org.apache.sshd.sftp.client.RawSftpClient;
import org.apache.sshd.sftp.client.SftpClient;
import org.apache.sshd.sftp.client.extensions.openssh.OpenSSHPosixRenameExtension;
import org.apache.sshd.sftp.client.impl.SftpResponse;
import org.apache.sshd.sftp.client.impl.SftpStatus;
import org.apache.sshd.sftp.common.SftpConstants;
import org.apache.sshd.sftp.common.SftpException;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static cz.auderis.audatty.ssh.SftpCopyPlan.Access;
import static cz.auderis.audatty.ssh.SftpCopyPlan.Reason;

interface SftpStagedFile extends AutoCloseable {
    OutputStream open() throws IOException;

    void preserve(Access access) throws IOException;

    void publish(Runnable commit) throws IOException;

    @Override void close() throws IOException;

    class Failure extends IOException {
        private static final long serialVersionUID = 1L;
        final Reason reason;

        Failure(Reason reason) {
            super(reason.name());
            this.reason = reason;
        }

        Failure(Reason reason, Exception cause) {
            super(reason.name(), cause);
            this.reason = reason;
        }
    }

    final class Local implements SftpStagedFile {
        private final SftpFileSystem.Local filesystem;
        private final StagedSftpDownload staged;

        Local(SftpFileSystem.Local filesystem, String target, boolean replace) throws IOException {
            this.filesystem = filesystem;
            Path path = Path.of(target);
            staged = new StagedSftpDownload(SftpDownloadDestination.resolve(path.getParent(),
                    path.getFileName().toString(), replace));
        }

        @Override public OutputStream open() throws IOException {
            var output = staged.open();
            try {
                var path = staged.path();
                var posix = Files.getFileAttributeView(path, PosixFileAttributeView.class, NOFOLLOW_LINKS);
                if (posix != null) {
                    posix.setPermissions(permissions(0600));
                    return output;
                }
                var acl = Files.getFileAttributeView(path, AclFileAttributeView.class, NOFOLLOW_LINKS);
                if (acl != null) {
                    acl.setAcl(List.of(AclEntry.newBuilder().setType(AclEntryType.ALLOW).setPrincipal(acl.getOwner())
                            .setPermissions(EnumSet.allOf(AclEntryPermission.class)).build()));
                }
                return output;
            } catch (IOException | UnsupportedOperationException failure) {
                try {
                    output.close();
                } catch (IOException closeFailure) {
                    failure.addSuppressed(closeFailure);
                }
                throw new Failure(Reason.ACCESS_SETTINGS, failure);
            }
        }

        @Override public void preserve(Access access) throws IOException {
            try {
                var path = staged.path();
                var before = filesystem.stat(path.toString()).access();
                var principals = path.getFileSystem().getUserPrincipalLookupService();
                var posix = Files.getFileAttributeView(path, PosixFileAttributeView.class, NOFOLLOW_LINKS);
                if (posix != null) {
                    if (!Objects.equals(before.owner(), access.owner())) {
                        posix.setOwner(principals.lookupPrincipalByName(access.owner()));
                    }
                    if (!Objects.equals(before.group(), access.group())) {
                        posix.setGroup(principals.lookupPrincipalByGroupName(access.group()));
                    }
                    posix.setPermissions(permissions(access.mode()));
                }
                var acl = Files.getFileAttributeView(path, AclFileAttributeView.class, NOFOLLOW_LINKS);
                if (acl != null) {
                    if (posix == null && !Objects.equals(before.owner(), access.owner())) {
                        acl.setOwner(principals.lookupPrincipalByName(access.owner()));
                    }
                    acl.setAcl(access.acl());
                }
                if (!access.equals(filesystem.stat(path.toString()).access())) throw new Failure(Reason.ACCESS_SETTINGS);
            } catch (IOException | UnsupportedOperationException failure) {
                throw new Failure(Reason.ACCESS_SETTINGS, failure);
            }
        }

        @Override public void publish(Runnable commit) throws IOException {
            staged.publish(commit);
        }

        @Override public void close() throws IOException {
            try {
                staged.close();
            } catch (IOException failure) {
                throw new Failure(Reason.CLEANUP_FAILED, failure);
            }
        }

        private static EnumSet<PosixFilePermission> permissions(int mode) {
            var result = EnumSet.noneOf(PosixFilePermission.class);
            for (var permission : PosixFilePermission.values()) {
                if ((mode & (1 << (8 - permission.ordinal()))) != 0) result.add(permission);
            }
            return result;
        }
    }

    final class Remote implements SftpStagedFile {
        private final SftpFileSystem.Remote filesystem;
        private final SftpClient client;
        private final String target;
        private final String temporary;
        private final boolean replace;
        private boolean owned;

        Remote(SftpFileSystem.Remote filesystem, String target, boolean replace) throws IOException {
            this.filesystem = filesystem;
            this.client = filesystem.client();
            this.target = target;
            this.replace = replace;
            this.temporary = filesystem.child(filesystem.parent(target), ".audatty-sftp-" + UUID.randomUUID() + ".part");
        }

        @Override public OutputStream open() throws IOException {
            filesystem.checkDirectory(filesystem.parent(target));
            var handle = client.open(temporary, SftpClient.OpenMode.Create, SftpClient.OpenMode.Exclusive,
                    SftpClient.OpenMode.Write);
            owned = true;
            try {
                client.setStat(handle, new SftpClient.Attributes().perms(0600));
                var attrs = client.stat(handle);
                if ((attrs.getPermissions() & 07777) != 0600) throw new Failure(Reason.ACCESS_SETTINGS);
            } catch (IOException failure) {
                try {
                    handle.close();
                } catch (IOException closeFailure) {
                    failure.addSuppressed(closeFailure);
                }
                throw new Failure(Reason.ACCESS_SETTINGS, failure);
            }
            return new OutputStream() {
                private long offset;

                @Override public void write(int value) throws IOException {
                    write(new byte[] {(byte) value});
                }

                @Override public void write(byte[] bytes, int start, int count) throws IOException {
                    client.write(handle, offset, bytes, start, count);
                    offset += count;
                }

                @Override public void close() throws IOException { handle.close(); }
            };
        }

        @Override public void preserve(Access access) throws IOException {
            try {
                var before = filesystem.stat(temporary).access();
                var attrs = new SftpClient.Attributes();
                if (access.mode() == null || access.owner() == null || access.group() == null) {
                    throw new Failure(Reason.ACCESS_SETTINGS);
                }
                if (!Objects.equals(before.owner(), access.owner()) || !Objects.equals(before.group(), access.group())) {
                    if (client.getVersion() == 3) {
                        attrs.owner(Integer.parseUnsignedInt(access.owner()), Integer.parseUnsignedInt(access.group()));
                    } else {
                        attrs.owner(access.owner()).group(access.group());
                    }
                }
                attrs.perms(access.mode());
                if (access.acl() != null) attrs.acl(access.acl());
                client.setStat(temporary, attrs);
                if (!access.equals(filesystem.stat(temporary).access())) throw new Failure(Reason.ACCESS_SETTINGS);
            } catch (IOException | IllegalArgumentException failure) {
                throw new Failure(Reason.ACCESS_SETTINGS, failure);
            }
        }

        @Override public void publish(Runnable commit) throws IOException {
            filesystem.checkDirectory(filesystem.parent(target));
            var staged = filesystem.stat(temporary);
            if (staged == null || staged.kind() != SftpFileEntry.Kind.REGULAR) {
                throw new Failure(Reason.COPY_FAILED);
            }
            commit.run();
            if (replace) {
                var rename = client.getExtension(OpenSSHPosixRenameExtension.class);
                if (rename != null && rename.isSupported()) rename.posixRename(temporary, target);
                else if (client.getVersion() >= 5) {
                    client.rename(temporary, target, SftpClient.CopyMode.Atomic, SftpClient.CopyMode.Overwrite);
                } else throw new Failure(Reason.PUBLICATION_UNSUPPORTED);
                owned = false;
            } else {
                hardLink();
            }
        }

        private void hardLink() throws IOException {
            var version = client.getServerExtensions().get("hardlink@openssh.com");
            if (client instanceof RawSftpClient raw && version != null && version.length == 1 && version[0] == '1') {
                var payload = new ByteArrayBuffer();
                payload.putString("hardlink@openssh.com");
                payload.putString(temporary);
                payload.putString(target);
                int command = SftpConstants.SSH_FXP_EXTENDED;
                var response = SftpResponse.parse(command, raw.receive(raw.send(command, payload)));
                var status = SftpStatus.parse(response);
                if (!status.isOk()) throw new SftpException(status.getStatusCode(), "SFTP hard-link publication failed");
            } else if (client.getVersion() >= 6) {
                client.link(target, temporary, false);
            } else {
                throw new Failure(Reason.PUBLICATION_UNSUPPORTED);
            }
        }

        @Override public void close() throws IOException {
            if (!owned) return;
            try {
                filesystem.checkDirectory(filesystem.parent(temporary));
                var version = filesystem.stat(temporary);
                if (version != null) {
                    if (version.kind() != SftpFileEntry.Kind.REGULAR) throw new Failure(Reason.CLEANUP_FAILED);
                    client.remove(temporary);
                }
            } catch (IOException failure) {
                throw new Failure(Reason.CLEANUP_FAILED, failure);
            }
        }
    }
}
