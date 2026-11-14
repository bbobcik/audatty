package cz.auderis.audatty.settings;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;

/** Validated and immutable hierarchy and predicate index for a finder snapshot. */
public final class InventoryIndex {
    private final Set<String> tagIds;
    private final Map<String, String> tagParents;
    private final Map<String, TagReferenceClauses> predicates;
    private final List<String> predicateOrder;

    InventoryIndex(Set<String> tagIds, ViewOrganization organization) {
        this.tagIds = TagReference.ids(tagIds);
        tagParents = organization.tagParents();
        var byId = new LinkedHashMap<String, TagReferenceClauses>();
        organization.namedPredicates().forEach(predicate -> byId.put(predicate.id(), TagReferenceClauses.of(predicate)));
        predicates = Collections.unmodifiableMap(byId);
        var tagGraph = new HashMap<String, Set<String>>();
        this.tagIds.forEach(id -> tagGraph.put(id, Set.of()));
        tagParents.forEach((child, parent) -> {
            if (!this.tagIds.contains(child) || !this.tagIds.contains(parent)) {
                throw new IllegalArgumentException("Select existing tags for the hierarchy");
            }
            tagGraph.put(child, Set.of(parent));
        });
        dependencyOrder(tagGraph, "Tag parent");
        var predicateGraph = new LinkedHashMap<String, Set<String>>();
        predicates.forEach((id, clauses) -> predicateGraph.put(id, clauses.predicates()));
        predicateOrder = dependencyOrder(predicateGraph, "Named predicate");
    }

    public Set<String> effectiveTags(Set<String> directAndGroupTags) {
        var result = new TreeSet<String>();
        for (String tag : directAndGroupTags) {
            String current = tag;
            while (current != null && tagIds.contains(current) && result.add(current)) {
                current = tagParents.get(current);
            }
        }
        return Collections.unmodifiableSet(result);
    }

    public Set<TagReference> unresolvedReferences(InventoryQuery query) {
        return unresolvedReferences(TagReferenceClauses.of(query));
    }

    Set<TagReference> unresolvedReferences(NamedTagPredicate predicate) {
        return unresolvedReferences(TagReferenceClauses.of(predicate));
    }

    private Set<TagReference> unresolvedReferences(TagReferenceClauses clauses) {
        var unresolved = new LinkedHashSet<TagReference>();
        resolveReferences(clauses, unresolved);
        return Collections.unmodifiableSet(unresolved);
    }

    private void addMissingTags(TagReferenceClauses clauses, Set<TagReference> unresolved) {
        for (String tag : clauses.tags()) {
            if (!tagIds.contains(tag)) {
                unresolved.add(new TagReference(TagReference.Kind.TAG, tag));
            }
        }
    }

    private Set<String> predicatesUsedBy(TagReferenceClauses clauses, Set<TagReference> unresolved) {
        var needed = new LinkedHashSet<String>();
        var pending = new ArrayList<>(clauses.predicates());
        for (int next = 0; next < pending.size(); next++) {
            String id = pending.get(next);
            var referenced = predicates.get(id);
            if (referenced == null) {
                unresolved.add(new TagReference(TagReference.Kind.PREDICATE, id));
            } else if (needed.add(id)) {
                pending.addAll(referenced.predicates());
            }
        }
        return needed;
    }

    public Predicate<InventoryRow> filter(InventoryQuery query) {
        var clauses = TagReferenceClauses.of(query);
        var unresolved = new LinkedHashSet<TagReference>();
        var needed = resolveReferences(clauses, unresolved);
        if (!unresolved.isEmpty()) {
            return row -> false;
        }
        var orderedPredicates = predicateOrder.stream().filter(needed::contains).toList();
        return row -> matchesStructured(query, clauses, orderedPredicates, row);
    }

    private Set<String> resolveReferences(TagReferenceClauses clauses, Set<TagReference> unresolved) {
        addMissingTags(clauses, unresolved);
        var needed = predicatesUsedBy(clauses, unresolved);
        needed.forEach(id -> addMissingTags(predicates.get(id), unresolved));
        return needed;
    }

    public boolean matchesStructured(InventoryQuery query, InventoryRow row) {
        return filter(query).test(row);
    }

    private boolean matchesStructured(InventoryQuery query, TagReferenceClauses clauses,
                                      List<String> needed, InventoryRow row) {
        if ((!query.sourceIds().isEmpty() && !query.sourceIds().contains(row.identity().sourceId()))
                || (!query.profiles().isEmpty() && !query.profiles().contains(row.identity()))
                || (!query.groups().isEmpty() && Collections.disjoint(query.groups(), row.ancestorGroups()))
                || !query.facets().stream().allMatch(row.facets()::matches)) {
            return false;
        }
        var tags = effectiveTags(row.tagIds());
        var satisfied = new LinkedHashSet<String>();
        for (String id : needed) {
            if (predicates.get(id).matches(tags, satisfied)) {
                satisfied.add(id);
            }
        }
        return clauses.matches(tags, satisfied);
    }

    private static List<String> dependencyOrder(Map<String, Set<String>> graph, String description) {
        var incoming = new HashMap<String, Integer>();
        var dependents = new HashMap<String, List<String>>();
        var ready = new PriorityQueue<String>();
        graph.forEach((id, dependencies) -> {
            int knownDependencies = 0;
            for (String dependency : dependencies) {
                if (graph.containsKey(dependency)) {
                    dependents.computeIfAbsent(dependency, ignored -> new ArrayList<>()).add(id);
                    knownDependencies++;
                }
            }
            incoming.put(id, knownDependencies);
            if (knownDependencies == 0) {
                ready.add(id);
            }
        });
        var ordered = new ArrayList<String>();
        while (!ready.isEmpty()) {
            String id = ready.remove();
            ordered.add(id);
            for (String dependent : dependents.getOrDefault(id, List.of())) {
                if (incoming.merge(dependent, -1, Integer::sum) == 0) {
                    ready.add(dependent);
                }
            }
        }
        if (ordered.size() != graph.size()) {
            throw new IllegalArgumentException(description + " relationships contain a cycle");
        }
        return List.copyOf(ordered);
    }
}
