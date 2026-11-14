package cz.auderis.audatty.settings;

import java.security.MessageDigest;

/** An inventory of legacy settings, bound to the reviewed version of the file. */
public final class LegacyCredentialReport {
    private final byte[] revision;
    private final int sensitiveEntries;
    private final boolean mcpToken;
    private final int reviewFields;
    private final int matchingFields;
    private final int backups;
    private final boolean privateAccess;

    LegacyCredentialReport(byte[] revision, int sensitiveEntries, boolean mcpToken, int reviewFields,
                           int matchingFields, int backups, boolean privateAccess) {
        this.revision = revision;
        this.sensitiveEntries = sensitiveEntries;
        this.mcpToken = mcpToken;
        this.reviewFields = reviewFields;
        this.matchingFields = matchingFields;
        this.backups = backups;
        this.privateAccess = privateAccess;
    }

    boolean matches(LegacyCredentialReport current) {
        return MessageDigest.isEqual(revision, current.revision);
    }

    public int sensitiveEntries() { return sensitiveEntries; }
    public boolean mcpToken() { return mcpToken; }
    public int reviewFields() { return reviewFields; }
    public int matchingFields() { return matchingFields; }
    public int backups() { return backups; }
    public boolean privateAccess() { return privateAccess; }

    public boolean pending() {
        return sensitiveEntries != 0 || mcpToken;
    }

    public boolean canMigrate() {
        return pending() && privateAccess && backups == 0 && matchingFields == 0;
    }
}
