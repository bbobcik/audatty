package cz.auderis.audatty.ssh;

import java.nio.file.attribute.AclEntry;
import java.time.Instant;
import java.util.List;

/** The observed source and destination paths for a reviewed copy. */
public record SftpCopyPlan(SftpLocation sourceDirectory, SftpLocation destinationDirectory, List<Item> items,
                           AccessPolicy destinationAccess, Version sourceRoot, Version destinationRoot) {
    public SftpCopyPlan {
        items = List.copyOf(items);
    }

    public enum Disposition { CREATE, MERGE_DIRECTORY, CONFLICT, SKIP }

    public enum AccessPolicy { POSIX, ACL, VOLUME }

    public enum Reason {
        LINK_OR_SPECIAL, UNSAFE_NAME, TYPE_CONFLICT, SAME_LOCATION, NAME_COLLISION, SOURCE_CHANGED,
        DESTINATION_CHANGED, UNAVAILABLE, FILE_TOO_LARGE, BINARY_FILE, ACCESS_SETTINGS,
        PUBLICATION_UNSUPPORTED, COPY_FAILED, CLEANUP_FAILED, CANCELLED, USER_SKIP
    }

    public record Item(int id, String relativePath, String source, String destination,
                       SftpFileEntry.Kind kind, Version sourceVersion, Version destinationVersion,
                       Disposition disposition, Reason reason) {
        public long size() {
            return sourceVersion == null || kind != SftpFileEntry.Kind.REGULAR ? -1 : sourceVersion.size();
        }
    }

    public record Access(Integer mode, String owner, String group, List<AclEntry> acl) {
        public Access {
            if (acl != null) acl = List.copyOf(acl);
        }
    }

    public record Version(SftpFileEntry.Kind kind, long size, Instant modified, Object identity, Access access) {}

    public record Proof(String sourceSha256, String destinationSha256) {}

    public record Comparison(String sourceText, String destinationText, Proof proof, Reason reason) {
        public static Comparison unavailable(Reason reason) {
            return new Comparison(null, null, null, reason);
        }
    }
}
