package cz.auderis.audatty.app;

import cz.auderis.audatty.settings.ConfigurationTree;
import cz.auderis.audatty.settings.EffectiveConnectionExplanation.ProfileIdentity;
import cz.auderis.audatty.settings.OrganizationSettings;
import cz.auderis.audatty.settings.PlatformCatalog;
import cz.auderis.audatty.settings.PlatformChoice;
import cz.auderis.audatty.settings.ScopedInputSequences;
import cz.auderis.audatty.settings.TagDefinition;
import cz.auderis.audatty.settings.TagPlatform;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Decides what to offer for a detected release, and makes the approved change. It has no Swing and no SSH. */
final class PlatformDetection {
    static final String NOT_SUPPORTED = "PLATFORM_NOT_SUPPORTED";
    static final String DETECTION_FAILED = "PLATFORM_DETECTION_FAILED";

    sealed interface Offer {
        /** The connection already has the detected platform. */
        record Matches(TagPlatform platform) implements Offer {}
        /** Assign one of the candidates, or a new tag when there is none, and remove the replaced tags. */
        record Assign(TagPlatform platform, List<TagDefinition> candidates, List<TagDefinition> replaced) implements Offer {}
        /** Give the platform to the tag that already has the suggested name. */
        record Bind(TagPlatform platform, TagDefinition tag, List<TagDefinition> replaced) implements Offer {}
        /** Nothing can be offered; the reason says why. */
        record Manual(String reason) implements Offer {}
    }

    private PlatformDetection() {}

    /** @param release the value of the platform probe, such as {@code rocky 9.4}; empty when it gave none */
    static Offer offer(String release, PlatformChoice current, OrganizationSettings organization, ProfileIdentity profile) {
        if (release.isBlank()) return new Offer.Manual(DETECTION_FAILED);
        var parts = release.split(" ", 2);
        var detected = PlatformCatalog.fromRelease(parts[0], parts.length > 1 ? parts[1] : "").orElse(null);
        if (detected == null) return new Offer.Manual(NOT_SUPPORTED);
        if (current.status() == PlatformChoice.Status.RESOLVED && detected.equals(current.platform())) {
            return new Offer.Matches(detected);
        }
        var direct = organization.membershipIndex().profileTags(profile);
        var replaced = organization.tags().stream()
                .filter(tag -> direct.contains(tag.id()) && tag.platform() != null && !detected.equals(tag.platform()))
                .toList();
        var candidates = organization.tags().stream().filter(tag -> detected.equals(tag.platform()))
                .sorted(Comparator.<TagDefinition, Boolean>comparing(tag -> !direct.contains(tag.id()))
                        .thenComparing(TagDefinition::label, String.CASE_INSENSITIVE_ORDER))
                .toList();
        if (candidates.isEmpty()) {
            var named = organization.tags().stream().filter(tag -> tag.platform() == null
                    && tag.label().equalsIgnoreCase(PlatformCatalog.label(detected))).findFirst();
            if (named.isPresent()) return new Offer.Bind(detected, named.get(), replaced);
        }
        return new Offer.Assign(detected, candidates, replaced);
    }

    /** A tag to create for a platform, under the suggested name or the next free one. */
    static TagDefinition newTag(TagPlatform platform, OrganizationSettings organization) {
        String suggested = PlatformCatalog.label(platform);
        String label = suggested;
        for (int number = 2; taken(organization, label); number++) label = suggested + " " + number;
        return new TagDefinition(UUID.randomUUID().toString(), label, null, null, platform);
    }

    /** Saves the tag, removes the replaced tags from the connection and assigns the tag to it. */
    static OrganizationSettings apply(TagDefinition tag, List<TagDefinition> replaced, OrganizationSettings organization,
                                      ProfileIdentity profile) {
        var updated = organization.withTag(tag);
        var profiles = Set.of(profile);
        for (var previous : replaced) {
            updated = updated.editMemberships(previous.id(), profiles, Set.of(), false, ignored -> true, ignored -> true);
        }
        return updated.editMemberships(tag.id(), profiles, Set.of(), true, ignored -> true, ignored -> true);
    }

    /** What a tag supplies to a connection besides its platform. */
    static List<String> losses(TagDefinition tag, ConfigurationTree tree) {
        var scope = ScopedInputSequences.Scope.tag(tag.id());
        var losses = new ArrayList<String>();
        var sequences = tree.inputSequenceCatalog().entries(scope);
        if (!sequences.isEmpty()) {
            losses.add("input sequences: " + String.join(", ", sequences.stream().map(ScopedInputSequences.Entry::name).toList()));
        }
        var variables = tree.snippetVariables().values(scope);
        if (!variables.isEmpty()) {
            losses.add("variables: " + String.join(", ", variables.keySet().stream().sorted().toList()));
        }
        if (tag.notifications() != null) losses.add("notification settings");
        return List.copyOf(losses);
    }

    private static boolean taken(OrganizationSettings organization, String label) {
        return organization.tags().stream().anyMatch(tag -> tag.label().equalsIgnoreCase(label));
    }
}
