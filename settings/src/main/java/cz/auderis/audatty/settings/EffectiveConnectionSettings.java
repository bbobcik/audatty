package cz.auderis.audatty.settings;

import java.util.List;
import java.util.Map;
import java.util.EnumMap;
import java.util.Objects;
import cz.auderis.audatty.settings.EffectiveConnectionExplanation.ProfileIdentity;

/**
 * Carries effective connection settings data across persisted settings boundaries.
 */

public record EffectiveConnectionSettings(
        TerminalPreferences terminalPreferences,
        SavedServerAuthentication authentication,
        String privateKeyFile,
        SessionAttentionSettings notifications
) {

    public static EffectiveConnectionSettings resolve(
            ApplicationSettings applicationSettings,
            List<ConnectionGroup> ancestorGroups,
            SavedServerProfile savedServer
    ) {
        return resolution(applicationSettings, ancestorGroups, savedServer).effective();
    }

    public static EffectiveConnectionSettings resolveAncestors(ApplicationSettings settings, List<ConnectionGroup> ancestors) {
        return resolution(settings, ancestors, null).effective();
    }

    public static EffectiveConnectionSettings resolve(ApplicationSettings settings, List<ConnectionGroup> ancestors,
                                                       SavedServerProfile profile, ProfileIdentity identity) {
        var result = resolve(settings, ancestors, profile);
        return new EffectiveConnectionSettings(result.terminalPreferences(), result.authentication(), result.privateKeyFile(),
                resolveNotifications(settings, ancestors, profile, identity));
    }

    public static SessionAttentionSettings resolveNotifications(ApplicationSettings settings, List<ConnectionGroup> ancestors,
                                                                SavedServerProfile profile, ProfileIdentity identity) {
        if (profile != null && profile.terminalPreferences().notifications() != null) {
            return profile.terminalPreferences().notifications();
        }
        for (var group : ancestors.reversed()) {
            var policy = group.terminalPreferences().notifications();
            if (policy != null) return policy;
        }
        if (identity != null) {
            var organization = settings.configurationTree().organization();
            var groupIds = ancestors.stream().map(group -> new GroupIdentity(identity.sourceId(), group.id())).toList();
            var tags = organization.tags().stream().filter(tag -> tag.notifications() != null)
                    .collect(java.util.stream.Collectors.toMap(TagDefinition::id, TagDefinition::notifications));
            var match = organization.rankedProfileTags(identity, groupIds).stream().map(tags::get).filter(Objects::nonNull).findFirst();
            if (match.isPresent()) return match.orElseThrow();
        }
        return settings.systemPreferences().sessionAttention();
    }

    static Resolution resolution(ApplicationSettings applicationSettings, List<ConnectionGroup> ancestorGroups,
                                 SavedServerProfile savedServer) {
        TerminalPreferences resolved = applicationSettings.terminalPreferences();
        InheritableAuthenticationSettings authenticationSettings = new InheritableAuthenticationSettings(
                SavedServerAuthentication.PASSWORD,
                "");
        var overrides = new EnumMap<ConnectionSettingField, Integer>(ConnectionSettingField.class);
        for (int i = 0; i < ancestorGroups.size(); i++) {
            var group = ancestorGroups.get(i);
            int index = i;
            resolved = group.terminalPreferences().applyTo(resolved, field -> overrides.put(field, index));
            authenticationSettings = group.authenticationSettings().applyTo(authenticationSettings, field -> overrides.put(field, index));
        }
        if (savedServer != null) {
            var serverAuthentication = new InheritableAuthenticationSettings(savedServer.authentication(), savedServer.privateKeyFile());
            int index = ancestorGroups.size();
            authenticationSettings = serverAuthentication.applyTo(authenticationSettings, field -> overrides.put(field, index));
            resolved = savedServer.terminalPreferences().applyTo(resolved, field -> overrides.put(field, index));
        }
        return new Resolution(new EffectiveConnectionSettings(
                resolved,
                authenticationSettings.authentication(),
                authenticationSettings.privateKeyFile(), resolveNotifications(applicationSettings, ancestorGroups, savedServer, null)),
                Map.copyOf(overrides));
    }

    record Resolution(EffectiveConnectionSettings effective, Map<ConnectionSettingField, Integer> overrides) { }
}
