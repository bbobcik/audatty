package cz.auderis.audatty.settings;

import cz.auderis.audatty.settings.EffectiveConnectionExplanation.ProfileIdentity;
import cz.auderis.audatty.settings.TagReference.Kind;
import cz.auderis.audatty.settings.ViewOrganization.ReferenceRepair;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ViewOrganizationTest {
    private static final ProfileIdentity LOCAL = new ProfileIdentity("internal", "shared");
    private static final ProfileIdentity IMPORTED = new ProfileIdentity("file", "shared");
    private static final GroupIdentity LOCAL_GROUP = new GroupIdentity("internal", "group");
    private static final GroupIdentity IMPORTED_GROUP = new GroupIdentity("file", "group");
    private static final Set<String> CATALOG = Set.of("prod", "db", "legacy", "blocked");

    @ParameterizedTest
    @MethodSource("structuredChoices")
    void shouldUseExactSourceQualifiedReferences(ProfileIdentity profile, GroupIdentity group, Set<String> tags,
                                                 boolean expected) {
        var query = new InventoryQuery(Set.of("prod", "db"), Set.of("blocked"), Set.of("internal", "other"), "db",
                Set.of(LOCAL), Set.of(), Set.of(), List.of(), Set.of(LOCAL_GROUP));
        var row = new InventoryRow(profile, tags, InventoryFacets.empty(), Set.of(group));
        assertThat(ViewOrganization.empty().index(CATALOG).matchesStructured(query, row)).isEqualTo(expected);
    }

    private static Stream<Arguments> structuredChoices() {
        return Stream.of(
                Arguments.of(LOCAL, LOCAL_GROUP, Set.of("prod", "db"), true),
                Arguments.of(IMPORTED, IMPORTED_GROUP, Set.of("prod", "db"), false),
                Arguments.of(LOCAL, IMPORTED_GROUP, Set.of("prod", "db"), false),
                Arguments.of(LOCAL, LOCAL_GROUP, Set.of("prod"), false),
                Arguments.of(LOCAL, LOCAL_GROUP, Set.of("prod", "db", "blocked"), false));
    }

    @Test
    void shouldRoundTripViewsAndKeepUnresolvedFavorites() throws Exception {
        var query = new InventoryQuery(Set.of("prod"), Set.of("legacy"), Set.of("internal", "file"), " ops ",
                Set.of(LOCAL), Set.of("database"), Set.of(), List.of(InventoryFacet.parseShorthand("role::database")),
                Set.of(LOCAL_GROUP));
        var original = new ViewOrganization(List.of(new SavedInventoryView("view", "Production", query)),
                Set.of(LOCAL, IMPORTED), Map.of("db", "prod"),
                List.of(new NamedTagPredicate("database", "Database", Set.of("db"), null, null, null)));
        var mapper = new SettingsJsonMapper().objectMapper();
        var loaded = mapper.readValue(mapper.writeValueAsBytes(original), ViewOrganization.class);

        assertThat(loaded).isEqualTo(original);
        assertThat(loaded.views().getFirst().query().text()).isEqualTo("ops");
        assertThat(loaded.missingFavorites(Set.of(LOCAL))).containsExactly(IMPORTED);
        assertThat(loaded.favorites()).containsExactly(IMPORTED, LOCAL);
    }

    @Test
    void shouldPreviewChangedMembershipAndViewAfterMovingATag() {
        var query = new InventoryQuery(Set.of("prod"), null, null, null, null, null, null, null);
        var original = ViewOrganization.empty().withView(new SavedInventoryView("view", "Production", query));
        var row = new InventoryRow(LOCAL, Set.of("db"), InventoryFacets.empty());
        var preview = original.previewParent("db", "prod", CATALOG, List.of(row));

        assertThat(preview.affectedProfiles()).containsExactly(LOCAL);
        assertThat(preview.affectedViews()).containsExactly("view");
        assertThat(preview.candidate().index(CATALOG).effectiveTags(row.tagIds())).containsExactly("db", "prod");
        assertThat(original.index(CATALOG).effectiveTags(row.tagIds())).containsExactly("db");
    }

    @ParameterizedTest
    @MethodSource("cycles")
    void shouldRejectCyclesEvenThroughExclusions(ViewOrganization candidate, String description) {
        assertThatThrownBy(() -> candidate.validate(CATALOG))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(description).hasMessageContaining("cycle");
    }

    private static Stream<Arguments> cycles() {
        var parents = new ViewOrganization(null, null, Map.of("prod", "db", "db", "prod"), null);
        var predicates = ViewOrganization.empty()
                .withPredicate(new NamedTagPredicate("db", "Databases", Set.of("db"), null, Set.of("recent"), null))
                .withPredicate(new NamedTagPredicate("recent", "Recent", Set.of("legacy"), null, null, Set.of("db")));
        return Stream.of(Arguments.of(parents, "Tag parent"), Arguments.of(predicates, "Named predicate"));
    }

    @ParameterizedTest
    @MethodSource("exclusionClauses")
    void shouldKeepUnresolvedNegativeClausesFromBroadeningAView(InventoryQuery query, TagReference unresolved) {
        var index = ViewOrganization.empty()
                .withPredicate(new NamedTagPredicate("predicate", "Old", null, Set.of("missing"), null, null))
                .index(CATALOG);
        assertThat(index.unresolvedReferences(query)).containsExactly(unresolved);
        assertThat(index.matchesStructured(query, new InventoryRow(LOCAL, Set.of(), InventoryFacets.empty()))).isFalse();
    }

    private static Stream<Arguments> exclusionClauses() {
        return Stream.of(
                Arguments.of(new InventoryQuery(null, Set.of("missing"), null, null, null, null, null, null),
                        new TagReference(Kind.TAG, "missing")),
                Arguments.of(new InventoryQuery(null, null, null, null, null, null, Set.of("predicate"), null),
                        new TagReference(Kind.TAG, "missing")),
                Arguments.of(new InventoryQuery(null, null, null, null, null, null, Set.of("missing"), null),
                        new TagReference(Kind.PREDICATE, "missing")));
    }

    @Test
    void shouldEvaluateAncestorAndNestedPredicatesTogether() {
        var original = new ViewOrganization(null, null, Map.of("db", "prod"), List.of(
                new NamedTagPredicate("selected", "Selected", Set.of("prod"), null, null, Set.of("historical")),
                new NamedTagPredicate("historical", "Historical", null, null, Set.of("retired"), null),
                new NamedTagPredicate("retired", "Retired", Set.of("legacy"), null, null, null)));
        var query = new InventoryQuery(null, null, null, null, null, Set.of("selected"), null, null);
        var filter = original.index(CATALOG).filter(query);

        assertThat(filter.test(new InventoryRow(LOCAL, Set.of("db"), InventoryFacets.empty()))).isTrue();
        assertThat(filter.test(new InventoryRow(LOCAL, Set.of("db", "legacy"), InventoryFacets.empty()))).isFalse();
    }

    @Test
    void shouldRequireExplicitRepairsAcrossHierarchyAndDependentPredicates() {
        var query = new InventoryQuery(null, null, null, null, null, Set.of("database"), null, null);
        var original = new ViewOrganization(List.of(new SavedInventoryView("view", "Databases", query)), null,
                Map.of("db", "prod"), List.of(new NamedTagPredicate("database", "Database", Set.of("prod"), null, null, null)));
        var direct = original.dependencies(Kind.TAG, "prod");
        var indirect = original.dependencies(Kind.PREDICATE, "database");
        assertThat(direct).extracting(ViewOrganization.ReferenceUse::kind)
                .containsExactly(ViewOrganization.OwnerKind.PREDICATE, ViewOrganization.OwnerKind.CHILD_TAG);
        assertThatThrownBy(() -> original.removeReference(Kind.TAG, "prod",
                Map.of(direct.get(0), ReferenceRepair.deleteOwner(), direct.get(1), ReferenceRepair.removeClause())))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Databases");

        var repaired = original.removeReference(Kind.TAG, "prod", Map.of(
                direct.get(0), ReferenceRepair.deleteOwner(),
                direct.get(1), ReferenceRepair.replaceWith("legacy"),
                indirect.getFirst(), ReferenceRepair.removeClause()));
        repaired.validate(Set.of("db", "legacy", "blocked"));
        assertThat(repaired.tagParents()).containsExactlyEntriesOf(Map.of("db", "legacy"));
        assertThat(repaired.views().getFirst().query()).isEqualTo(InventoryQuery.empty());
        assertThat(repaired.namedPredicates()).isEmpty();
        assertThat(original.views().getFirst().query()).isEqualTo(query);
    }
}
