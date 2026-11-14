package cz.auderis.audatty.settings;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryFlag;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.util.EnumSet;
import java.util.Locale;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

final class SettingsFileAccess {
    private SettingsFileAccess() {
    }

    static boolean privateToCurrentUser(Path path) throws IOException {
        var lookup = path.getFileSystem().getUserPrincipalLookupService();
        var owner = Files.getOwner(path, NOFOLLOW_LINKS);
        if (!owner.equals(lookup.lookupPrincipalByName(System.getProperty("user.name")))) {
            return false;
        }
        var posix = Files.getFileAttributeView(path, PosixFileAttributeView.class, NOFOLLOW_LINKS);
        if (posix != null) {
            return posix.readAttributes().permissions().stream()
                    .allMatch(permission -> permission.name().startsWith("OWNER_"));
        }

        var acl = Files.getFileAttributeView(path, AclFileAttributeView.class, NOFOLLOW_LINKS);
        if (acl == null) {
            return false;
        }
        return acl.getAcl().stream()
                .filter(entry -> entry.type() == AclEntryType.ALLOW && !entry.flags().contains(AclEntryFlag.INHERIT_ONLY))
                .allMatch(entry -> entry.principal().equals(owner)
                        || entry.principal().getName().equalsIgnoreCase("NT AUTHORITY\\SYSTEM")
                        || entry.principal().getName().equalsIgnoreCase("BUILTIN\\Administrators")
                        || java.util.Collections.disjoint(entry.permissions(), EnumSet.of(
                                AclEntryPermission.READ_DATA, AclEntryPermission.WRITE_DATA,
                                AclEntryPermission.APPEND_DATA, AclEntryPermission.EXECUTE,
                                AclEntryPermission.DELETE_CHILD, AclEntryPermission.DELETE,
                                AclEntryPermission.WRITE_ACL, AclEntryPermission.WRITE_OWNER)));
    }

    static int backupCount(Path settingsPath) throws IOException {
        String settingsName = settingsPath.getFileName().toString().toLowerCase(Locale.ROOT);
        try (var files = Files.list(settingsPath.getParent())) {
            return Math.toIntExact(files.filter(path -> {
                String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
                return !name.equals(settingsName) && (name.contains("settings") || name.endsWith(".bak")
                        || name.endsWith(".backup") || name.endsWith(".old") || name.endsWith(".orig") || name.endsWith("~"));
            }).count());
        }
    }

    static Path createTempFile(Path folder) throws IOException {
        if (Files.getFileAttributeView(folder, PosixFileAttributeView.class, NOFOLLOW_LINKS) != null) {
            return Files.createTempFile(folder, ".audatty-settings-", ".tmp",
                    java.nio.file.attribute.PosixFilePermissions.asFileAttribute(EnumSet.of(
                            PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE)));
        }
        return Files.createTempFile(folder, ".audatty-settings-", ".tmp");
    }
}
