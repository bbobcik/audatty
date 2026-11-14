package cz.auderis.audatty.settings;

import cz.auderis.audatty.settings.EffectiveConnectionExplanation.ProfileIdentity;

import java.util.Objects;
import java.util.Set;

/** Facts supplied by the finder for one current source-qualified profile. */
public record InventoryRow(ProfileIdentity identity, Set<String> tagIds, InventoryFacets facets,
                           Set<GroupIdentity> ancestorGroups) {
    public InventoryRow {
        Objects.requireNonNull(identity);
        tagIds = Set.copyOf(tagIds);
        Objects.requireNonNull(facets);
        ancestorGroups = Set.copyOf(ancestorGroups);
    }

    public InventoryRow(ProfileIdentity identity, Set<String> tagIds, InventoryFacets facets) {
        this(identity, tagIds, facets, Set.of());
    }
}
