package cz.auderis.audatty.ssh;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.Set;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

final class SftpLocalListing {
    private SftpLocalListing() {}

    static SftpTransferService.DirectoryListing read(SftpLocation requested) throws IOException {
        Path directory = Path.of(requested.path().isBlank() ? "." : requested.path()).toRealPath();
        var entries = new ArrayList<SftpFileEntry>();
        try (var paths = Files.newDirectoryStream(directory)) {
            for (Path path : paths) {
                var attributes = Files.readAttributes(path, BasicFileAttributes.class, NOFOLLOW_LINKS);
                var kind = attributes.isDirectory() ? SftpFileEntry.Kind.DIRECTORY
                        : attributes.isSymbolicLink() ? SftpFileEntry.Kind.SYMLINK
                        : attributes.isRegularFile() ? SftpFileEntry.Kind.REGULAR : SftpFileEntry.Kind.OTHER;
                var posix = Files.getFileAttributeView(path, PosixFileAttributeView.class, NOFOLLOW_LINKS);
                Integer mode = posix == null ? null : mode(posix.readAttributes().permissions());
                boolean inaccessible = switch (kind) {
                    case REGULAR -> !Files.isReadable(path);
                    case DIRECTORY -> !Files.isReadable(path) || !Files.isExecutable(path);
                    default -> SftpFileEntry.modeDeniesRead(kind, mode, false);
                };
                entries.add(new SftpFileEntry(path.getFileName().toString(), path.toString(), kind,
                        attributes.size(), attributes.lastModifiedTime().toInstant(), mode, inaccessible));
            }
        }
        entries.sort(SftpFileEntry.DIRECTORY_ORDER);
        return new SftpTransferService.DirectoryListing(new SftpLocation(requested.endpoint(), directory.toString()), entries);
    }

    static int mode(Set<PosixFilePermission> permissions) {
        int mode = 0;
        for (var permission : permissions) mode |= 1 << (8 - permission.ordinal());
        return mode;
    }
}
