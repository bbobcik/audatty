package cz.auderis.audatty.app.config;

import cz.auderis.audatty.settings.ConfigurationScope;

import java.util.Set;
import java.util.function.Predicate;

/**
 * Declares one coherent group of settings and the target scopes where it applies.
 */
public record SettingsGroupDescriptor(
        String id,
        String title,
        Set<ConfigurationScope> scopes,
        Predicate<ConfigurationTarget> applicability
) {

    public SettingsGroupDescriptor {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("Settings group id must be specified");
        }
        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("Settings group title must be specified");
        }
        if (scopes == null || scopes.isEmpty()) {
            throw new IllegalArgumentException("Settings group must declare at least one scope");
        }
        Set<ConfigurationScope> copiedScopes = Set.copyOf(scopes);
        scopes = copiedScopes;
        if (applicability == null) {
            applicability = target -> copiedScopes.contains(target.scope());
        }
    }

    /**
     * Returns true when the settings group should be available for the target.
     */
    public boolean appliesTo(ConfigurationTarget target) {
        return scopes.contains(target.scope()) && applicability.test(target);
    }
}
