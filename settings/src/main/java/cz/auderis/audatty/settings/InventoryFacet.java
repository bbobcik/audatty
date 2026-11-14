package cz.auderis.audatty.settings;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/** Registry of the typed fields supported by inventory sources and filters. */
public enum InventoryFacet {
    ENVIRONMENT("inventory.environment", "env", false),
    SITE("inventory.site", "site", false),
    ROLE("system.role", "role", true);

    /** Matches the classifications available to the operator in ExecutionContext. */
    public enum Environment { UNSPECIFIED, DEVELOPMENT, TEST, PRODUCTION }

    public sealed interface Value permits EnvironmentValue, SiteValue, RoleValues {
        List<String> serializedValues();
    }

    public record EnvironmentValue(Environment value) implements Value {
        public EnvironmentValue {
            Objects.requireNonNull(value);
        }

        @Override
        public List<String> serializedValues() {
            return List.of(value.name());
        }
    }

    public record SiteValue(String value) implements Value {
        public SiteValue {
            value = normalize(value);
        }

        @Override
        public List<String> serializedValues() {
            return List.of(value);
        }
    }

    public record RoleValues(List<String> roles) implements Value {
        public RoleValues {
            roles = roles.stream().map(InventoryFacet::normalize).distinct().sorted().toList();
            if (roles.isEmpty()) {
                throw new IllegalArgumentException("At least one role is required");
            }
        }

        @Override
        public List<String> serializedValues() {
            return roles;
        }
    }

    /**
     * A persisted condition. A blank value selects the state alone.
     * The descriptor ID is stable across Java enum and UI label changes.
     */
    public record Condition(String descriptorId, InventoryFacets.State state, String value) {
        public Condition {
            var facet = byId(descriptorId)
                    .orElseThrow(() -> new IllegalArgumentException("Unknown inventory facet descriptor"));
            Objects.requireNonNull(state);
            value = value == null || value.isBlank() ? "" : value;
            if (!value.isEmpty()) {
                if (state == InventoryFacets.State.UNSET || state == InventoryFacets.State.UNKNOWN) {
                    throw new IllegalArgumentException("Unset and unknown conditions cannot include a value");
                }
                value = facet.parseValues(List.of(value)).serializedValues().getFirst();
            }
        }
    }

    private final String id;
    private final String namespace;
    private final boolean multiple;

    InventoryFacet(String id, String namespace, boolean multiple) {
        this.id = id;
        this.namespace = namespace;
        this.multiple = multiple;
    }

    public String id() {
        return id;
    }

    public String namespace() {
        return namespace;
    }

    public boolean multiple() {
        return multiple;
    }

    public static Optional<InventoryFacet> byId(String id) {
        for (var facet : values()) {
            if (facet.id.equals(id)) {
                return Optional.of(facet);
            }
        }
        return Optional.empty();
    }

    public Value parseValues(Collection<String> values) {
        if (!multiple && values.size() != 1) {
            throw new IllegalArgumentException(id + " expects one value");
        }
        return switch (this) {
            case ENVIRONMENT -> new EnvironmentValue(parseEnvironment(values.iterator().next()));
            case SITE -> new SiteValue(values.iterator().next());
            case ROLE -> new RoleValues(List.copyOf(values));
        };
    }

    /** Parses registered namespace::value shorthand for a fresh-value condition. */
    public static Condition parseShorthand(String text) {
        int separator = text.indexOf("::");
        if (separator < 1 || separator != text.lastIndexOf("::")) {
            throw new IllegalArgumentException("Enter the facet as namespace::value");
        }
        var namespace = text.substring(0, separator).strip().toLowerCase(Locale.ROOT);
        var value = normalize(text.substring(separator + 2));
        for (var facet : values()) {
            if (facet.namespace.equals(namespace)) {
                if (facet == ENVIRONMENT) {
                    value = switch (value.toLowerCase(Locale.ROOT)) {
                        case "dev" -> Environment.DEVELOPMENT.name();
                        case "prod" -> Environment.PRODUCTION.name();
                        default -> value;
                    };
                }
                return new Condition(facet.id, InventoryFacets.State.FRESH, value);
            }
        }
        throw new IllegalArgumentException("Use env, site or role as the facet namespace");
    }

    private static Environment parseEnvironment(String value) {
        try {
            return Environment.valueOf(normalize(value).toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException(
                    "inventory.environment expects UNSPECIFIED, DEVELOPMENT, TEST or PRODUCTION");
        }
    }

    private static String normalize(String value) {
        if (value == null || value.isBlank() || value.codePoints().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Enter a nonblank facet value without control characters");
        }
        return value.strip();
    }
}
