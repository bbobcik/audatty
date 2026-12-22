package cz.auderis.audatty.settings;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The platform that applies to one connection, with the tags that decided it.
 * A connection has at most one platform, and values of two platforms are never mixed.
 *
 * @param platform the platform of the named tags; null when there is none or when they disagree
 * @param tagIds the tags that supplied the platform, or that prevent one from applying
 */
public record PlatformChoice(Status status, TagPlatform platform, List<String> tagIds) {
    public enum Status { NONE, RESOLVED, AMBIGUOUS, UNRECOGNIZED }

    public PlatformChoice {
        Objects.requireNonNull(status);
        tagIds = List.copyOf(tagIds);
    }

    public static PlatformChoice none() {
        return new PlatformChoice(Status.NONE, null, List.of());
    }

    public Map<String, String> values() {
        return status == Status.RESOLVED ? PlatformCatalog.values(platform) : Map.of();
    }

    /** Decides between tags of one rank that all state a platform. */
    static PlatformChoice among(List<TagDefinition> tags) {
        var unrecognized = tags.stream().filter(tag -> !PlatformCatalog.recognizes(tag.platform())).toList();
        if (!unrecognized.isEmpty()) {
            return new PlatformChoice(Status.UNRECOGNIZED, unrecognized.getFirst().platform(), ids(unrecognized));
        }
        var candidates = preferUbuntu(tags);
        candidates = preferVersions(candidates);
        boolean agreed = candidates.stream().map(tag -> identity(tag.platform())).distinct().count() == 1;
        return agreed ? new PlatformChoice(Status.RESOLVED, candidates.getFirst().platform(), ids(candidates))
                : new PlatformChoice(Status.AMBIGUOUS, null, ids(candidates));
    }

    // Ubuntu is a Debian derivative, so a server tagged with both is an Ubuntu server.
    private static List<TagDefinition> preferUbuntu(List<TagDefinition> tags) {
        boolean ubuntu = tags.stream().anyMatch(tag -> "ubuntu".equals(tag.platform().id()));
        return ubuntu ? tags.stream().filter(tag -> !"debian".equals(tag.platform().id())).toList() : tags;
    }

    private static List<TagDefinition> preferVersions(List<TagDefinition> tags) {
        return tags.stream().filter(tag -> versioned(tag.platform()) || tags.stream().noneMatch(other ->
                other.platform().id().equals(tag.platform().id()) && versioned(other.platform()))).toList();
    }

    private static boolean versioned(TagPlatform platform) {
        return PlatformCatalog.versionState(platform) != PlatformCatalog.VersionState.MISSING;
    }

    private static TagPlatform identity(TagPlatform platform) {
        return new TagPlatform(platform.id(), versioned(platform) ? platform.version() : null);
    }

    private static List<String> ids(List<TagDefinition> tags) {
        return tags.stream().map(TagDefinition::id).toList();
    }
}
