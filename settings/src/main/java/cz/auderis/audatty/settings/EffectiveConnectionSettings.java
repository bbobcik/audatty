package cz.auderis.audatty.settings;

import java.util.List;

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
        TerminalPreferences resolved = applicationSettings.terminalPreferences();
        InheritableAuthenticationSettings authenticationSettings = new InheritableAuthenticationSettings(
                SavedServerAuthentication.PASSWORD,
                "");
        for (ConnectionGroup group : ancestorGroups) {
            resolved = group.terminalPreferences()
                            .applyTo(resolved);
            authenticationSettings = group.authenticationSettings()
                                          .applyTo(authenticationSettings);
        }
        authenticationSettings = new InheritableAuthenticationSettings(
                savedServer.authentication(),
                savedServer.privateKeyFile()).applyTo(authenticationSettings);
        resolved = savedServer.terminalPreferences()
                              .applyTo(resolved);
        return new EffectiveConnectionSettings(
                resolved,
                authenticationSettings.authentication(),
                authenticationSettings.privateKeyFile());
    }
}
