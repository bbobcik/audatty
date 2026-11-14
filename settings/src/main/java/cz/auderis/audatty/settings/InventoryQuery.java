package cz.auderis.audatty.settings;

import cz.auderis.audatty.settings.EffectiveConnectionExplanation.ProfileIdentity;

import java.util.List;
import java.util.Set;

/** Persisted selection criteria, with text interpreted by the finder's existing fuzzy ranking. */
public record InventoryQuery(
        Set<String> includedTags,
        Set<String> excludedTags,
        Set<String> sourceIds,
        String text,
        Set<ProfileIdentity> profiles,
        Set<String> includedPredicates,
        Set<String> excludedPredicates,
        List<InventoryFacet.Condition> facets,
        Set<GroupIdentity> groups
) {
    public InventoryQuery {
        includedTags = TagReference.ids(includedTags);
        excludedTags = TagReference.ids(excludedTags);
        sourceIds = TagReference.ids(sourceIds);
        text = text == null ? "" : text.strip();
        if (profiles != null) {
            profiles.forEach(TagReference::requireProfileKey);
        }
        profiles = profiles == null ? Set.of() : Set.copyOf(profiles);
        includedPredicates = TagReference.ids(includedPredicates);
        excludedPredicates = TagReference.ids(excludedPredicates);
        facets = facets == null ? List.of() : List.copyOf(facets);
        groups = groups == null ? Set.of() : Set.copyOf(groups);
    }

    public InventoryQuery(Set<String> includedTags, Set<String> excludedTags, Set<String> sourceIds, String text,
                          Set<ProfileIdentity> profiles, Set<String> includedPredicates, Set<String> excludedPredicates,
                          List<InventoryFacet.Condition> facets) {
        this(includedTags, excludedTags, sourceIds, text, profiles, includedPredicates, excludedPredicates, facets, Set.of());
    }

    public static InventoryQuery empty() {
        return new InventoryQuery(null, null, null, null, null, null, null, null);
    }
}
