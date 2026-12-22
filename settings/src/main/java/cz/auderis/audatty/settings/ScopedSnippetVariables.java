package cz.auderis.audatty.settings;

import cz.auderis.audatty.settings.EffectiveConnectionExplanation.ProfileIdentity;
import cz.auderis.audatty.settings.ScopedInputSequences.Scope;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/** Saved plain-text variables keyed by the existing source-qualified settings scopes. */
public record ScopedSnippetVariables(List<Layer> layers) {
    private static final Pattern KEY = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    public record Layer(Scope scope, Map<String, String> values) {
        public Layer {
            Objects.requireNonNull(scope);
            values = validate(values);
        }
    }

    /** Where an effective value comes from. */
    public enum Origin { SCOPE, DOTENV, PLATFORM }

    /** The scope is present only for {@link Origin#SCOPE}. */
    public record Effective(String value, Origin origin, Scope scope) {}

    public ScopedSnippetVariables {
        layers = layers == null ? List.of() : List.copyOf(layers);
        var scopes = new HashSet<Scope>();
        for (var layer : layers) {
            if (!scopes.add(layer.scope())) throw new IllegalArgumentException("A snippet variable scope appears twice.");
        }
    }

    public static ScopedSnippetVariables empty() { return new ScopedSnippetVariables(List.of()); }

    public static Map<String, String> validate(Map<String, String> values) {
        if (values == null) return Map.of();
        values.forEach((key, value) -> {
            if (key == null || !KEY.matcher(key).matches() || key.startsWith("audatty_")) {
                throw new IllegalArgumentException("Use a valid variable name outside the reserved audatty_ namespace.");
            }
            if (value == null || value.codePoints().anyMatch(code -> Character.isISOControl(code) || code == 0x2028 || code == 0x2029)) {
                throw new IllegalArgumentException("Use a single-line variable value without control characters.");
            }
        });
        return Map.copyOf(values);
    }

    public Map<String, String> values(Scope scope) {
        return layers.stream().filter(layer -> layer.scope().equals(scope)).findFirst().map(Layer::values).orElse(Map.of());
    }

    public ScopedSnippetVariables with(Scope scope, Map<String, String> values) {
        var updated = new ArrayList<>(layers);
        updated.removeIf(layer -> layer.scope().equals(scope));
        if (!values.isEmpty()) updated.add(new Layer(scope, values));
        return new ScopedSnippetVariables(updated);
    }

    /**
     * The values of a connection, each from the first source that has it.
     * The order is connection, group, tag, dotenv file, platform of the connection and application.
     */
    public Map<String, Effective> resolve(ProfileIdentity profile, List<GroupIdentity> groups, OrganizationSettings organization,
                                          Map<String, String> imported, Map<String, String> dotenv) {
        var effective = new LinkedHashMap<String, Effective>();
        for (Scope scope : ScopedInputSequences.rankedScopes(profile, groups, organization)) {
            if (scope.kind() == ScopedInputSequences.Kind.APPLICATION) {
                contribute(effective, dotenv, Origin.DOTENV, null);
                contribute(effective, organization.platform(profile, groups).values(), Origin.PLATFORM, null);
            }
            var values = imported != null && scope.kind() == ScopedInputSequences.Kind.CONNECTION ? imported : values(scope);
            contribute(effective, values, Origin.SCOPE, scope);
        }
        return Map.copyOf(effective);
    }

    private static void contribute(Map<String, Effective> result, Map<String, String> values, Origin origin, Scope scope) {
        values.forEach((key, value) -> result.putIfAbsent(key, new Effective(value, origin, scope)));
    }
}
