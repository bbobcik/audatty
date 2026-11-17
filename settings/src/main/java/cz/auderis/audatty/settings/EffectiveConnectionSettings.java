package cz.auderis.audatty.settings;

import java.util.List;
import java.util.Map;
import java.util.EnumMap;

/**
 * Carries effective connection settings data across persisted settings boundaries.
 */

public record EffectiveConnectionSettings(
        TerminalPreferences terminalPreferences,
        SavedServerAuthentication authentication,
        String privateKeyFile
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
                authenticationSettings.privateKeyFile()), Map.copyOf(overrides));
    }

    record Resolution(EffectiveConnectionSettings effective, Map<ConnectionSettingField, Integer> overrides) { }
}
