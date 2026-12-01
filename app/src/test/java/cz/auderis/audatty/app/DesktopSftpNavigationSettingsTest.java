package cz.auderis.audatty.app;

import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.settings.SftpNavigationPreferences;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DesktopSftpNavigationSettingsTest {
    @Test
    void shouldAllowOpenPreferencesToSaveAfterNavigationOnlyChange() {
        var baseline = ApplicationSettings.defaults();
        var preferences = baseline.systemPreferences();
        var location = new SftpNavigationPreferences.Location(SftpNavigationPreferences.EndpointKey.local(), "/workspace");
        var changed = preferences.withSftpNavigation(preferences.sftpNavigation().remember(location));

        assertThat(DesktopSettings.preferencesCurrent(baseline.withSystemPreferences(changed), baseline)).isTrue();
        assertThat(DesktopSettings.preferencesCurrent(baseline.withUiLayoutSettings(
                baseline.uiLayoutSettings().withShowFirstOpenSshAliasOnly(true)), baseline)).isFalse();
    }
}
