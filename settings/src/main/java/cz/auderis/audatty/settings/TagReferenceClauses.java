package cz.auderis.audatty.settings;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

record TagReferenceClauses(
        Set<String> includedTags, Set<String> excludedTags, Set<String> includedPredicates, Set<String> excludedPredicates
) {
    static TagReferenceClauses of(InventoryQuery query) {
        return new TagReferenceClauses(query.includedTags(), query.excludedTags(),
                query.includedPredicates(), query.excludedPredicates());
    }

    static TagReferenceClauses of(NamedTagPredicate predicate) {
        return new TagReferenceClauses(predicate.includedTags(), predicate.excludedTags(),
                predicate.includedPredicates(), predicate.excludedPredicates());
    }

    Set<String> tags() {
        return union(includedTags, excludedTags);
    }

    Set<String> predicates() {
        return union(includedPredicates, excludedPredicates);
    }

    boolean contains(TagReference reference) {
        return switch (reference.kind()) {
            case TAG -> includedTags.contains(reference.id()) || excludedTags.contains(reference.id());
            case PREDICATE -> includedPredicates.contains(reference.id()) || excludedPredicates.contains(reference.id());
        };
    }

    boolean matches(Set<String> tags, Set<String> predicates) {
        return tags.containsAll(includedTags) && excludedTags.stream().noneMatch(tags::contains)
                && predicates.containsAll(includedPredicates) && excludedPredicates.stream().noneMatch(predicates::contains);
    }

    TagReferenceClauses replace(TagReference reference, String replacement) {
        return switch (reference.kind()) {
            case TAG -> new TagReferenceClauses(
                    replace(includedTags, reference.id(), replacement), replace(excludedTags, reference.id(), replacement),
                    includedPredicates, excludedPredicates);
            case PREDICATE -> new TagReferenceClauses(includedTags, excludedTags,
                    replace(includedPredicates, reference.id(), replacement),
                    replace(excludedPredicates, reference.id(), replacement));
        };
    }

    InventoryQuery applyTo(InventoryQuery query) {
        return new InventoryQuery(includedTags, excludedTags, query.sourceIds(), query.text(), query.profiles(),
                includedPredicates, excludedPredicates, query.facets(), query.groups());
    }

    NamedTagPredicate applyTo(NamedTagPredicate predicate) {
        return new NamedTagPredicate(predicate.id(), predicate.label(),
                includedTags, excludedTags, includedPredicates, excludedPredicates);
    }

    private static Set<String> replace(Set<String> ids, String removed, String replacement) {
        var updated = new LinkedHashSet<>(ids);
        if (updated.remove(removed) && replacement != null) {
            updated.add(replacement);
        }
        return updated;
    }

    private static Set<String> union(Set<String> first, Set<String> second) {
        return Stream.concat(first.stream(), second.stream()).collect(Collectors.toCollection(LinkedHashSet::new));
    }
}
