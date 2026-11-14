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
        return resolve(applicationSettings, ancestorGroups, savedServer, (group, terminal, authentication) -> { });
    }

    static EffectiveConnectionSettings resolve(ApplicationSettings applicationSettings, List<ConnectionGroup> ancestorGroups,
                                               SavedServerProfile savedServer, InheritanceObserver observer) {
        TerminalPreferences resolved = applicationSettings.terminalPreferences();
        InheritableAuthenticationSettings authenticationSettings = new InheritableAuthenticationSettings(
                SavedServerAuthentication.PASSWORD,
                "");
        for (ConnectionGroup group : ancestorGroups) {
            resolved = group.terminalPreferences()
                            .applyTo(resolved);
            authenticationSettings = group.authenticationSettings()
                                          .applyTo(authenticationSettings);
            observer.applied(group, group.terminalPreferences(), group.authenticationSettings());
        }
        var serverAuthentication = new InheritableAuthenticationSettings(
                savedServer.authentication(),
                savedServer.privateKeyFile());
        authenticationSettings = serverAuthentication.applyTo(authenticationSettings);
        resolved = savedServer.terminalPreferences()
                              .applyTo(resolved);
        observer.applied(null, savedServer.terminalPreferences(), serverAuthentication);
        return new EffectiveConnectionSettings(
                resolved,
                authenticationSettings.authentication(),
                authenticationSettings.privateKeyFile());
    }

    @FunctionalInterface
    interface InheritanceObserver {
        void applied(ConnectionGroup group, InheritableTerminalPreferences terminal, InheritableAuthenticationSettings authentication);
    }
}
