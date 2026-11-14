package cz.auderis.audatty.settings;

/** Addresses one group within a configuration source, independent of its name and path. */
public record GroupIdentity(String sourceId, String groupId) {
    public GroupIdentity {
        if (sourceId == null || sourceId.isBlank() || groupId == null || groupId.isBlank()) {
            throw new IllegalArgumentException("A group reference requires a source ID and group ID.");
        }
    }
}
