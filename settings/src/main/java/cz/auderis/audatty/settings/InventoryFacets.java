package cz.auderis.audatty.settings;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Read-only inventory facet projection with source and operator provenance. */
public final class InventoryFacets {
    public enum Origin { NONE, SOURCE, OPERATOR }
    public enum Freshness { UNKNOWN, FRESH, STALE }
    public enum State { UNSET, UNKNOWN, FRESH, STALE }

    public record Observation(InventoryFacet.Value value, Origin origin, Freshness freshness) {
        public Observation {
            Objects.requireNonNull(origin);
            Objects.requireNonNull(freshness);
        }

        public State state() {
            if (origin == Origin.NONE) {
                return State.UNSET;
            }
            if (value == null) {
                return State.UNKNOWN;
            }
            return switch (freshness) {
                case UNKNOWN -> State.UNKNOWN;
                case FRESH -> State.FRESH;
                case STALE -> State.STALE;
            };
        }
    }

    private static final Observation UNSET = new Observation(null, Origin.NONE, Freshness.UNKNOWN);
    private static final InventoryFacets EMPTY = new InventoryFacets(Map.of(), null);

    private final Map<InventoryFacet, Observation> source;
    private final Observation operatorEnvironment;

    private InventoryFacets(Map<InventoryFacet, Observation> source, Observation operatorEnvironment) {
        this.source = Map.copyOf(source);
        this.operatorEnvironment = operatorEnvironment;
    }

    public static InventoryFacets empty() {
        return EMPTY;
    }

    public static InventoryFacets fromSource(
            Map<String, List<String>> values,
            Set<String> invalidDescriptorIds,
            Freshness freshness,
            InventoryFacet.Environment operatorEnvironment
    ) {
        Objects.requireNonNull(freshness);
        var source = new EnumMap<InventoryFacet, Observation>(InventoryFacet.class);
        for (var facet : InventoryFacet.values()) {
            if (invalidDescriptorIds.contains(facet.id())) {
                source.put(facet, new Observation(null, Origin.SOURCE, freshness));
            } else if (values.containsKey(facet.id())) {
                try {
                    source.put(facet, new Observation(facet.parseValues(values.get(facet.id())), Origin.SOURCE, freshness));
                } catch (IllegalArgumentException exception) {
                    source.put(facet, new Observation(null, Origin.SOURCE, freshness));
                }
            }
        }
        var operator = operatorEnvironment == null || operatorEnvironment == InventoryFacet.Environment.UNSPECIFIED
                ? null
                : new Observation(new InventoryFacet.EnvironmentValue(operatorEnvironment), Origin.OPERATOR, Freshness.FRESH);
        return new InventoryFacets(source, operator);
    }

    public Observation source(InventoryFacet facet) {
        return source.getOrDefault(facet, UNSET);
    }

    public Observation effective(InventoryFacet facet) {
        return facet == InventoryFacet.ENVIRONMENT && operatorEnvironment != null
                ? operatorEnvironment : source(facet);
    }

    public boolean matches(InventoryFacet.Condition condition) {
        Observation observation = effective(InventoryFacet.byId(condition.descriptorId()).orElseThrow());
        return observation.state() == condition.state()
                && (condition.value().isEmpty() || observation.value() != null
                && observation.value().serializedValues().contains(condition.value()));
    }
}
