package cz.auderis.audatty.settings;

import cz.auderis.audatty.settings.InventoryFacet.Condition;
import cz.auderis.audatty.settings.InventoryFacet.Environment;
import cz.auderis.audatty.settings.InventoryFacets.Freshness;
import cz.auderis.audatty.settings.InventoryFacets.Origin;
import cz.auderis.audatty.settings.InventoryFacets.State;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InventoryFacetsTest {
    private static final String ENVIRONMENT = "inventory.environment";
    private static final String SITE = "inventory.site";

    @ParameterizedTest
    @MethodSource("observations")
    void shouldDistinguishUnsetUnknownFreshAndStale(Map<String, List<String>> values, Set<String> invalid,
                                                    Freshness freshness, State expected) {
        var facets = InventoryFacets.fromSource(values, invalid, freshness, null);
        assertThat(facets.effective(InventoryFacet.SITE).state()).isEqualTo(expected);
        assertThat(facets.matches(new Condition(SITE, expected, ""))).isTrue();
        assertThat(facets.matches(new Condition(SITE, State.FRESH, "Prague"))).isEqualTo(expected == State.FRESH);
    }

    private static Stream<Arguments> observations() {
        return Stream.of(
                Arguments.of(Map.of(), Set.of(), Freshness.FRESH, State.UNSET),
                Arguments.of(Map.of(SITE, List.of("Prague", "Brno")), Set.of(), Freshness.FRESH, State.UNKNOWN),
                Arguments.of(Map.of(), Set.of(SITE), Freshness.STALE, State.UNKNOWN),
                Arguments.of(Map.of(SITE, List.of("Prague")), Set.of(), Freshness.UNKNOWN, State.UNKNOWN),
                Arguments.of(Map.of(SITE, List.of(" Prague ")), Set.of(), Freshness.FRESH, State.FRESH),
                Arguments.of(Map.of(SITE, List.of("Prague")), Set.of(), Freshness.STALE, State.STALE));
    }

    @Test
    void shouldKeepOperatorAndSourceEnvironmentWithTheirProvenance() {
        var facets = InventoryFacets.fromSource(Map.of(ENVIRONMENT, List.of("test")), Set.of(),
                Freshness.STALE, Environment.PRODUCTION);

        assertThat(facets.effective(InventoryFacet.ENVIRONMENT).origin()).isEqualTo(Origin.OPERATOR);
        assertThat(facets.source(InventoryFacet.ENVIRONMENT)).isEqualTo(new InventoryFacets.Observation(
                new InventoryFacet.EnvironmentValue(Environment.TEST), Origin.SOURCE, Freshness.STALE));
        assertThat(facets.matches(InventoryFacet.parseShorthand("env::prod"))).isTrue();
        assertThat(facets.matches(new Condition(ENVIRONMENT, State.STALE, "TEST"))).isFalse();
    }

    @Test
    void shouldUseAnUnorderedSetOfNormalizedRoles() {
        var facets = InventoryFacets.fromSource(Map.of("system.role", List.of("web", " database ", "web")),
                Set.of(), Freshness.FRESH, null);

        assertThat(facets.effective(InventoryFacet.ROLE).value())
                .isEqualTo(new InventoryFacet.RoleValues(List.of("database", "web")));
        assertThat(facets.matches(InventoryFacet.parseShorthand("role::database"))).isTrue();
        assertThat(facets.matches(InventoryFacet.parseShorthand("role::cache"))).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"site::", "env::live", "other::example", "site::Prague::Czechia"})
    void shouldRejectInvalidShorthand(String input) {
        assertThatThrownBy(() -> InventoryFacet.parseShorthand(input)).isInstanceOf(IllegalArgumentException.class);
    }
}
