package cz.auderis.audatty.settings;

import cz.auderis.audatty.settings.EffectiveConnectionExplanation.ProfileIdentity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/** The local saved views, favorites, and relationships between stable tag and predicate IDs. */
public record ViewOrganization(
        List<SavedInventoryView> views,
        Set<ProfileIdentity> favorites,
        Map<String, String> tagParents,
        List<NamedTagPredicate> namedPredicates
) {
    public enum OwnerKind { VIEW, PREDICATE, CHILD_TAG }
    public enum RepairAction { REPLACE, REMOVE_CLAUSE, DELETE_OWNER }

    public record ReferenceUse(OwnerKind kind, String id, String label, TagReference reference) { }

    public record ReferenceRepair(RepairAction action, String replacementId) {
        public ReferenceRepair {
            Objects.requireNonNull(action);
            if (action == RepairAction.REPLACE) {
                TagReference.requireId(replacementId);
            } else if (replacementId != null) {
                throw new IllegalArgumentException("A replacement ID requires a replacement repair");
            }
        }

        public static ReferenceRepair replaceWith(String id) {
            return new ReferenceRepair(RepairAction.REPLACE, id);
        }

        public static ReferenceRepair removeClause() {
            return new ReferenceRepair(RepairAction.REMOVE_CLAUSE, null);
        }

        public static ReferenceRepair deleteOwner() {
            return new ReferenceRepair(RepairAction.DELETE_OWNER, null);
        }
    }

    public record HierarchyPreview(ViewOrganization candidate, Set<ProfileIdentity> affectedProfiles,
                                   Set<String> affectedViews) { }

    private static final Comparator<ProfileIdentity> PROFILE_ORDER =
            Comparator.comparing(ProfileIdentity::sourceId).thenComparing(ProfileIdentity::profileId);

    public ViewOrganization {
        views = sortedRecords(views, SavedInventoryView::id, SavedInventoryView::label);
        namedPredicates = sortedRecords(namedPredicates, NamedTagPredicate::id, NamedTagPredicate::label);
        if (favorites != null) {
            favorites.forEach(TagReference::requireProfileKey);
        }
        favorites = sortedProfiles(favorites == null ? Set.of() : favorites);
        var parents = new TreeMap<String, String>();
        if (tagParents != null) {
            tagParents.forEach((child, parent) -> {
                TagReference.requireId(child);
                TagReference.requireId(parent);
                parents.put(child, parent);
            });
        }
        tagParents = Collections.unmodifiableMap(parents);
    }

    public static ViewOrganization empty() {
        return new ViewOrganization(null, null, null, null);
    }

    public InventoryIndex index(Set<String> catalogTagIds) {
        return new InventoryIndex(catalogTagIds, this);
    }

    /** Validates an edit candidate against the complete tag catalog. */
    public void validate(Set<String> catalogTagIds) {
        var index = index(catalogTagIds);
        for (var predicate : namedPredicates) {
            if (!index.unresolvedReferences(predicate).isEmpty()) {
                throw new IllegalArgumentException("Repair unresolved references in predicate " + predicate.label());
            }
        }
        for (var view : views) {
            if (!index.unresolvedReferences(view.query()).isEmpty()) {
                throw new IllegalArgumentException("Repair unresolved references in view " + view.label());
            }
        }
    }

    public ViewOrganization withView(SavedInventoryView view) {
        return new ViewOrganization(upsert(views, view, SavedInventoryView::id), favorites, tagParents, namedPredicates);
    }

    public ViewOrganization withoutView(String id) {
        return new ViewOrganization(views.stream().filter(view -> !view.id().equals(id)).toList(),
                favorites, tagParents, namedPredicates);
    }

    public ViewOrganization withFavorite(ProfileIdentity identity, boolean favorite) {
        var updated = new LinkedHashSet<>(favorites);
        if (favorite) {
            updated.add(identity);
        } else {
            updated.remove(identity);
        }
        return new ViewOrganization(views, updated, tagParents, namedPredicates);
    }

    public Set<ProfileIdentity> missingFavorites(Set<ProfileIdentity> available) {
        var missing = new LinkedHashSet<>(favorites);
        missing.removeAll(available);
        return Collections.unmodifiableSet(missing);
    }

    public ViewOrganization withPredicate(NamedTagPredicate predicate) {
        return new ViewOrganization(views, favorites, tagParents,
                upsert(namedPredicates, predicate, NamedTagPredicate::id));
    }

    public List<ReferenceUse> dependencies(TagReference.Kind kind, String id) {
        var reference = new TagReference(kind, id);
        var result = new ArrayList<ReferenceUse>();
        for (var view : views) {
            if (TagReferenceClauses.of(view.query()).contains(reference)) {
                result.add(new ReferenceUse(OwnerKind.VIEW, view.id(), view.label(), reference));
            }
        }
        for (var predicate : namedPredicates) {
            if (TagReferenceClauses.of(predicate).contains(reference)) {
                result.add(new ReferenceUse(OwnerKind.PREDICATE, predicate.id(), predicate.label(), reference));
            }
        }
        if (kind == TagReference.Kind.TAG) {
            tagParents.forEach((child, parent) -> {
                if (parent.equals(id)) {
                    result.add(new ReferenceUse(OwnerKind.CHILD_TAG, child, child, reference));
                }
            });
        }
        return List.copyOf(result);
    }

    /**
     * Builds a candidate after an explicit repair for each direct dependency.
     * Deleting a referenced predicate owner requires repairs for its dependencies in the same review.
     */
    public ViewOrganization removeReference(TagReference.Kind kind, String id, Map<ReferenceUse, ReferenceRepair> repairs) {
        var target = new TagReference(kind, id);
        var deletions = new LinkedHashSet<TagReference>();
        deletions.add(target);
        var pending = new ArrayList<>(deletions);
        var reviewed = new LinkedHashSet<ReferenceUse>();
        for (int next = 0; next < pending.size(); next++) {
            var deletion = pending.get(next);
            for (var use : dependencies(deletion.kind(), deletion.id())) {
                var repair = repairs.get(use);
                if (repair == null) {
                    throw new IllegalArgumentException("Choose a repair for " + use.label());
                }
                reviewed.add(use);
                if (use.kind() == OwnerKind.PREDICATE && repair.action() == RepairAction.DELETE_OWNER) {
                    var owner = new TagReference(TagReference.Kind.PREDICATE, use.id());
                    if (deletions.add(owner)) {
                        pending.add(owner);
                    }
                }
            }
        }
        if (!reviewed.equals(repairs.keySet())) {
            throw new IllegalArgumentException("Review the current dependency list before deleting");
        }

        var remainingViews = new LinkedHashMap<String, SavedInventoryView>();
        views.forEach(view -> remainingViews.put(view.id(), view));
        var remainingPredicates = new LinkedHashMap<String, NamedTagPredicate>();
        namedPredicates.forEach(predicate -> remainingPredicates.put(predicate.id(), predicate));
        var parents = new TreeMap<>(tagParents);
        for (var deletion : deletions) {
            switch (deletion.kind()) {
                case TAG -> parents.remove(deletion.id());
                case PREDICATE -> remainingPredicates.remove(deletion.id());
            }
        }
        for (var use : reviewed) {
            var repair = repairs.get(use);
            if (repair.action() == RepairAction.REPLACE
                    && deletions.contains(new TagReference(use.reference().kind(), repair.replacementId()))) {
                throw new IllegalArgumentException("Choose a replacement that will remain after deletion");
            }
            switch (use.kind()) {
                case VIEW -> repairOwner(remainingViews, use, repair, view -> new SavedInventoryView(view.id(), view.label(),
                        TagReferenceClauses.of(view.query()).replace(use.reference(), repair.replacementId()).applyTo(view.query())));
                case PREDICATE -> repairOwner(remainingPredicates, use, repair, predicate ->
                        TagReferenceClauses.of(predicate).replace(use.reference(), repair.replacementId()).applyTo(predicate));
                case CHILD_TAG -> repairChild(parents, use, repair);
            }
        }
        return new ViewOrganization(List.copyOf(remainingViews.values()), favorites, parents,
                List.copyOf(remainingPredicates.values()));
    }

    public HierarchyPreview previewParent(String tagId, String parentId, Set<String> catalogTagIds,
                                          Collection<InventoryRow> rows) {
        return previewParent(tagId, parentId, catalogTagIds, rows, (query, row) -> true);
    }

    public HierarchyPreview previewParent(String tagId, String parentId, Set<String> catalogTagIds,
                                          Collection<InventoryRow> rows, BiPredicate<InventoryQuery, InventoryRow> textMatches) {
        if (!catalogTagIds.contains(tagId)) {
            throw new IllegalArgumentException("Select an existing tag to move");
        }
        var parents = new TreeMap<>(tagParents);
        if (parentId == null) {
            parents.remove(tagId);
        } else {
            parents.put(tagId, parentId);
        }
        var candidate = new ViewOrganization(views, favorites, parents, namedPredicates);
        candidate.validate(catalogTagIds);
        var before = index(catalogTagIds);
        var after = candidate.index(catalogTagIds);
        var affectedRows = rows.stream()
                .filter(row -> !before.effectiveTags(row.tagIds()).equals(after.effectiveTags(row.tagIds())))
                .toList();
        var affectedViews = new TreeSet<String>();
        for (var view : views) {
            Predicate<InventoryRow> oldFilter = before.filter(view.query());
            Predicate<InventoryRow> newFilter = after.filter(view.query());
            if (affectedRows.stream().anyMatch(row -> textMatches.test(view.query(), row)
                    && oldFilter.test(row) != newFilter.test(row))) {
                affectedViews.add(view.id());
            }
        }
        return new HierarchyPreview(candidate, sortedProfiles(affectedRows.stream().map(InventoryRow::identity).toList()),
                Collections.unmodifiableSet(affectedViews));
    }

    private static void repairChild(Map<String, String> parents, ReferenceUse use, ReferenceRepair repair) {
        switch (repair.action()) {
            case REMOVE_CLAUSE -> parents.remove(use.id());
            case REPLACE -> parents.put(use.id(), repair.replacementId());
            case DELETE_OWNER -> throw new IllegalArgumentException("Choose a parent or move the child to the top level");
        }
    }

    private static <T> void repairOwner(Map<String, T> remaining, ReferenceUse use, ReferenceRepair repair,
                                        UnaryOperator<T> repairClause) {
        if (repair.action() == RepairAction.DELETE_OWNER) {
            remaining.remove(use.id());
        } else {
            remaining.computeIfPresent(use.id(), (id, owner) -> repairClause.apply(owner));
        }
    }

    private static <T> List<T> upsert(List<T> items, T updated, Function<T, String> id) {
        var result = new ArrayList<>(items);
        result.removeIf(item -> id.apply(item).equals(id.apply(updated)));
        result.add(updated);
        return result;
    }

    private static <T> List<T> sortedRecords(List<T> items, Function<T, String> id, Function<T, String> label) {
        if (items == null) {
            return List.of();
        }
        var ids = new LinkedHashSet<String>();
        var labels = new LinkedHashSet<String>();
        for (T item : items) {
            if (!ids.add(id.apply(item))) {
                throw new IllegalArgumentException("Each saved view or predicate must have a distinct ID");
            }
            if (!labels.add(label.apply(item).toLowerCase(Locale.ROOT))) {
                throw new IllegalArgumentException("Choose a distinct name");
            }
        }
        return items.stream().sorted(Comparator.comparing(label, String.CASE_INSENSITIVE_ORDER).thenComparing(id)).toList();
    }

    private static Set<ProfileIdentity> sortedProfiles(Collection<ProfileIdentity> profiles) {
        var ordered = new TreeSet<>(PROFILE_ORDER);
        ordered.addAll(profiles);
        return Collections.unmodifiableSet(ordered);
    }
}
