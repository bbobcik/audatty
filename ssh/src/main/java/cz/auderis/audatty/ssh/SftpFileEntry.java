package cz.auderis.audatty.ssh;

import java.time.Instant;
import java.util.Comparator;
import java.util.Objects;

/** One directory entry from either filesystem. */
public record SftpFileEntry(String name, String path, Kind kind, long size, Instant modifiedTime,
                            Integer permissions, boolean inaccessible) {
    static final Comparator<SftpFileEntry> DIRECTORY_ORDER = Comparator.comparing(SftpFileEntry::directory)
            .reversed().thenComparing(SftpFileEntry::name, String.CASE_INSENSITIVE_ORDER);

    public enum Kind { REGULAR, DIRECTORY, SYMLINK, OTHER }

    public SftpFileEntry {
        if (name == null || name.isEmpty() || path == null || path.isEmpty()) {
            throw new IllegalArgumentException("An SFTP entry needs a name and path");
        }
        Objects.requireNonNull(kind);
    }

    public SftpFileEntry(String name, String path, Kind kind, long size, Instant modifiedTime, Integer permissions) {
        this(name, path, kind, size, modifiedTime, permissions, modeDeniesRead(kind, permissions, false));
    }

    static boolean modeDeniesRead(Kind kind, Integer permissions, boolean ownerMatchesAccount) {
        if (permissions == null || kind == Kind.SYMLINK) return false;
        int required = kind == Kind.DIRECTORY ? 05 : 04;
        if ((permissions >> 6 & required) == required) return false;
        return ownerMatchesAccount || ((permissions >> 3 & required) != required && (permissions & required) != required);
    }

    public SftpFileEntry(String name, String path, boolean directory, long size, Instant modifiedTime) {
        this(name, path, directory ? Kind.DIRECTORY : Kind.REGULAR, Math.max(0, size), modifiedTime, null);
    }

    public boolean directory() {
        return kind == Kind.DIRECTORY;
    }
}
