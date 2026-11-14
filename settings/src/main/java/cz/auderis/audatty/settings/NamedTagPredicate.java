package cz.auderis.audatty.settings;

import java.util.Set;

/** A named conjunction of included and excluded tag or predicate references. */
public record NamedTagPredicate(
        String id,
        String label,
        Set<String> includedTags,
        Set<String> excludedTags,
        Set<String> includedPredicates,
        Set<String> excludedPredicates
) {
    public NamedTagPredicate {
        TagReference.requireId(id);
        label = TagReference.requireLabel(label);
        includedTags = TagReference.ids(includedTags);
        excludedTags = TagReference.ids(excludedTags);
        includedPredicates = TagReference.ids(includedPredicates);
        excludedPredicates = TagReference.ids(excludedPredicates);
    }
}
