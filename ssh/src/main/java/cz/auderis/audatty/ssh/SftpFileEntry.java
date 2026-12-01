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
        this(name, path, kind, size, modifiedTime, permissions, false);
    }

    static boolean modeDeniesReadForAccount(Kind kind, Integer mode, String owner, String account) {
        if (mode == null || owner == null || owner.isBlank() || owner.endsWith("@")
                || account == null || account.isBlank() || account.equals("root")
                || kind != Kind.REGULAR && kind != Kind.DIRECTORY) {
            return false;
        }
        int required = kind == Kind.DIRECTORY ? 05 : 04;
        if (owner.equals(account)) return (mode >> 6 & required) != required;
        // A non-owner could match the file's group. Only mark denial when both possible classes deny access.
        return (mode >> 3 & required) != required && (mode & required) != required;
    }

    public SftpFileEntry(String name, String path, boolean directory, long size, Instant modifiedTime) {
        this(name, path, directory ? Kind.DIRECTORY : Kind.REGULAR, Math.max(0, size), modifiedTime, null);
    }

    public boolean directory() {
        return kind == Kind.DIRECTORY;
    }

    boolean matches(SftpCopyPlan.Version version) {
        return version != null && kind == version.kind()
                && (size < 0 || version.size() < 0 || size == version.size())
                && (modifiedTime == null || version.modified() == null || modifiedTime.equals(version.modified()))
                && (permissions == null || version.access() == null || version.access().mode() == null
                || permissions.equals(version.access().mode()));
    }
}
