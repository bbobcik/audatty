package cz.auderis.audatty.ssh;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.channels.Channels;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SecureDirectoryStream;
import java.nio.file.attribute.BasicFileAttributeView;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Set;
import java.util.UUID;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;
import static java.nio.file.StandardOpenOption.CREATE_NEW;
import static java.nio.file.StandardOpenOption.WRITE;

/** Owns the staging entry and its cleanup until safe publication. */
final class StagedSftpDownload implements AutoCloseable {
    private final SftpDownloadDestination destination;
    private final Path staging;
    private final Path leaf;
    private final DirectoryStream<Path> directory;
    private final SecureDirectoryStream<Path> secureDirectory;
    private Object stagingIdentity;
    private boolean published;

    StagedSftpDownload(SftpDownloadDestination destination) throws IOException {
        this.destination = destination;
        this.staging = destination.directory().resolve(".audatty-sftp-" + UUID.randomUUID() + ".part");
        this.leaf = staging.getFileName();
        this.directory = Files.newDirectoryStream(destination.directory());
        this.secureDirectory = directory instanceof SecureDirectoryStream<Path> secure ? secure : null;
    }

    OutputStream open() throws IOException {
        destination.verifyDirectory();
        if (secureDirectory != null && !destination.directoryIdentity().equals(secureDirectory
                .getFileAttributeView(BasicFileAttributeView.class).readAttributes().fileKey())) {
            throw new IOException("Download directory changed before staging");
        }
        OutputStream output = secureDirectory == null
                ? Files.newOutputStream(staging, CREATE_NEW, WRITE, NOFOLLOW_LINKS)
                : Channels.newOutputStream(secureDirectory.newByteChannel(leaf, Set.of(CREATE_NEW, WRITE, NOFOLLOW_LINKS),
                        PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------"))));
        try {
            stagingIdentity = SftpDownloadDestination.identity(staging, attributes());
            return output;
        } catch (IOException | RuntimeException failure) {
            try {
                output.close();
            } catch (IOException closeFailure) {
                failure.addSuppressed(closeFailure);
            }
            throw failure;
        }
    }

    Path path() { return staging; }

    void publish(SftpTransferTask task) throws IOException {
        publish(task::beginCommit);
    }

    void publish(Runnable commit) throws IOException {
        if (destination.overwrite()) {
            destination.verifyTarget();
        } else {
            destination.verifyDirectory();
        }
        verifyOwnedStaging();
        commit.run();
        try {
            if (destination.overwrite()) {
                if (secureDirectory == null) {
                    Files.move(staging, destination.target(), ATOMIC_MOVE, REPLACE_EXISTING);
                } else {
                    secureDirectory.move(leaf, secureDirectory, destination.target().getFileName());
                }
                stagingIdentity = null;
            } else {
                // ATOMIC_MOVE alone may replace an existing file. Link creation is exclusive.
                Files.createLink(destination.target(), staging);
            }
            published = true;
        } catch (UnsupportedOperationException unsupported) {
            throw new IOException("The download filesystem does not support safe publication", unsupported);
        }
    }

    private BasicFileAttributes attributes() throws IOException {
        return secureDirectory == null ? Files.readAttributes(staging, BasicFileAttributes.class, NOFOLLOW_LINKS)
                : secureDirectory.getFileAttributeView(leaf, BasicFileAttributeView.class, NOFOLLOW_LINKS).readAttributes();
    }

    private void verifyOwnedStaging() throws IOException {
        BasicFileAttributes current = attributes();
        if (!current.isRegularFile() || !stagingIdentity.equals(SftpDownloadDestination.identity(staging, current))) {
            throw new IOException("Download staging file changed during transfer");
        }
    }

    @Override
    public void close() throws IOException {
        try (directory) {
            if (stagingIdentity != null) {
                if (secureDirectory == null) {
                    destination.verifyDirectory();
                    verifyOwnedStaging();
                    Files.delete(staging);
                } else {
                    verifyOwnedStaging();
                    secureDirectory.deleteFile(leaf);
                }
            }
        } catch (IOException failure) {
            throw new CleanupException(published, failure);
        }
    }

    static final class CleanupException extends IOException {
        private static final long serialVersionUID = 1L;

        CleanupException(boolean published, IOException cause) {
            super(published ? "Download published, but staging cleanup failed" : "Could not clean up the staged download safely", cause);
        }
    }
}
